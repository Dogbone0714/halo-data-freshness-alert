package io.github.dogbone0714.freshness;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.util.StringUtils;
import run.halo.app.core.extension.content.Post;

/**
 * 純計算邏輯：依文章 annotations、分類與外掛設定算出時效狀態。
 */
public final class FreshnessEvaluator {

    private FreshnessEvaluator() {}

    public static FreshnessResult evaluate(Post post, FreshnessSettings settings, LocalDate today) {
        Map<String, String> annotations = post.getMetadata().getAnnotations();
        if (annotations == null) {
            annotations = Map.of();
        }
        List<String> categories = post.getSpec() == null ? null : post.getSpec().getCategories();
        Instant publishTime = post.getSpec() == null ? null : post.getSpec().getPublishTime();
        return evaluate(
                annotations.get(FreshnessAnnotations.VERIFIED_DATE),
                annotations.get(FreshnessAnnotations.REVIEW_CYCLE),
                annotations.get(FreshnessAnnotations.NOTE),
                categories,
                publishTime,
                settings,
                today);
    }

    static FreshnessResult evaluate(
            String rawVerifiedDate,
            String rawCycle,
            String note,
            List<String> categories,
            Instant publishTime,
            FreshnessSettings settings,
            LocalDate today) {
        // 1. 決定週期：文章 > 分類（取最短）> 全站預設
        int cycle = settings.defaultCycleMonths();
        String cycleSource = "default";
        Integer postCycle = parseCycle(rawCycle);
        if (postCycle != null) {
            cycle = postCycle;
            cycleSource = "post";
        } else if (categories != null && !settings.categoryCycles().isEmpty()) {
            var categoryCycle = categories.stream()
                    .filter(Objects::nonNull)
                    .map(settings.categoryCycles()::get)
                    .filter(Objects::nonNull)
                    .min(Integer::compareTo);
            if (categoryCycle.isPresent()) {
                cycle = categoryCycle.get();
                cycleSource = "category";
            }
        }

        // 2. 決定資料確認日
        LocalDate verified = parseDate(rawVerifiedDate);
        String dateSource = verified != null ? "annotation" : "none";
        if (verified == null
                && settings.fallbackDate() == FreshnessSettings.FallbackDate.PUBLISH_TIME
                && publishTime != null) {
            verified = publishTime.atZone(settings.zoneId()).toLocalDate();
            dateSource = "publishTime";
        }

        String trimmedNote = StringUtils.hasText(note) ? note.trim() : null;

        if (cycle <= 0) {
            return new FreshnessResult(
                    FreshnessStatus.DISABLED, verified, dateSource, 0, cycleSource, null, null,
                    elapsed(verified, today), trimmedNote);
        }
        if (verified == null) {
            return new FreshnessResult(
                    FreshnessStatus.UNSET, null, dateSource, cycle, cycleSource, null, null, null, trimmedNote);
        }

        LocalDate next = verified.plusMonths(cycle);
        long daysUntil = ChronoUnit.DAYS.between(today, next);
        FreshnessStatus status;
        if (daysUntil <= 0) {
            status = FreshnessStatus.EXPIRED;
        } else if (daysUntil <= settings.dueSoonDays()) {
            status = FreshnessStatus.DUE_SOON;
        } else {
            status = FreshnessStatus.FRESH;
        }
        return new FreshnessResult(
                status, verified, dateSource, cycle, cycleSource, next, daysUntil, elapsed(verified, today),
                trimmedNote);
    }

    private static Long elapsed(LocalDate verified, LocalDate today) {
        if (verified == null) {
            return null;
        }
        return Math.max(0, ChronoUnit.MONTHS.between(verified, today));
    }

    static Integer parseCycle(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static LocalDate parseDate(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        var value = raw.trim();
        // 相容 2026/12/01、2026-12-01T00:00 等格式
        value = value.replace('/', '-');
        if (value.length() > 10) {
            value = value.substring(0, 10);
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
