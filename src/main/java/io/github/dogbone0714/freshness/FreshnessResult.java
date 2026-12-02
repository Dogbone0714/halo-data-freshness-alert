package io.github.dogbone0714.freshness;

import java.time.LocalDate;

/**
 * 單篇文章的時效計算結果。
 *
 * @param status 狀態
 * @param verifiedDate 資料確認日（可能為 null）
 * @param dateSource 確認日來源：annotation / publishTime / none
 * @param cycleMonths 套用的複查週期（月）
 * @param cycleSource 週期來源：post / category / default
 * @param nextReviewDate 建議複查日（可能為 null）
 * @param daysUntilReview 距複查日天數，負數代表已逾期（可能為 null）
 * @param elapsedMonths 從確認日至今經過的整月數（可能為 null）
 * @param note 文章自訂補充說明
 */
public record FreshnessResult(
        FreshnessStatus status,
        LocalDate verifiedDate,
        String dateSource,
        int cycleMonths,
        String cycleSource,
        LocalDate nextReviewDate,
        Long daysUntilReview,
        Long elapsedMonths,
        String note) {}
