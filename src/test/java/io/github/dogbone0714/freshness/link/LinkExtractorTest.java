package io.github.dogbone0714.freshness.link;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class LinkExtractorTest {

    @Test
    void extractsHttpLinksAndDedupes() {
        var html = """
                <p><a href="https://www.mol.gov.tw/1607/?a=1&amp;b=2#top" target="_blank">勞動部 <b>公告</b></a></p>
                <p><a class="x" href='https://www.mol.gov.tw/1607/?a=1&b=2'>重複</a></p>
                <a href="/relative">相對</a><a href="mailto:a@b.c">信</a>
                <a href="https://example.com">其他</a>
                """;
        var links = LinkExtractor.extract(html);
        assertThat(links).extracting(LinkExtractor.Link::url)
                .containsExactly("https://www.mol.gov.tw/1607/?a=1&b=2", "https://example.com");
        assertThat(links.get(0).text()).isEqualTo("勞動部 公告");
    }

    @Test
    void officialDomainMatching() {
        var domains = List.of("gov.tw", "edu.tw");
        assertThat(LinkExtractor.isOfficial("https://www.mol.gov.tw/x", domains)).isTrue();
        assertThat(LinkExtractor.isOfficial("https://gov.tw", domains)).isTrue();
        assertThat(LinkExtractor.isOfficial("https://notgov.tw", domains)).isFalse();
        assertThat(LinkExtractor.isOfficial("https://example.com", domains)).isFalse();
    }
}
