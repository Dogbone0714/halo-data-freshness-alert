package io.github.dogbone0714.freshness;

import io.github.dogbone0714.freshness.link.LinkCheckLevel;
import io.github.dogbone0714.freshness.link.LinkCheckResult;
import io.github.dogbone0714.freshness.link.LinkChecker;
import io.github.dogbone0714.freshness.link.LinkExtractor;
import io.github.dogbone0714.freshness.link.LinkReport;
import io.github.dogbone0714.freshness.link.LinkReportStore;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;
import run.halo.app.content.ContentWrapper;
import run.halo.app.content.PostContentService;
import run.halo.app.core.extension.content.Category;
import run.halo.app.core.extension.content.Post;
import run.halo.app.extension.ExtensionUtil;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.ReactiveExtensionClient;

/**
 * 後台用的商業邏輯：列出文章時效、標記已複查、檢查連結。
 */
@Service
public class FreshnessService {

    private final ReactiveExtensionClient client;
    private final SettingsLoader settingsLoader;
    private final PostContentService postContentService;
    private final LinkChecker linkChecker;
    private final LinkReportStore linkReportStore;

    public FreshnessService(
            ReactiveExtensionClient client,
            SettingsLoader settingsLoader,
            PostContentService postContentService,
            LinkChecker linkChecker,
            LinkReportStore linkReportStore) {
        this.client = client;
        this.settingsLoader = settingsLoader;
        this.postContentService = postContentService;
        this.linkChecker = linkChecker;
        this.linkReportStore = linkReportStore;
    }

    public record ListResponse(LocalDate today, List<PostFreshnessItem> items) {}

    private Flux<Post> activePosts() {
        var options = ListOptions.builder().andQuery(ExtensionUtil.notDeleting()).build();
        return client.listAll(Post.class, options, ExtensionUtil.defaultSort())
                .filter(post -> !Post.isRecycled(post.getMetadata()));
    }

    /** 排程檢查的目標文章：已發布、未設為不需提醒，並依範圍篩選。 */
    public Flux<Post> scheduledTargets(FreshnessSettings settings) {
        var today = LocalDate.now(settings.zoneId());
        return activePosts()
                .filter(Post::isPublished)
                .filter(post -> {
                    var status = FreshnessEvaluator.evaluate(post, settings, today).status();
                    if (status == FreshnessStatus.DISABLED) {
                        return false;
                    }
                    return settings.schedule().scope() == FreshnessSettings.ScheduleScope.PUBLISHED
                            || status == FreshnessStatus.EXPIRED
                            || status == FreshnessStatus.DUE_SOON;
                });
    }

    public Mono<ListResponse> list() {
        var posts = activePosts().collectList();
        return Mono.zip(settingsLoader.load(), posts, categoryNames(), linkReportStore.findAll())
                .map(tuple -> {
                    var settings = tuple.getT1();
                    var today = LocalDate.now(settings.zoneId());
                    var categories = tuple.getT3();
                    var reports = tuple.getT4();
                    var items = tuple.getT2().stream()
                            .map(post -> toItem(post, settings, today, categories, reports.get(name(post))))
                            .toList();
                    return new ListResponse(today, items);
                });
    }

    /** 依外掛設定時區計算的今天。 */
    public Mono<LocalDate> today() {
        return settingsLoader.load().map(settings -> LocalDate.now(settings.zoneId()));
    }

    /** 單篇文章的時效狀態；文章不存在時回傳 empty。 */
    public Mono<PostFreshnessItem> find(String postName) {
        return client.fetch(Post.class, postName)
                .flatMap(post -> settingsLoader.load().flatMap(settings -> toItem(post, settings)));
    }

    public Mono<PostFreshnessItem> markReviewed(String postName, LocalDate date) {
        return settingsLoader.load().flatMap(settings -> {
            var reviewedDate = date != null ? date : LocalDate.now(settings.zoneId());
            return updateAnnotations(
                    postName, Map.of(FreshnessAnnotations.VERIFIED_DATE, reviewedDate.toString()));
        });
    }

