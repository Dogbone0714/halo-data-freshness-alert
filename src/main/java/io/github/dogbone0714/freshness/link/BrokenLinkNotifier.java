package io.github.dogbone0714.freshness.link;

import io.github.dogbone0714.freshness.FreshnessSettings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.content.Post;
import run.halo.app.core.extension.notification.Reason;
import run.halo.app.core.extension.notification.Subscription;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.app.infra.ExternalLinkProcessor;
import run.halo.app.notification.NotificationCenter;
import run.halo.app.notification.NotificationReasonEmitter;
import run.halo.app.notification.UserIdentity;

/**
 * 失效連結的站內通知：管理訂閱並在批次檢查後發送。
 *
 * <p>訂閱使用 expression 篩選：
 * <ul>
 *   <li>文章作者：{@code props.postOwner == '作者'}，只收到自己文章的通知</li>
 *   <li>另外指定的使用者：{@code props.postOwner != '使用者'}，收到其他人文章的通知（自己的文章已由作者訂閱涵蓋，避免重複）</li>
 * </ul>
 * 實際是否收到、用站內或 Email，仍由使用者在個人中心的通知偏好決定。
 */
@Component
public class BrokenLinkNotifier {

    public static final String REASON_TYPE = "data-freshness-broken-links";
    static final String REVIEW_PATH = "/console/data-freshness";
    private static final String OWNER_PREFIX = "props.postOwner == ";
    private static final String EXTRA_PREFIX = "props.postOwner != ";

    private static final Logger log = LoggerFactory.getLogger(BrokenLinkNotifier.class);

    private final ReactiveExtensionClient client;
    private final NotificationCenter notificationCenter;
    private final NotificationReasonEmitter reasonEmitter;
    private final ExternalLinkProcessor externalLinkProcessor;

    public BrokenLinkNotifier(
            ReactiveExtensionClient client,
            NotificationCenter notificationCenter,
            NotificationReasonEmitter reasonEmitter,
            ExternalLinkProcessor externalLinkProcessor) {
        this.client = client;
        this.notificationCenter = notificationCenter;
        this.reasonEmitter = reasonEmitter;
        this.externalLinkProcessor = externalLinkProcessor;
    }

    /**
     * 依設定同步訂閱：建立需要的訂閱，移除已不在設定中的訂閱。
     *
     * @param owners 本次檢查涉及的文章作者
     */
    public Mono<Void> syncSubscriptions(FreshnessSettings.Notify settings, Set<String> owners) {
        var desired = new LinkedHashMap<String, String>(); // expression -> subscriber
        if (settings.enabled()) {
            if (settings.notifyOwner()) {
                owners.stream().filter(StringUtils::hasText).forEach(o -> desired.put(ownerExpression(o), o));
            }
            settings.users().forEach(u -> desired.put(extraExpression(u), u));
        }
        return client.listAll(Subscription.class, new ListOptions(), Sort.unsorted())
                .filter(s -> s.getMetadata().getDeletionTimestamp() == null)
                .filter(s -> s.getSpec() != null && s.getSpec().getReason() != null
                        && REASON_TYPE.equals(s.getSpec().getReason().getReasonType()))
                .collectList()
                .flatMap(existing -> {
                    var existingKeys = existing.stream()
                            .map(s -> s.getSpec().getReason().getExpression() + "|"
                                    + s.getSpec().getSubscriber().getName())
                            .collect(Collectors.toSet());
                    // 移除：功能關閉、不再通知作者、或已從使用者清單刪除
                    var toRemove = Flux.fromIterable(existing).filter(s -> {
                        var expression = Objects.toString(s.getSpec().getReason().getExpression(), "");
                        if (!settings.enabled()) {
                            return true;
                        }
                        if (expression.startsWith(OWNER_PREFIX)) {
                            return !settings.notifyOwner();
                        }
                        if (expression.startsWith(EXTRA_PREFIX)) {
                            return !desired.containsKey(expression);
                        }
                        return false;
                    }).concatMap(client::delete);
                    var toAdd = Flux.fromIterable(desired.entrySet())
                            .filter(e -> !existingKeys.contains(e.getKey() + "|" + e.getValue()))
                            .concatMap(e -> notificationCenter.subscribe(subscriber(e.getValue()),
                                    interest(e.getKey())));
                    return toRemove.thenMany(toAdd).then();
                });
    }

