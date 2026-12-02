package io.github.dogbone0714.freshness.link;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.channels.UnresolvedAddressException;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.api.Test;

class LinkCheckerTest {

    @Test
    void describesNestedCauses() {
        var dns = new IOException(new UnresolvedAddressException());
        assertThat(LinkChecker.describe(dns)).startsWith("找不到主機");

        var ssl = new IOException(new SSLHandshakeException("PKIX path building failed"));
        assertThat(LinkChecker.has(ssl, javax.net.ssl.SSLException.class)).isTrue();
        assertThat(LinkChecker.describe(ssl)).startsWith("SSL 憑證驗證失敗");
        assertThat(LinkChecker.levelOf(ssl)).isEqualTo(LinkCheckLevel.WARN);

        assertThat(LinkChecker.levelOf(dns)).isEqualTo(LinkCheckLevel.BROKEN);
        assertThat(LinkChecker.levelOf(new IOException(new java.net.ConnectException("refused"))))
                .isEqualTo(LinkCheckLevel.BROKEN);
    }

    @Test
    void treatsTimeoutAsNeedsManualCheck() {
        var timeout = new IOException(new java.net.http.HttpConnectTimeoutException("connect timed out"));
        assertThat(LinkChecker.levelOf(timeout)).isEqualTo(LinkCheckLevel.WARN);
        assertThat(LinkChecker.describe(timeout)).startsWith("逾時");
    }
}
