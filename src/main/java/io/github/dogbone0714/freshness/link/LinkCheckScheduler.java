package io.github.dogbone0714.freshness.link;

import io.github.dogbone0714.freshness.FreshnessService;
import io.github.dogbone0714.freshness.FreshnessSettings;
import io.github.dogbone0714.freshness.SettingsLoader;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * 排程自動檢查連結。
 *
 * <p>每 5 分鐘讀取一次設定與上次執行時間，到期才執行；上次執行時間存在 ConfigMap，
 * 因此 Halo 重新啟動後不會重複執行，修改設定也會立即生效。
 */
@Component
public class LinkCheckScheduler implements InitializingBean, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(LinkCheckScheduler.class);
    static final Duration TICK = Duration.ofMinutes(5);

    private final SettingsLoader settingsLoader;
    private final FreshnessService freshnessService;
    private final LinkReportStore store;
    private final BrokenLinkNotifier notifier;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private Disposable ticker;

    public LinkCheckScheduler(
            SettingsLoader settingsLoader,
            FreshnessService freshnessService,
            LinkReportStore store,
            BrokenLinkNotifier notifier) {
        this.settingsLoader = settingsLoader;
        this.freshnessService = freshnessService;
        this.store = store;
        this.notifier = notifier;
    }

    /** 提供給後台顯示的狀態。 */
    public record Status(
            boolean enabled,
            String frequency,
            int hour,
            String scope,
            String zoneId,
            boolean running,
            String nextRunAt,
            LinkCheckRunState last) {}

    @Override
    public void afterPropertiesSet() {
        ticker = Flux.interval(Duration.ofMinutes(1), TICK, Schedulers.parallel())
                .onBackpressureDrop()
                .concatMap(tick -> runIfDue().onErrorResume(e -> {
                    log.warn("Scheduled link check failed", e);
                    return Mono.empty();
                }))
                .subscribe();
    }

    @Override
    public void destroy() {
        if (ticker != null) {
            ticker.dispose();
        }
    }

    Mono<Void> runIfDue() {
        if (running.get()) {
            return Mono.empty();
        }
        return settingsLoader.load().flatMap(settings -> {
            var cron = settings.schedule().cron();
            if (cron == null) {
                return Mono.empty();
            }
            var now = Instant.now();
            return store.getState()
                    .switchIfEmpty(Mono.defer(() -> store.saveState(LinkCheckRunState.anchored(now.toString()))))
                    .flatMap(state -> isDue(cron, basis(state), now, settings.zoneId())
                            ? run(settings, "schedule").then()
                            : Mono.empty());
        });
    }

    /** 手動觸發完整檢查，於背景執行；若已在執行中回傳 false。 */
    public boolean triggerNow() {
        if (running.get()) {
            return false;
        }
        settingsLoader.load()
                .flatMap(settings -> run(settings, "manual"))
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe(null, e -> log.warn("Manual link check failed", e));
        return true;
    }

    public Mono<Status> status() {
        return Mono.zip(settingsLoader.load(), store.getState().map(java.util.Optional::of)
                        .defaultIfEmpty(java.util.Optional.empty()))
                .map(t -> {
                    var settings = t.getT1();
                    var state = t.getT2().orElse(null);
                    var schedule = settings.schedule();
                    String next = null;
                    if (schedule.cron() != null) {
                        var from = state == null ? Instant.now() : basis(state);
                        var nextInstant = nextRun(schedule.cron(), from, settings.zoneId());
                        if (nextInstant != null) {
                            next = nextInstant.toString();
                        }
                    }
                    return new Status(
                            schedule.cron() != null,
                            schedule.frequency().name(),
                            schedule.hour(),
                            schedule.scope().name(),
                            settings.zoneId().getId(),
                            running.get(),
                            next,
                            state);
                });
    }

    private Mono<LinkCheckRunState> run(FreshnessSettings settings, String trigger) {
        if (!running.compareAndSet(false, true)) {
            return Mono.empty();
        }
        var startedAt = Instant.now();
        log.info("Start {} link check for data-freshness-alert", trigger);
        return store.getState()
                .defaultIfEmpty(LinkCheckRunState.anchored(startedAt.toString()))
                .flatMap(state -> store.saveState(state.started(startedAt.toString(), trigger)))
                .flatMap(started -> freshnessService.scheduledTargets(settings).collectList()
                        .flatMap(posts -> {
                            var owners = posts.stream()
                                    .map(p -> p.getSpec().getOwner())
                                    .filter(java.util.Objects::nonNull)
                                    .collect(java.util.stream.Collectors.toSet());
                            var sync = notifier.syncSubscriptions(settings.notification(), owners)
                                    .onErrorResume(e -> {
                                        log.warn("Failed to sync broken link notification subscriptions", e);
                                        return Mono.empty();
                                    });
                            // 一次一篇，避免同時對官方網站送出太多請求
                            return sync.thenMany(Flux.fromIterable(posts))
                                    .concatMap(post -> checkOne(settings, post.getMetadata().getName()))
                                    .collectList();
                        })
                        .map(results -> new LinkCheckRunState(
                                started.anchorAt(),
                                started.lastRunAt(),
                                Instant.now().toString(),
                                trigger,
                                results.size(),
                                (int) results.stream().filter(r -> r.report().broken() > 0).count(),
                                results.stream().mapToInt(r -> r.report().broken()).sum(),
                                results.stream().mapToInt(r -> r.report().warn()).sum(),
                                (int) results.stream().filter(CheckOutcome::notified).count(),
                                null))
                        .onErrorResume(e -> Mono.just(new LinkCheckRunState(
                                started.anchorAt(), started.lastRunAt(), Instant.now().toString(), trigger,
                                null, null, null, null, null, e.getMessage())))
                        .flatMap(store::saveState))
                .doOnNext(state -> log.info(
                        "Finished {} link check: {} posts, {} with broken links, {} notified, took {}",
                        trigger, state.checkedPosts(), state.postsWithBroken(), state.notified(),
                        Duration.between(startedAt, Instant.now())))
                .doFinally(signal -> running.set(false));
    }

    record CheckOutcome(LinkReport report, boolean notified) {}

    private Mono<CheckOutcome> checkOne(FreshnessSettings settings, String postName) {
        return store.find(postName)
                .map(java.util.Optional::of)
                .defaultIfEmpty(java.util.Optional.empty())
                .flatMap(previous -> freshnessService.checkLinks(postName)
                        .flatMap(report -> notifier.notifyIfNeeded(settings.notification(), previous.orElse(null), report)
                                .map(notified -> new CheckOutcome(report, notified))))
                .onErrorResume(e -> {
                    log.warn("Link check failed for post {}", postName, e);
                    return Mono.empty();
                });
    }

    static Instant basis(LinkCheckRunState state) {
        var value = state.lastRunAt() != null ? state.lastRunAt() : state.anchorAt();
        try {
            return value == null ? Instant.now() : Instant.parse(value);
        } catch (Exception e) {
            return Instant.now();
        }
    }

    static Instant nextRun(String cron, Instant from, ZoneId zone) {
        var next = CronExpression.parse(cron).next(from.atZone(zone));
        return next == null ? null : next.toInstant();
    }

    static boolean isDue(String cron, Instant basis, Instant now, ZoneId zone) {
        var next = nextRun(cron, basis, zone);
        return next != null && !now.isBefore(next);
    }
}
