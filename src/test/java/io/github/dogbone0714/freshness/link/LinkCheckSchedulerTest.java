package io.github.dogbone0714.freshness.link;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class LinkCheckSchedulerTest {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final String WEEKLY_3AM = "0 0 3 * * MON";

    @Test
    void nextRunUsesConfiguredZone() {
        // 2026-12-02（週三）12:00 台北 → 下一次是 2026-12-07（週一）03:00 台北 = 前一天 19:00 UTC
        var from = Instant.parse("2026-12-02T04:00:00Z");
        assertThat(LinkCheckScheduler.nextRun(WEEKLY_3AM, from, TAIPEI))
                .isEqualTo(Instant.parse("2026-12-06T19:00:00Z"));
    }

    @Test
    void dueOnlyAfterNextRun() {
        var lastRun = Instant.parse("2026-11-30T19:00:00Z"); // 週一 03:00 台北
        assertThat(LinkCheckScheduler.isDue(WEEKLY_3AM, lastRun, Instant.parse("2026-12-06T18:59:00Z"), TAIPEI))
                .isFalse();
        assertThat(LinkCheckScheduler.isDue(WEEKLY_3AM, lastRun, Instant.parse("2026-12-06T19:04:00Z"), TAIPEI))
                .isTrue();
        // 停機一陣子後恢復，只會補跑一次（下一次從新的 lastRun 起算）
        assertThat(LinkCheckScheduler.isDue(WEEKLY_3AM, lastRun, Instant.parse("2027-01-20T00:00:00Z"), TAIPEI))
                .isTrue();
    }

    @Test
    void basisPrefersLastRun() {
        var state = new LinkCheckRunState("2026-01-01T00:00:00Z", "2026-06-01T00:00:00Z", null, "schedule",
                null, null, null, null, null, null);
        assertThat(LinkCheckScheduler.basis(state)).isEqualTo(Instant.parse("2026-06-01T00:00:00Z"));
        assertThat(LinkCheckScheduler.basis(LinkCheckRunState.anchored("2026-01-01T00:00:00Z")))
                .isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
    }
}
