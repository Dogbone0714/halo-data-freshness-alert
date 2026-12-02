package io.github.dogbone0714.freshness.link;

import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * 以 HEAD（失敗時改用 GET）檢查連結是否仍可連線。
 */
@Component
public class LinkChecker {

    /**
     * 使用一般瀏覽器的 User-Agent：不少政府網站的 WAF 會對看起來像爬蟲的請求直接丟包（不回應），
     * 結果就是檢查端只看到「逾時」。
     */
    static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final Set<Integer> WARN_CODES = Set.of(401, 403, 405, 406, 429, 999);
    private static final int CONCURRENCY = 4;

    private final HttpClient httpClient;

    public LinkChecker() {
        this.httpClient = HttpClient.newBuilder()
                // 部分網站（舊版 IIS、F5 等負載平衡器）與 Java 的 HTTP/2 協商後會卡住不回應，固定使用 HTTP/1.1
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .proxy(ProxySelector.getDefault())
                .build();
    }

    public Flux<LinkCheckResult> checkAll(List<LinkExtractor.Link> links, Duration timeout) {
        return Flux.fromIterable(links).flatMapSequential(link -> check(link, timeout), CONCURRENCY);
    }

    public Mono<LinkCheckResult> check(LinkExtractor.Link link, Duration timeout) {
        final URI uri;
        try {
            uri = URI.create(link.url());
        } catch (IllegalArgumentException e) {
            return Mono.just(new LinkCheckResult(
                    link.url(), link.text(), LinkCheckLevel.BROKEN, null, null, "網址格式錯誤", 0));
        }
        var start = System.nanoTime();
        return send(uri, "HEAD", timeout)
                .flatMap(response -> response.statusCode() >= 400
                        ? send(uri, "GET", timeout).onErrorResume(e -> Mono.just(response))
                        : Mono.just(response))
                .onErrorResume(e -> send(uri, "GET", timeout))
                .map(response -> toResult(link, response, elapsed(start)))
                .onErrorResume(e -> Mono.just(toErrorResult(link, e, elapsed(start))));
    }

    private Mono<HttpResponse<Void>> send(URI uri, String method, Duration timeout) {
        return Mono.defer(() -> {
            var request = HttpRequest.newBuilder(uri)
                    .timeout(timeout)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-TW,zh;q=0.9,en;q=0.8")
                    .method(method, HttpRequest.BodyPublishers.noBody())
                    .build();
            return Mono.fromFuture(httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding()));
        });
    }

    private static LinkCheckResult toResult(LinkExtractor.Link link, HttpResponse<Void> response, long ms) {
        int code = response.statusCode();
        LinkCheckLevel level;
        if (code >= 200 && code < 400) {
            level = LinkCheckLevel.OK;
        } else if (WARN_CODES.contains(code)) {
            level = LinkCheckLevel.WARN;
        } else {
            level = LinkCheckLevel.BROKEN;
        }
        var finalUrl = response.uri().toString();
        return new LinkCheckResult(
                link.url(), link.text(), level, code, finalUrl.equals(link.url()) ? null : finalUrl, null, ms);
    }

    private static long elapsed(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }

    private LinkCheckResult toErrorResult(LinkExtractor.Link link, Throwable e, long ms) {
        return new LinkCheckResult(link.url(), link.text(), levelOf(e), null, null, describe(e), ms);
    }

    /**
     * 只有能確定連結已失效的錯誤（例如找不到主機、連線被拒）才列為失效。
     * <ul>
     *   <li>SSL：台灣政府網站常見中繼憑證不完整，瀏覽器可自動補齊但 Java 會驗證失敗。</li>
     *   <li>逾時：常見原因是網站只允許台灣 IP、或擋掉機房 IP，瀏覽器開得了不代表伺服器連得到。</li>
     * </ul>
     * 這兩種都列為「待人工確認」。
     */
    static LinkCheckLevel levelOf(Throwable e) {
        return has(e, javax.net.ssl.SSLException.class) || isTimeout(e) ? LinkCheckLevel.WARN : LinkCheckLevel.BROKEN;
    }

    static boolean isTimeout(Throwable e) {
        return has(e, java.net.http.HttpTimeoutException.class)
                || has(e, java.util.concurrent.TimeoutException.class)
                || has(e, java.net.SocketTimeoutException.class);
    }

    static boolean has(Throwable e, Class<? extends Throwable> type) {
        for (var t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }

    static String describe(Throwable e) {
        if (isTimeout(e)) {
            return "逾時：伺服器沒有回應（網站可能只允許台灣 IP 或阻擋機房 IP，請用瀏覽器確認）";
        }
        if (has(e, java.net.UnknownHostException.class) || has(e, java.nio.channels.UnresolvedAddressException.class)) {
            return "找不到主機（DNS 查無此網域）";
        }
        if (has(e, java.net.ConnectException.class)) {
            return "無法連線";
        }
        if (has(e, javax.net.ssl.SSLException.class)) {
            return "SSL 憑證驗證失敗（瀏覽器可能仍可開啟，請人工確認）";
        }
        var root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        var name = root.getClass().getSimpleName();
        return root.getMessage() == null ? name : name + ": " + root.getMessage();
    }
}