    /** 比較前後兩次報告，需要時發送通知。回傳是否已發送。 */
    public Mono<Boolean> notifyIfNeeded(FreshnessSettings.Notify settings, LinkReport previous, LinkReport current) {
        if (!settings.enabled() || current.broken() == 0) {
            return Mono.just(false);
        }
        var broken = brokenLinks(current);
        var newBroken = newlyBroken(previous, current);
        if (settings.newOnly() && newBroken.isEmpty()) {
            return Mono.just(false);
        }
        return client.fetch(Post.class, current.postName())
                .flatMap(post -> emit(post, broken, newBroken.size()))
                .onErrorResume(e -> {
                    log.warn("Failed to send broken link notification for post {}", current.postName(), e);
                    return Mono.just(false);
                })
                .defaultIfEmpty(false);
    }

    private Mono<Boolean> emit(Post post, List<LinkCheckResult> broken, int newCount) {
        var spec = post.getSpec();
        var title = spec.getTitle();
        var permalink = post.getStatus() == null ? null : post.getStatus().getPermalink();
        var postUrl = externalLinkProcessor.processLink(permalink == null ? "/" : permalink);
        var reviewUrl = externalLinkProcessor.processLink(REVIEW_PATH);

        List<Map<String, Object>> links = new ArrayList<>();
        for (var r : broken) {
            var item = new LinkedHashMap<String, Object>();
            item.put("url", r.url());
            item.put("text", r.text() == null ? "" : r.text());
            item.put("reason", reason(r));
            links.add(item);
        }

        var subject = new Reason.Subject();
        subject.setApiVersion(Post.GVK.group() + "/" + Post.GVK.version());
        subject.setKind(Post.KIND);
        subject.setName(post.getMetadata().getName());
        subject.setTitle(title);
        subject.setUrl(postUrl);

        var owner = Objects.toString(spec.getOwner(), "");
        return reasonEmitter.emit(REASON_TYPE, builder -> builder
                        // Reason.spec.author 為必填；此通知沒有觸發者，以文章作者代表
                        .author(UserIdentity.of(StringUtils.hasText(owner) ? owner : "system"))
                        .subject(subject)
                        .attribute("postName", post.getMetadata().getName())
                        .attribute("postOwner", owner)
                        .attribute("postTitle", title)
                        .attribute("postUrl", postUrl)
                        .attribute("reviewUrl", reviewUrl)
                        .attribute("brokenCount", String.valueOf(broken.size()))
                        .attribute("newBrokenCount", String.valueOf(newCount))
                        .attribute("brokenLinksText", brokenLinksText(broken))
                        .attribute("brokenLinks", links))
                .thenReturn(true);
    }

    static List<LinkCheckResult> brokenLinks(LinkReport report) {
        if (report == null || report.results() == null) {
            return List.of();
        }
        return report.results().stream().filter(r -> r.level() == LinkCheckLevel.BROKEN).toList();
    }

    /** 本次失效、但上次不是失效（或上次沒檢查過）的連結。 */
    static List<LinkCheckResult> newlyBroken(LinkReport previous, LinkReport current) {
        Set<String> before = brokenLinks(previous).stream().map(LinkCheckResult::url).collect(Collectors.toSet());
        return brokenLinks(current).stream().filter(r -> !before.contains(r.url())).toList();
    }

    static String reason(LinkCheckResult r) {
        if (r.error() != null) {
            return r.error();
        }
        return r.statusCode() == null ? "失效" : "HTTP " + r.statusCode();
    }

    static String brokenLinksText(List<LinkCheckResult> broken) {
        return broken.stream()
                .map(r -> "- " + (StringUtils.hasText(r.text()) ? r.text() + "：" : "") + r.url() + "（" + reason(r) + "）")
                .collect(Collectors.joining("\n"));
    }

    static String ownerExpression(String owner) {
        return OWNER_PREFIX + quote(owner);
    }

    static String extraExpression(String user) {
        return EXTRA_PREFIX + quote(user);
    }

    private static String quote(String value) {
        // SpEL 字串以兩個單引號跳脫單引號
        return "'" + value.replace("'", "''") + "'";
    }

    private static Subscription.Subscriber subscriber(String username) {
        var subscriber = new Subscription.Subscriber();
        subscriber.setName(username);
        return subscriber;
    }

    private static Subscription.InterestReason interest(String expression) {
        var reason = new Subscription.InterestReason();
        reason.setReasonType(REASON_TYPE);
        reason.setExpression(expression);
        return reason;
    }
}
