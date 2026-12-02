package io.github.dogbone0714.freshness;

/**
 * 文章 metadata.annotations 中使用的鍵值，對應 annotation-setting.yaml 的欄位名稱。
 */
public final class FreshnessAnnotations {

    /** 資料確認日，格式 yyyy-MM-dd。 */
    public static final String VERIFIED_DATE = "freshness-verified-date";

    /** 建議複查週期（月）。空字串＝依分類或預設；0＝不提醒。 */
    public static final String REVIEW_CYCLE = "freshness-review-cycle";

    /** 提示補充說明，帶入模板的 {note}。 */
    public static final String NOTE = "freshness-note";

    private FreshnessAnnotations() {}
}
