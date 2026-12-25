package io.github.dogbone0714.freshness.mcp;

import io.github.dogbone0714.freshness.FreshnessAnnotations;
import io.github.dogbone0714.freshness.FreshnessService;
import io.github.dogbone0714.freshness.FreshnessStatus;
import io.github.dogbone0714.freshness.PostFreshnessItem;
import io.github.dogbone0714.freshness.link.LinkCheckRunState;
import io.github.dogbone0714.freshness.link.LinkCheckScheduler;
import io.github.dogbone0714.freshness.link.LinkReport;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.mcpserver.api.McpToolAnnotations;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolException;
import run.halo.mcpserver.api.McpToolInvocation;
import run.halo.mcpserver.api.McpToolProvider;
import run.halo.mcpserver.api.McpToolResult;

/**
 * 提供給官方 MCP Server 插件的資料時效工具，對外名稱為 {@code data-freshness-alert__<name>}。
 *
 * <p>不可加上 {@code @Component}：必須由 {@link McpToolConfiguration} 依條件註冊，
 * 否則未安裝 MCP Server 時會因找不到 API 類別而無法啟動。
 */
public class FreshnessMcpToolProvider implements McpToolProvider {

    static final String CATEGORY = "資料時效";
    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;
    private static final int MAX_CYCLE_MONTHS = 120;
    private static final int MAX_NOTE_LENGTH = 500;

    private final FreshnessService service;
    private final LinkCheckScheduler scheduler;
    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    public FreshnessMcpToolProvider(FreshnessService service, LinkCheckScheduler scheduler) {
        this.service = service;
        this.scheduler = scheduler;
    }

    @Override
    public Flux<McpToolDefinition> tools() {
        return Flux.just(
                tool(
                        "list_posts",
                        "List posts by data freshness",
                        "List posts with their data freshness: verified date, review cycle, next review date and link "
                                + "check summary, most overdue first. Use status=[\"EXPIRED\",\"DUE_SOON\"] to find "
                                + "posts that need review. Statuses: EXPIRED (past the review date), DUE_SOON, FRESH, "
                                + "UNSET (no verified date), DISABLED (no reminder). counts always covers all posts.",
                        "列出文章時效",
                        "依時效狀態、關鍵字或是否有失效連結列出文章，過期最久的排最前面。",
                        McpToolAnnotations.readOnly("List posts by data freshness"),
                        schema(
                                props(
                                        "status",
                                        Map.of(
                                                "type", "array",
                                                "uniqueItems", true,
                                                "items", Map.of("type", "string", "enum", statusNames())),
                                        "keyword",
                                        Map.of("type", "string", "description", "Matches title or category name."),
                                        "published",
                                        Map.of("type", "boolean", "description", "Omit to include drafts as well."),
                                        "brokenLinksOnly",
                                        Map.of("type", "boolean", "default", false),
                                        "offset",
                                        Map.of("type", "integer", "minimum", 0, "default", 0),
                                        "limit",
                                        Map.of(
                                                "type", "integer",
                                                "minimum", 1,
                                                "maximum", MAX_LIMIT,
                                                "default", DEFAULT_LIMIT))),
                        this::listPosts),
                tool(
                        "get_post",
                        "Get data freshness of a post",
                        "Get the data freshness of one post, including the last link check report with every checked "
                                + "link (null when links were never checked).",
                        "查詢單篇文章時效",
                        "取得某篇文章的時效狀態，以及上次連結檢查的完整結果。",
                        McpToolAnnotations.readOnly("Get data freshness of a post"),
                        schema(props("postName", postNameSchema()), "postName"),
                        this::getPost),
                tool(
                        "mark_reviewed",
                        "Mark a post as reviewed",
                        "Set the verified date of a post after its facts were actually checked against official "
                                + "sources. Readers stop seeing the outdated notice, so never call this without a "
                                + "real review or an explicit user request. date defaults to today in the site's "
                                + "configured time zone.",
                        "標記已複查",
                        "更新文章的資料確認日（預設今天），讀者端的過期提示會隨之消失。",
                        new McpToolAnnotations(false, true, true, false, "Mark a post as reviewed"),
                        schema(
                                props(
                                        "postName",
                                        postNameSchema(),
                                        "date",
                                        Map.of(
                                                "type", "string",
                                                "description", "yyyy-MM-dd; must not be in the future.")),
                                "postName"),
                        this::markReviewed),
                tool(
                        "update_review_settings",
                        "Update review settings of a post",
                        "Change the review cycle and/or the reader notice note of a post. Omitted fields are kept. "
                                + "Does not change the verified date; use mark_reviewed for that.",
                        "設定複查週期",
                        "設定文章的建議複查週期與時效提示補充說明，不會更動資料確認日。",
                        new McpToolAnnotations(false, true, true, false, "Update review settings of a post"),
                        schema(
                                props(
                                        "postName",
                                        postNameSchema(),
                                        "cycleMonths",
                                        Map.of(
                                                "type", List.of("integer", "null"),
                                                "minimum", 0,
                                                "maximum", MAX_CYCLE_MONTHS,
                                                "description",
                                                        "Months between reviews; 0 disables the reminder; null "
                                                                + "falls back to the category or site default."),
                                        "note",
                                        Map.of(
                                                "type", "string",
                                                "maxLength", MAX_NOTE_LENGTH,
                                                "description", "Replaces {note} in the notice; empty clears it.")),
                                "postName"),
                        this::updateReviewSettings),
                tool(
                        "check_post_links",
                        "Check links of a post",
                        "Request the external links of a post right now and save the report. By default only official "
                                + "domains configured in the plugin (e.g. gov.tw) are checked; skipped counts the "
                                + "rest. BROKEN means dead; WARN (403, SSL, timeout) needs a human to confirm in a "
                                + "browser. May take a while for posts with many links.",
                        "檢查文章連結",
                        "立即檢查某篇文章中的連結並保存報告（不會發送通知）。",
                        new McpToolAnnotations(false, false, true, true, "Check links of a post"),
                        schema(props("postName", postNameSchema()), "postName"),
                        this::checkPostLinks),
                tool(
                        "get_link_check_status",
                        "Get site link check status",
                        "Get the site-wide link check schedule, whether a run is in progress, the last result and the "
                                + "next run time.",
                        "查詢全站連結檢查狀態",
                        "查詢排程設定、是否執行中、上次結果與下次執行時間。",
                        McpToolAnnotations.readOnly("Get site link check status"),
                        schema(props()),
                        invocation -> scheduler.status().map(s -> McpToolResult.success(statusMap(s)))),
                tool(
                        "run_site_link_check",
                        "Run site link check",
                        "Start a link check of all posts in the configured scope, in the background. Newly broken "
                                + "links may notify post authors, as configured. Poll get_link_check_status for the "
                                + "result. started=false means a run is already in progress.",
                        "立即檢查全站連結",
                        "在背景檢查全站文章連結；發現新的失效連結時，會依插件設定發送站內通知。",
                        new McpToolAnnotations(false, false, false, true, "Run site link check"),
                        schema(props()),
                        invocation -> Mono.fromSupplier(
                                () -> McpToolResult.success(Map.of("started", scheduler.triggerNow())))));
    }

