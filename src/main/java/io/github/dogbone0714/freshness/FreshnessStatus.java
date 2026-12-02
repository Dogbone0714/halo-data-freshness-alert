package io.github.dogbone0714.freshness;

/**
 * 文章的資料時效狀態。
 */
public enum FreshnessStatus {
    /** 已超過建議複查週期。 */
    EXPIRED,
    /** 距離複查日少於「即將到期提前天數」。 */
    DUE_SOON,
    /** 仍在週期內。 */
    FRESH,
    /** 尚未設定資料確認日。 */
    UNSET,
    /** 週期設定為 0，不需要提醒。 */
    DISABLED
}
