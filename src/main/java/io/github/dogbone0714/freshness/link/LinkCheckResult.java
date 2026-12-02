package io.github.dogbone0714.freshness.link;

/**
 * 單一連結的檢查結果。
 *
 * @param url 文章中的連結
 * @param text 連結文字
 * @param level 結果等級
 * @param statusCode HTTP 狀態碼（連線失敗時為 null）
 * @param finalUrl 重新導向後的最終網址（與 url 相同時為 null）
 * @param error 錯誤訊息
 * @param durationMs 耗時（毫秒）
 */
public record LinkCheckResult(
        String url,
        String text,
        LinkCheckLevel level,
        Integer statusCode,
        String finalUrl,
        String error,
        long durationMs) {}
