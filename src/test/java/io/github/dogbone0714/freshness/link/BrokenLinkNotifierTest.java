package io.github.dogbone0714.freshness.link;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class BrokenLinkNotifierTest {

    private static LinkCheckResult r(String url, LinkCheckLevel level, Integer code, String error) {
        return new LinkCheckResult(url, "文字", level, code, null, error, 10);
    }

    private static LinkReport report(LinkCheckResult... results) {
        var list = List.of(results);
        int broken = (int) list.stream().filter(x -> x.level() == LinkCheckLevel.BROKEN).count();
        return new LinkReport("p", "2026-12-01T00:00:00Z", list.size(), 0, 0, broken, 0, list);
    }

    @Test
    void newlyBrokenComparesUrls() {
        var prev = report(r("https://a.gov.tw", LinkCheckLevel.BROKEN, 404, null),
                r("https://b.gov.tw", LinkCheckLevel.OK, 200, null));
        var cur = report(r("https://a.gov.tw", LinkCheckLevel.BROKEN, 404, null),
                r("https://b.gov.tw", LinkCheckLevel.BROKEN, 500, null),
                r("https://c.gov.tw", LinkCheckLevel.WARN, 403, null));
        assertThat(BrokenLinkNotifier.newlyBroken(prev, cur)).extracting(LinkCheckResult::url)
                .containsExactly("https://b.gov.tw");
        assertThat(BrokenLinkNotifier.newlyBroken(null, cur)).hasSize(2);
    }

    @Test
    void textAndReason() {
        var text = BrokenLinkNotifier.brokenLinksText(List.of(
                r("https://a.gov.tw", LinkCheckLevel.BROKEN, 404, null),
                r("https://x.gov.tw", LinkCheckLevel.BROKEN, null, "找不到主機")));
        assertThat(text).isEqualTo("- 文字：https://a.gov.tw（HTTP 404）\n- 文字：https://x.gov.tw（找不到主機）");
    }

    @Test
    void expressionsEscapeQuotes() {
        assertThat(BrokenLinkNotifier.ownerExpression("admin")).isEqualTo("props.postOwner == 'admin'");
        assertThat(BrokenLinkNotifier.extraExpression("o'neil")).isEqualTo("props.postOwner != 'o''neil'");
    }
}
