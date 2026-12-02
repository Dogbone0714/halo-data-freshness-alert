package io.github.dogbone0714.freshness.link;

import java.util.List;

/**
 * 一篇文章的連結檢查報告。
 *
 * @param postName 文章 metadata.name
 * @param checkedAt 檢查時間（ISO-8601）
 * @param total 檢查的連結數
 * @param ok 正常數
 * @param warn 需人工確認數
 * @param broken 失效數
 * @param skipped 因非官方網域而略過的連結數
 * @param results 各連結結果
 */
public record LinkReport(
        String postName,
        String checkedAt,
        int total,
        int ok,
        int warn,
        int broken,
        int skipped,
        List<LinkCheckResult> results) {

    /** 不含明細的摘要，用於清單。 */
    public LinkReport summary() {
        return new LinkReport(postName, checkedAt, total, ok, warn, broken, skipped, null);
    }
}
