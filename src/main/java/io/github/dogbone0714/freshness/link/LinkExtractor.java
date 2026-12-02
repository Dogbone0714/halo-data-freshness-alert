package io.github.dogbone0714.freshness.link;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

/**
 * 從文章 HTML 擷取外部連結。
 */
public final class LinkExtractor {

    private static final Pattern ANCHOR = Pattern.compile(
            "<a\\b[^>]*?\\bhref\\s*=\\s*([\"'])(.*?)\\1[^>]*>(.*?)</a\\s*>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAG = Pattern.compile("<[^>]+>");

    private LinkExtractor() {}

    public record Link(String url, String text) {}

    /** 擷取 http(s) 連結，依網址去除重複，保留第一次出現的文字。 */
    public static List<Link> extract(String html) {
        if (!StringUtils.hasText(html)) {
            return List.of();
        }
        var links = new LinkedHashMap<String, Link>();
        var matcher = ANCHOR.matcher(html);
        while (matcher.find()) {
            var href = HtmlUtils.htmlUnescape(matcher.group(2).trim());
            var lower = href.toLowerCase(Locale.ROOT);
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                continue;
            }
            var hashIndex = href.indexOf('#');
            var normalized = hashIndex >= 0 ? href.substring(0, hashIndex) : href;
            var text = HtmlUtils.htmlUnescape(TAG.matcher(matcher.group(3)).replaceAll(""))
                    .replaceAll("\\s+", " ")
                    .trim();
            links.putIfAbsent(normalized, new Link(normalized, text));
        }
        return new ArrayList<>(links.values());
    }

    /** 網址主機是否屬於任一官方網域（結尾比對）。 */
    public static boolean isOfficial(String url, List<String> domains) {
        String host;
        try {
            host = URI.create(url).getHost();
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (host == null) {
            return false;
        }
        var h = host.toLowerCase(Locale.ROOT);
        for (var domain : domains) {
            if (h.equals(domain) || h.endsWith("." + domain)) {
                return true;
            }
        }
        return false;
    }
}
