package io.github.dogbone0714.freshness;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * 外掛設定（由 settings.yaml 的各群組組合而成）。
 */
public record FreshnessSettings(
        boolean enabled,
        int defaultCycleMonths,
        FallbackDate fallbackDate,
        int dueSoonDays,
        ZoneId zoneId,
        DisplayMode displayMode,
        Position position,
        String expiredTemplate,
        String dueSoonTemplate,
        String freshTemplate,
        String defaultNote,
        Map<String, Integer> categoryCycles,
        boolean officialOnly,
        List<String> officialDomains,
        int timeoutSeconds) {

    public static final String DEFAULT_EXPIRED_TEMPLATE =
            "本文資料整理於 {verifiedMonth}，已超過 {cycleMonths} 個月，{note}";
    public static final String DEFAULT_DUE_SOON_TEMPLATE =
            "本文資料整理於 {verifiedMonth}，即將屆滿 {cycleMonths} 個月複查週期，{note}";
    public static final String DEFAULT_NOTE = "請以官方最新公告為準。";
    public static final String DEFAULT_FRESH_TEMPLATE = "資料確認日：{verifiedDate}（建議每 {cycleMonths} 個月複查）";

    public enum FallbackDate {
        NONE,
        PUBLISH_TIME
    }

    public enum DisplayMode {
        EXPIRED,
        EXPIRED_OR_DUE_SOON,
        ALWAYS
    }

    public enum Position {
        TOP,
        BOTTOM,
        BOTH
    }

    public static FreshnessSettings defaults() {
        return new FreshnessSettings(
                true,
                12,
                FallbackDate.NONE,
                30,
                ZoneId.of("Asia/Taipei"),
                DisplayMode.EXPIRED,
                Position.TOP,
                DEFAULT_EXPIRED_TEMPLATE,
                DEFAULT_DUE_SOON_TEMPLATE,
                DEFAULT_FRESH_TEMPLATE,
                DEFAULT_NOTE,
                Map.of(),
                true,
                List.of("gov.tw", "edu.tw"),
                10);
    }
}