    // ---------------------------------------------------------------- Handler

    private Mono<McpToolResult> listPosts(McpToolInvocation invocation) {
        var args = invocation.arguments();
        var statuses = statuses(args.get("status"));
        var keyword = optionalString(args, "keyword").strip().toLowerCase(Locale.ROOT);
        var published = optionalBoolean(args, "published");
        var brokenOnly = Boolean.TRUE.equals(optionalBoolean(args, "brokenLinksOnly"));
        int offset = integer(args, "offset", 0, 0, Integer.MAX_VALUE);
        int limit = integer(args, "limit", DEFAULT_LIMIT, 1, MAX_LIMIT);
        return service.list().map(response -> {
            var counts = new EnumMap<FreshnessStatus, Integer>(FreshnessStatus.class);
            for (var status : FreshnessStatus.values()) {
                counts.put(status, 0);
            }
            response.items().forEach(i -> counts.merge(i.freshness().status(), 1, Integer::sum));
            var matched = response.items().stream()
                    .filter(i -> statuses.isEmpty() || statuses.contains(i.freshness().status()))
                    .filter(i -> published == null || i.published() == published)
                    .filter(i -> !brokenOnly || (i.linkReport() != null && i.linkReport().broken() > 0))
                    .filter(i -> keyword.isEmpty() || matches(i, keyword))
                    .sorted(Comparator.comparing(
                                    (PostFreshnessItem i) -> i.freshness().daysUntilReview(),
                                    Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(PostFreshnessItem::name))
                    .toList();
            var items = matched.stream().skip(offset).limit(limit).map(i -> itemMap(i)).toList();
            var data = props(
                    "today", response.today().toString(),
                    "counts", counts,
                    "total", matched.size(),
                    "offset", offset,
                    "hasMore", (long) offset + items.size() < matched.size(),
                    "items", items);
            return McpToolResult.success(data);
        });
    }

    private Mono<McpToolResult> getPost(McpToolInvocation invocation) {
        var postName = requiredString(invocation.arguments(), "postName");
        return requirePost(postName).flatMap(item -> service.linkReport(postName)
                .map(FreshnessMcpToolProvider::reportMap)
                .defaultIfEmpty(Map.of())
                .map(report -> {
                    var data = itemMap(item);
                    data.put("linkReport", report.isEmpty() ? null : report);
                    return McpToolResult.success(data);
                }));
    }

    private Mono<McpToolResult> markReviewed(McpToolInvocation invocation) {
        var args = invocation.arguments();
        var postName = requiredString(args, "postName");
        var date = date(optionalString(args, "date").strip());
        var validated = date == null
                ? Mono.<Void>empty()
                : service.today().flatMap(today -> date.isAfter(today)
                        ? Mono.<Void>error(invalid("date must not be in the future (today is " + today + ")"))
                        : Mono.<Void>empty());
        return validated
                .then(Mono.defer(() -> requirePost(postName)))
                .then(Mono.defer(() -> service.markReviewed(postName, date)))
                .map(item -> McpToolResult.success(itemMap(item)));
    }

    private Mono<McpToolResult> updateReviewSettings(McpToolInvocation invocation) {
        var args = invocation.arguments();
        var postName = requiredString(args, "postName");
        var changes = new HashMap<String, String>();
        if (args.containsKey("cycleMonths")) {
            changes.put(
                    FreshnessAnnotations.REVIEW_CYCLE,
                    args.get("cycleMonths") == null
                            ? ""
                            : String.valueOf(integer(args, "cycleMonths", 0, 0, MAX_CYCLE_MONTHS)));
        }
        if (args.containsKey("note")) {
            var note = optionalString(args, "note").strip();
            if (note.length() > MAX_NOTE_LENGTH) {
                throw invalid("note must be at most " + MAX_NOTE_LENGTH + " characters");
            }
            changes.put(FreshnessAnnotations.NOTE, note);
        }
        if (changes.isEmpty()) {
            throw invalid("Provide cycleMonths and/or note");
        }
        return requirePost(postName)
                .then(Mono.defer(() -> service.updateAnnotations(postName, changes)))
                .map(item -> McpToolResult.success(itemMap(item)));
    }

    private Mono<McpToolResult> checkPostLinks(McpToolInvocation invocation) {
        var postName = requiredString(invocation.arguments(), "postName");
        return requirePost(postName)
                .then(Mono.defer(() -> service.checkLinks(postName)))
                .map(report -> McpToolResult.success(reportMap(report)));
    }

    private Mono<PostFreshnessItem> requirePost(String postName) {
        return service.find(postName)
                .switchIfEmpty(Mono.error(() -> new McpToolException("NOT_FOUND", "Post not found: " + postName)));
    }

    // ---------------------------------------------------------------- 輸出

    private static Map<String, Object> itemMap(PostFreshnessItem item) {
        var f = item.freshness();
        var report = item.linkReport();
        return props(
                "postName", item.name(),
                "title", item.title(),
                "permalink", item.permalink(),
                "published", item.published(),
                "visible", item.visible(),
                "categories", item.categories(),
                "status", f.status().name(),
                "verifiedDate", text(f.verifiedDate()),
                "dateSource", f.dateSource(),
                "cycleMonths", f.cycleMonths(),
                "cycleSource", f.cycleSource(),
                "nextReviewDate", text(f.nextReviewDate()),
                "daysUntilReview", f.daysUntilReview(),
                "note", f.note(),
                "linkSummary", report == null ? null : summaryMap(report));
    }

    private static Map<String, Object> summaryMap(LinkReport report) {
        return props(
                "checkedAt", report.checkedAt(),
                "total", report.total(),
                "ok", report.ok(),
                "warn", report.warn(),
                "broken", report.broken(),
                "skipped", report.skipped());
    }

    private static Map<String, Object> reportMap(LinkReport report) {
        var data = summaryMap(report);
        data.put(
                "results",
                report.results() == null
                        ? List.of()
                        : report.results().stream()
                                .map(r -> props(
                                        "url", r.url(),
                                        "text", r.text(),
                                        "level", r.level().name(),
                                        "statusCode", r.statusCode(),
                                        "finalUrl", r.finalUrl(),
                                        "error", r.error()))
                                .toList());
        return data;
    }

    private static Map<String, Object> statusMap(LinkCheckScheduler.Status status) {
        return props(
                "enabled", status.enabled(),
                "frequency", status.frequency(),
                "hour", status.hour(),
                "scope", status.scope(),
                "zoneId", status.zoneId(),
                "running", status.running(),
                "nextRunAt", status.nextRunAt(),
                "last", status.last() == null ? null : lastRunMap(status.last()));
    }

    private static Map<String, Object> lastRunMap(LinkCheckRunState last) {
        return props(
                "startedAt", last.lastRunAt(),
                "finishedAt", last.lastFinishedAt(),
                "trigger", last.trigger(),
                "checkedPosts", last.checkedPosts(),
                "postsWithBroken", last.postsWithBroken(),
                "brokenLinks", last.brokenLinks(),
                "warnLinks", last.warnLinks(),
                "notified", last.notified(),
                "error", last.error());
    }

    // ---------------------------------------------------------------- 輸入

    private static boolean matches(PostFreshnessItem item, String keyword) {
        return (item.title() != null && item.title().toLowerCase(Locale.ROOT).contains(keyword))
                || item.categories().stream().anyMatch(c -> c.toLowerCase(Locale.ROOT).contains(keyword));
    }

    private static List<FreshnessStatus> statuses(Object value) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw invalid("status must be an array");
        }
        return list.stream()
                .map(v -> Arrays.stream(FreshnessStatus.values())
                        .filter(s -> s.name().equals(v))
                        .findFirst()
                        .orElseThrow(() -> invalid("status must be one of " + statusNames())))
                .toList();
    }

    private static List<String> statusNames() {
        return Arrays.stream(FreshnessStatus.values()).map(Enum::name).toList();
    }

    private static LocalDate date(String value) {
        if (value.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw invalid("date must use the yyyy-MM-dd format");
        }
    }

    private static String requiredString(Map<String, Object> args, String key) {
        var value = optionalString(args, key).strip();
        if (value.isEmpty()) {
            throw invalid(key + " must be a non-empty string");
        }
        return value;
    }

    private static String optionalString(Map<String, Object> args, String key) {
        var value = args.get(key);
        if (value == null) {
            return "";
        }
        if (value instanceof String s) {
            return s;
        }
        throw invalid(key + " must be a string");
    }

    private static Boolean optionalBoolean(Map<String, Object> args, String key) {
        var value = args.get(key);
        if (value == null || value instanceof Boolean) {
            return (Boolean) value;
        }
        throw invalid(key + " must be a boolean");
    }

    private static int integer(Map<String, Object> args, String key, int fallback, int min, int max) {
        var value = args.get(key);
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number n && n.doubleValue() == n.longValue()
                && n.longValue() >= min && n.longValue() <= max) {
            return n.intValue();
        }
        throw invalid(key + " must be an integer between " + min + " and " + max);
    }

    private static McpToolException invalid(String message) {
        return new McpToolException("INVALID_ARGUMENT", message);
    }

    // ---------------------------------------------------------------- 工具定義輔助

    private McpToolDefinition tool(
            String name,
            String title,
            String description,
            String displayTitle,
            String displayDescription,
            McpToolAnnotations annotations,
            Map<String, Object> inputSchema,
            Function<McpToolInvocation, Mono<McpToolResult>> handler) {
        return McpToolDefinition.builder()
                .name(name)
                .title(title)
                .description(description)
                .displayTitle(displayTitle)
                .displayDescription(displayDescription)
                .category(CATEGORY)
                .inputSchema(inputSchema)
                .annotations(annotations)
                .permission(this::authenticated)
                // defer：讓同步拋出的參數錯誤也以 Mono error 回傳
                .handler(invocation -> Mono.defer(() -> handler.apply(invocation)))
                .build();
    }

    private Mono<Boolean> authenticated(McpToolInvocation invocation) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .map(trustResolver::isAuthenticated)
                .defaultIfEmpty(false);
    }

    private static Map<String, Object> postNameSchema() {
        return Map.of(
                "type", "string",
                "minLength", 1,
                "description", "Post metadata.name, e.g. from halo_list_posts or halo_search_content.");
    }

    private static Map<String, Object> schema(Map<String, Object> properties, String... required) {
        return props(
                "type", "object",
                "properties", properties,
                "required", List.of(required),
                "additionalProperties", false);
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    /** 保留順序且允許 null 值的 Map。 */
    private static Map<String, Object> props(Object... keyValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }
}
