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
        int timeoutSeconds,
        Schedule schedule,
        Notify notification) {

    public static final String DEFAULT_EXPIRED_TEMPLATE =
            "本文資料整理於 {verifiedMonth}，已超過 {cycleMonths} 個月，{note}";
    public static final String DEFAULT_DUE_SOON_TEMPLATE =
            "本文資料整理於 {verifiedMonth}，即將屆滿 {cycleMonths} 個月複查週期，{note}";
    public static final String DEFAULT_NOTE = "請以官方最新公告為準。";
    public static final String DEFAULT_FRESH_TEMPLATE = "資料確認日：{verifiedDate}（建議每 {cycleMonths} 個月複查）";

    /** 排程自動檢查連結的頻率。 */
    public enum Frequency {
        OFF,
        DAILY,
        WEEKLY,
        MONTHLY
    }

    /** 排程檢查的文章範圍。 */
    public enum ScheduleScope {
        /** 所有已發布文章（不含「不需提醒」）。 */
        PUBLISHED,
        /** 只檢查已過期與即將到期的文章。 */
        ATTENTION
    }

    /**
     * 排程設定。
     *
     * @param frequency 頻率
     * @param hour 執行時段（0-23，依設定的時區）
     * @param scope 檢查範圍
     */
    public record Schedule(Frequency frequency, int hour, ScheduleScope scope) {

        /** 轉成 Spring cron（秒 分 時 日 月 週）；關閉時回傳 null。 */
        public String cron() {
            return switch (frequency) {
                case OFF -> null;
                case DAILY -> "0 0 " + hour + " * * *";
                case WEEKLY -> "0 0 " + hour + " * * MON";
                case MONTHLY -> "0 0 " + hour + " 1 * *";
            };
        }
    }

    /**
     * 失效連結通知設定。
     *
     * @param enabled 是否發送
     * @param newOnly 只在發現新的失效連結時通知
     * @param notifyOwner 通知文章作者
     * @param users 另外通知的使用者名稱
     */
    public record Notify(boolean enabled, boolean newOnly, boolean notifyOwner, List<String> users) {}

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
                10,
                new Schedule(Frequency.WEEKLY, 3, ScheduleScope.PUBLISHED),
                new Notify(true, true, true, List.of()));
    }
}
