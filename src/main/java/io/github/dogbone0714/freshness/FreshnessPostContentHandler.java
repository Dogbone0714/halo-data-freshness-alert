package io.github.dogbone0714.freshness;

import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import run.halo.app.theme.ReactivePostContentHandler;

/**
 * 讀者端：文章內容渲染時，依時效狀態在頂端／底部插入提示。
 */
@Component
public class FreshnessPostContentHandler implements ReactivePostContentHandler {

    private static final Logger log = LoggerFactory.getLogger(FreshnessPostContentHandler.class);

    private final SettingsLoader settingsLoader;

    public FreshnessPostContentHandler(SettingsLoader settingsLoader) {
        this.settingsLoader = settingsLoader;
    }

    @Override
    public Mono<PostContentContext> handle(PostContentContext context) {
        if (context.getPost() == null || context.getContent() == null) {
            return Mono.just(context);
        }
        return settingsLoader
                .load()
                .map(settings -> {
                    if (!settings.enabled()) {
                        return context;
                    }
                    var result = FreshnessEvaluator.evaluate(
                            context.getPost(), settings, LocalDate.now(settings.zoneId()));
                    if (!NoticeRenderer.shouldDisplay(result, settings)) {
                        return context;
                    }
                    var notice = NoticeRenderer.render(result, settings);
                    var content = context.getContent();
                    context.setContent(
                            switch (settings.position()) {
                                case TOP -> notice + content;
                                case BOTTOM -> content + notice;
                                case BOTH -> notice + content + notice;
                            });
                    return context;
                })
                .onErrorResume(e -> {
                    log.warn("Failed to apply data freshness notice to post {}",
                            context.getPost().getMetadata().getName(), e);
                    return Mono.just(context);
                });
    }
}
