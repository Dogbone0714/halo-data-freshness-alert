package io.github.dogbone0714.freshness;

import org.springframework.stereotype.Component;
import org.thymeleaf.context.ITemplateContext;
import org.thymeleaf.model.IModel;
import org.thymeleaf.processor.element.IElementModelStructureHandler;
import reactor.core.publisher.Mono;
import run.halo.app.theme.dialect.TemplateHeadProcessor;
import run.halo.app.theme.router.ModelConst;

/**
 * 在文章頁的 head 注入提示區塊樣式。主題可用 .halo-freshness-notice 自行覆寫。
 */
@Component
public class FreshnessHeadProcessor implements TemplateHeadProcessor {

    static final String STYLE = """
            <style data-plugin="data-freshness-alert">
            .halo-freshness-notice{display:flex;gap:.6em;align-items:flex-start;margin:0 0 1.25em;padding:.85em 1em;\
            border:1px solid #f5c26b;border-left-width:4px;border-radius:6px;background:#fff8e6;color:#5c3d00;\
            font-size:.95em;line-height:1.6}
            .halo-freshness-notice__icon{flex:none;line-height:1.6}
            .halo-freshness-notice__text{flex:1;min-width:0}
            .halo-freshness-notice__text a{color:inherit;text-decoration:underline}
            .halo-freshness-notice--expired{border-color:#f0a3a3;background:#fff1f1;color:#7a1d1d}
            .halo-freshness-notice--fresh{border-color:#b9d7f3;background:#f2f8fe;color:#1d3f63}
            *+.halo-freshness-notice{margin-top:1.25em}
            @media (prefers-color-scheme:dark){
            .halo-freshness-notice{background:rgba(245,194,107,.12);color:#f6d79b;border-color:rgba(245,194,107,.5)}
            .halo-freshness-notice--expired{background:rgba(240,120,120,.12);color:#ffc2c2;border-color:rgba(240,120,120,.5)}
            .halo-freshness-notice--fresh{background:rgba(120,170,230,.12);color:#bcd8f7;border-color:rgba(120,170,230,.5)}
            }
            </style>
            """;

    @Override
    public Mono<Void> process(
            ITemplateContext context, IModel model, IElementModelStructureHandler structureHandler) {
        return Mono.fromRunnable(() -> {
            var templateId = context.getVariable(ModelConst.TEMPLATE_ID);
            if (!"post".equals(templateId) && !context.containsVariable("post")) {
                return;
            }
            model.add(context.getModelFactory().createText(STYLE));
        });
    }
}
