package io.github.dogbone0714.freshness;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FreshnessEvaluatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    private static FreshnessSettings settings(Map<String, Integer> categoryCycles,
            FreshnessSettings.FallbackDate fallback) {
        var d = FreshnessSettings.defaults();
        return new FreshnessSettings(d.enabled(), 12, fallback, 30, d.zoneId(), d.displayMode(),
                d.position(), d.expiredTemplate(), d.dueSoonTemplate(), d.freshTemplate(), d.defaultNote(),
                categoryCycles, d.officialOnly(), d.officialDomains(), d.timeoutSeconds(),
                d.schedule(), d.notification());
    }

    @Test
    void expiredWhenCycleElapsed() {
        var r = FreshnessEvaluator.evaluate("2025-11-30", null, null, List.of(), null,
                settings(Map.of(), FreshnessSettings.FallbackDate.NONE), TODAY);
        assertThat(r.status()).isEqualTo(FreshnessStatus.EXPIRED);
        assertThat(r.cycleMonths()).isEqualTo(12);
        assertThat(r.cycleSource()).isEqualTo("default");
        assertThat(r.nextReviewDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(r.daysUntilReview()).isEqualTo(-2);
        assertThat(r.elapsedMonths()).isEqualTo(12);
    }

    @Test
    void dueSoonWithinThreshold() {
        var r = FreshnessEvaluator.evaluate("2026-06-20", "6", null, List.of(), null,
                settings(Map.of(), FreshnessSettings.FallbackDate.NONE), TODAY);
        assertThat(r.status()).isEqualTo(FreshnessStatus.DUE_SOON);
        assertThat(r.cycleSource()).isEqualTo("post");
    }

    @Test
    void freshOtherwise() {
        var r = FreshnessEvaluator.evaluate("2026/12/01", null, null, List.of(), null,
                settings(Map.of(), FreshnessSettings.FallbackDate.NONE), TODAY);
        assertThat(r.status()).isEqualTo(FreshnessStatus.FRESH);
        assertThat(r.verifiedDate()).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void categoryCycleUsesShortestAndPostOverrides() {
        var s = settings(Map.of("startup", 6, "special", 12), FreshnessSettings.FallbackDate.NONE);
        var byCategory = FreshnessEvaluator.evaluate("2026-05-01", null, null,
                List.of("special", "startup"), null, s, TODAY);
        assertThat(byCategory.cycleMonths()).isEqualTo(6);
        assertThat(byCategory.cycleSource()).isEqualTo("category");
        assertThat(byCategory.status()).isEqualTo(FreshnessStatus.EXPIRED);

        var byPost = FreshnessEvaluator.evaluate("2026-05-01", "24", null,
                List.of("startup"), null, s, TODAY);
        assertThat(byPost.cycleMonths()).isEqualTo(24);
        assertThat(byPost.status()).isEqualTo(FreshnessStatus.FRESH);
    }

    @Test
    void unsetAndDisabled() {
        var s = settings(Map.of(), FreshnessSettings.FallbackDate.NONE);
        assertThat(FreshnessEvaluator.evaluate(null, null, null, null, null, s, TODAY).status())
                .isEqualTo(FreshnessStatus.UNSET);
        assertThat(FreshnessEvaluator.evaluate("2020-01-01", "0", null, null, null, s, TODAY).status())
                .isEqualTo(FreshnessStatus.DISABLED);
    }

    @Test
    void fallbackToPublishTime() {
        var s = settings(Map.of(), FreshnessSettings.FallbackDate.PUBLISH_TIME);
        var r = FreshnessEvaluator.evaluate(null, null, null, null,
                Instant.parse("2024-03-01T00:00:00Z"), s, TODAY);
        assertThat(r.status()).isEqualTo(FreshnessStatus.EXPIRED);
        assertThat(r.dateSource()).isEqualTo("publishTime");
    }
}
