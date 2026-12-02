package io.github.dogbone0714.freshness;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class NoticeRendererTest {

    @Test
    void rendersExpiredNoticeWithDefaultNote() {
        var result = new FreshnessResult(FreshnessStatus.EXPIRED, LocalDate.of(2025, 12, 1), "annotation",
                12, "default", LocalDate.of(2026, 12, 1), -1L, 12L, null);
        var html = NoticeRenderer.render(result, FreshnessSettings.defaults());
        assertThat(html)
                .contains("halo-freshness-notice--expired")
                .contains("本文資料整理於 2025/12，已超過 12 個月，請以官方最新公告為準。");
    }

    @Test
    void escapesAuthorNote() {
        var result = new FreshnessResult(FreshnessStatus.EXPIRED, LocalDate.of(2025, 12, 1), "annotation",
                12, "default", LocalDate.of(2026, 12, 1), -1L, 12L, "<script>x</script>");
        var html = NoticeRenderer.render(result, FreshnessSettings.defaults());
        assertThat(html).doesNotContain("<script>").contains("&lt;script&gt;");
    }

    @Test
    void displayRules() {
        var d = FreshnessSettings.defaults();
        var fresh = new FreshnessResult(FreshnessStatus.FRESH, LocalDate.now(), "annotation", 12, "default",
                null, 100L, 0L, null);
        assertThat(NoticeRenderer.shouldDisplay(fresh, d)).isFalse();
        var expired = new FreshnessResult(FreshnessStatus.EXPIRED, LocalDate.now(), "annotation", 12,
                "default", null, -1L, 13L, null);
        assertThat(NoticeRenderer.shouldDisplay(expired, d)).isTrue();
    }
}