    /** 更新文章的時效 annotations（只覆寫傳入的鍵，空字串代表清除），標題、內文與發布狀態不受影響。 */
    public Mono<PostFreshnessItem> updateAnnotations(String postName, Map<String, String> changes) {
        return settingsLoader.load().flatMap(settings -> Mono.defer(
                        () -> client.get(Post.class, postName).flatMap(post -> {
                            var annotations = post.getMetadata().getAnnotations() == null
                                    ? new HashMap<String, String>()
                                    : new HashMap<>(post.getMetadata().getAnnotations());
                            changes.forEach((key, value) -> {
                                if (value.isEmpty()) {
                                    annotations.remove(key);
                                } else {
                                    annotations.put(key, value);
                                }
                            });
                            post.getMetadata().setAnnotations(annotations);
                            return client.update(post);
                        }))
                .retryWhen(Retry.backoff(5, Duration.ofMillis(100))
                        .filter(OptimisticLockingFailureException.class::isInstance))
                .flatMap(post -> toItem(post, settings)));
    }

    private Mono<PostFreshnessItem> toItem(Post post, FreshnessSettings settings) {
        return Mono.zip(categoryNames(), linkReportStore.findAll())
                .map(t -> toItem(post, settings, LocalDate.now(settings.zoneId()), t.getT1(),
                        t.getT2().get(name(post))));
    }

    public Mono<LinkReport> checkLinks(String postName) {
        var content = postContentService.getReleaseContent(postName)
                .onErrorResume(e -> Mono.empty())
                .switchIfEmpty(Mono.defer(() -> postContentService.getHeadContent(postName)))
                .map(ContentWrapper::getContent)
                .defaultIfEmpty("");
        return client.get(Post.class, postName)
                .then(Mono.zip(settingsLoader.load(), content))
                .flatMap(tuple -> {
                    var settings = tuple.getT1();
                    var all = LinkExtractor.extract(tuple.getT2());
                    var targets = settings.officialOnly()
                            ? all.stream()
                                    .filter(l -> LinkExtractor.isOfficial(l.url(), settings.officialDomains()))
                                    .toList()
                            : all;
                    var skipped = all.size() - targets.size();
                    return linkChecker
                            .checkAll(targets, Duration.ofSeconds(settings.timeoutSeconds()))
                            .collectList()
                            .map(results -> new LinkReport(
                                    postName,
                                    Instant.now().toString(),
                                    results.size(),
                                    count(results, LinkCheckLevel.OK),
                                    count(results, LinkCheckLevel.WARN),
                                    count(results, LinkCheckLevel.BROKEN),
                                    skipped,
                                    results));
                })
                .flatMap(linkReportStore::save);
    }

    public Mono<LinkReport> linkReport(String postName) {
        return linkReportStore.find(postName);
    }

    private static int count(
            List<LinkCheckResult> results,
            LinkCheckLevel level) {
        return (int) results.stream().filter(r -> r.level() == level).count();
    }

    private Mono<Map<String, String>> categoryNames() {
        return client.listAll(Category.class, new ListOptions(), Sort.unsorted())
                .collectMap(
                        c -> c.getMetadata().getName(),
                        c -> c.getSpec() == null || c.getSpec().getDisplayName() == null
                                ? c.getMetadata().getName()
                                : c.getSpec().getDisplayName());
    }

    private static PostFreshnessItem toItem(
            Post post,
            FreshnessSettings settings,
            LocalDate today,
            Map<String, String> categoryNames,
            LinkReport report) {
        var spec = post.getSpec();
        List<String> categories = spec == null || spec.getCategories() == null
                ? List.of()
                : spec.getCategories().stream()
                        .filter(Objects::nonNull)
                        .map(c -> categoryNames.getOrDefault(c, c))
                        .toList();
        return new PostFreshnessItem(
                name(post),
                spec == null ? name(post) : spec.getTitle(),
                post.getStatus() == null ? null : post.getStatus().getPermalink(),
                post.isPublished(),
                spec == null || spec.getVisible() == null ? null : spec.getVisible().name(),
                spec == null ? null : spec.getPublishTime(),
                categories,
                FreshnessEvaluator.evaluate(post, settings, today),
                report == null ? null : report.summary());
    }

    private static String name(Post post) {
        return post.getMetadata().getName();
    }
}
