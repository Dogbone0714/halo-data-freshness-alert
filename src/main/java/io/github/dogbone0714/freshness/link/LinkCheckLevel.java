package io.github.dogbone0714.freshness.link;

/** 連結檢查結果等級。 */
public enum LinkCheckLevel {
    /** 2xx，或重新導向後最終為 2xx。 */
    OK,
    /** 401/403/405/429 等：網站可能阻擋自動檢查，建議人工確認。 */
    WARN,
    /** 404、5xx、連線失敗或逾時。 */
    BROKEN
}
