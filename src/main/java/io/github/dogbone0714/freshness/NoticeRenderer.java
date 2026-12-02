package io.github.dogbone0714.freshness;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.util.HtmlUtils;

/**
 * 依設定模板產生讀者端的提示區塊 HTML。
 */
public final class NoticeRenderer {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy/MM");

    private NoticeRenderer() {}

    /** 是否要在讀者端顯示提示。 */
    public static boolean shouldDisplay(FreshnessResult result, FreshnessSettings settings) {
        return switch (result.status()) {
            case EXPIRED -> true;
            case DUE_SOON -> settings.displayMode() != FreshnessSettings.DisplayMode.EXPIRED;
            case FRESH -> settings.displayMode() == FreshnessSettings.DisplayMode.ALWAYS;
            case UNSET, DISABLED -> false;
        };
    }

    public static String render(FreshnessResult result, FreshnessSettings settings) {
        String template;
        String modifier;
        String icon;
        switch (result.status()) {
            case EXPIRED -> {
                template = settings.expiredTemplate();
                modifier = "expired";
                icon = "⚠️";
            }
            case DUE_SOON -> {
                template = settings.dueSoonTemplate();
                modifier = "due-soon";
                icon = "⏳";
            }
            default -> {
                template = settings.freshTemplate();
                modifier = "fresh";
                icon = "ℹ️";
            }
        }
        var text = applyTemplate(template, variables(result, settings));
        return "<div class=\"halo-freshness-notice halo-freshness-notice--" + modifier + "\" role=\"note\""
                + " data-freshness-status=\"" + modifier + "\">"
                + "<span class=\"halo-freshness-notice__icon\" aria-hidden=\"true\">" + icon + "</span>"
                + "<div class=\"halo-freshness-notice__text\">" + text + "</div>"
                + "</div>";
    }

    static Map<String, String> variables(FreshnessResult result, FreshnessSettings settings) {
        var vars = new LinkedHashMap<String, String>();
        var verified = result.verifiedDate();
        vars.put("verifiedDate", verified == null ? "" : DATE.format(verified));
        vars.put("verifiedMonth", verified == null ? "" : MONTH.format(verified));
        vars.put("cycleMonths", String.valueOf(result.cycleMonths()));
        vars.put("nextReviewDate", result.nextReviewDate() == null ? "" : DATE.format(result.nextReviewDate()));
        vars.put("elapsedMonths", result.elapsedMonths() == null ? "" : String.valueOf(result.elapsedMonths()));
        vars.put("note", result.note() != null ? result.note() : settings.defaultNote());
        return vars;
    }

    /**
     * 模板本身由管理員設定，允許簡單 HTML；變數值（含作者填寫的補充說明）一律跳脫。
     */
    static String applyTemplate(String template, Map<String, String> vars) {
        var out = template;
        for (var entry : vars.entrySet()) {
            var value = entry.getValue() == null ? "" : entry.getValue();
            out = out.replace("{" + entry.getKey() + "}", HtmlUtils.htmlEscape(value, "UTF-8"));
        }
        return out;
    }
}
