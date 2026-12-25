package io.github.dogbone0714.freshness.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.dogbone0714.freshness.FreshnessAnnotations;
import io.github.dogbone0714.freshness.FreshnessService;
import io.github.dogbone0714.freshness.FreshnessSettings;
import io.github.dogbone0714.freshness.SettingsLoader;
import io.github.dogbone0714.freshness.link.LinkCheckLevel;
import io.github.dogbone0714.freshness.link.LinkCheckResult;
import io.github.dogbone0714.freshness.link.LinkCheckScheduler;
import io.github.dogbone0714.freshness.link.LinkChecker;
import io.github.dogbone0714.freshness.link.LinkReport;
import io.github.dogbone0714.freshness.link.LinkReportStore;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.content.PostContentService;
import run.halo.app.core.extension.content.Category;
import run.halo.app.core.extension.content.Post;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolException;
import run.halo.mcpserver.api.McpToolInvocation;
import tools.jackson.databind.json.JsonMapper;

class FreshnessMcpToolProviderTest {

    private final LocalDate today = LocalDate.now(FreshnessSettings.defaults().zoneId());
    private final ReactiveExtensionClient client = mock(ReactiveExtensionClient.class);
    private final LinkReportStore store = mock(LinkReportStore.class);
    private final LinkCheckScheduler scheduler = mock(LinkCheckScheduler.class);
    private FreshnessMcpToolProvider provider;

    @BeforeEach
    void setUp() {
        var settings = mock(SettingsLoader.class);
        when(settings.load()).thenReturn(Mono.just(FreshnessSettings.defaults()));
        when(client.listAll(any(), any(), any())).thenReturn(Flux.empty());
        when(client.fetch(any(Class.class), anyString())).thenReturn(Mono.empty());
        when(client.update(any(Post.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
        when(store.findAll()).thenReturn(Mono.just(Map.of()));
        when(store.find(anyString())).thenReturn(Mono.empty());
        provider = new FreshnessMcpToolProvider(
                new FreshnessService(client, settings, mock(PostContentService.class), mock(LinkChecker.class), store),
                scheduler);
    }

    private static Post post(String name, String title, LocalDate verified) {
        var post = new Post();
        post.setMetadata(new Metadata());
        post.getMetadata().setName(name);
        post.getMetadata().setLabels(new HashMap<>(Map.of(Post.PUBLISHED_LABEL, "true")));
        post.getMetadata().setAnnotations(new HashMap<>(Map.of("other", "keep")));
        if (verified != null) {
            post.getMetadata().getAnnotations().put(FreshnessAnnotations.VERIFIED_DATE, verified.toString());
        }
        post.setSpec(new Post.PostSpec());
        post.getSpec().setTitle(title);
        return post;
    }

    private void givenPosts(Post... posts) {
        when(client.listAll(org.mockito.ArgumentMatchers.eq(Post.class), any(), any())).thenReturn(Flux.just(posts));
        when(client.listAll(org.mockito.ArgumentMatchers.eq(Category.class), any(), any())).thenReturn(Flux.empty());
        Arrays.stream(posts).forEach(p -> {
            when(client.fetch(Post.class, p.getMetadata().getName())).thenReturn(Mono.just(p));
            when(client.get(Post.class, p.getMetadata().getName())).thenReturn(Mono.just(p));
        });
    }

    private McpToolDefinition tool(String name) {
        return provider.tools().filter(t -> t.name().equals(name)).blockFirst();
    }

    private Map<String, Object> call(String name, Map<String, Object> args) {
        var result = tool(name).handler().execute(new McpToolInvocation(name, args)).block();
        assertThat(result.error()).isFalse();
        // MCP Server 會把結果序列化成 JSON
        assertThat(JsonMapper.builder().build().writeValueAsString(result.structuredContent())).isNotBlank();
        return result.structuredContent();
    }

    @Test
    void listsMostOverdueFirstWithFiltersAndPaging() {
        givenPosts(
                post("fresh", "新文章", today),
                post("old", "舊文章", today.minusMonths(20)),
                post("older", "更舊文章", today.minusMonths(30)),
                post("unset", "未設定", null));

        assertThat(names(call("list_posts", Map.of()))).containsExactly("older", "old", "fresh", "unset");

        var expired = call("list_posts", Map.of("status", List.of("EXPIRED"), "limit", 1));
        assertThat(names(expired)).containsExactly("older");
        assertThat(expired).containsEntry("total", 2).containsEntry("hasMore", true);
        assertThat(names(call("list_posts", Map.of("keyword", "未設")))).containsExactly("unset");
        assertThat(names(call("list_posts", Map.of("brokenLinksOnly", true)))).isEmpty();
    }

    private static List<Object> names(Map<String, Object> data) {
        return ((List<?>) data.get("items")).stream().map(i -> (Object) ((Map<?, ?>) i).get("postName")).toList();
    }

    @Test
    void getPostIncludesFullLinkReport() {
        givenPosts(post("a", "A", today));
        assertThat(call("get_post", Map.of("postName", "a"))).containsEntry("linkReport", null);

        var link = new LinkCheckResult("https://x.gov.tw", "x", LinkCheckLevel.BROKEN, 404, null, null, 5);
        when(store.find("a")).thenReturn(Mono.just(new LinkReport("a", "t", 1, 0, 0, 1, 0, List.of(link))));
        var report = (Map<?, ?>) call("get_post", Map.of("postName", "a")).get("linkReport");
        assertThat((List<?>) report.get("results")).hasSize(1);
    }

    @Test
    void markReviewedDefaultsToTodayAndRejectsFuture() {
        var post = post("a", "A", today.minusMonths(20));
        givenPosts(post);

        assertThatThrownBy(() -> call("mark_reviewed", Map.of("postName", "a", "date", today.plusDays(1).toString())))
                .isInstanceOf(McpToolException.class);
        assertThatThrownBy(() -> call("mark_reviewed", Map.of("postName", "a", "date", "2026/01/01")))
                .isInstanceOf(McpToolException.class);
        verify(client, never()).update(any(Post.class));

        assertThat(call("mark_reviewed", Map.of("postName", "a")))
                .containsEntry("status", "FRESH")
                .containsEntry("verifiedDate", today.toString());
        assertThat(post.getMetadata().getAnnotations()).containsEntry("other", "keep");
    }

    @Test
    void updateReviewSettingsKeepsOmittedFields() {
        var post = post("a", "A", today);
        givenPosts(post);
        call("update_review_settings", Map.of("postName", "a", "cycleMonths", 6, "note", "說明"));
        assertThat(post.getMetadata().getAnnotations())
                .containsEntry(FreshnessAnnotations.REVIEW_CYCLE, "6")
                .containsEntry(FreshnessAnnotations.NOTE, "說明")
                .containsEntry(FreshnessAnnotations.VERIFIED_DATE, today.toString());

        var clear = new HashMap<String, Object>();
        clear.put("postName", "a");
        clear.put("cycleMonths", null);
        call("update_review_settings", clear);
        assertThat(post.getMetadata().getAnnotations())
                .doesNotContainKey(FreshnessAnnotations.REVIEW_CYCLE)
                .containsEntry(FreshnessAnnotations.NOTE, "說明");

        assertThatThrownBy(() -> call("update_review_settings", Map.of("postName", "a")))
                .isInstanceOf(McpToolException.class);
        assertThatThrownBy(() -> call("update_review_settings", Map.of("postName", "a", "cycleMonths", 1.5)))
                .isInstanceOf(McpToolException.class);
    }

    @Test
    void missingPostIsReportedAsNotFound() {
        for (var name : List.of("get_post", "mark_reviewed", "check_post_links")) {
            assertThatThrownBy(() -> call(name, Map.of("postName", "nope")))
                    .isInstanceOf(McpToolException.class)
                    .hasMessageContaining("nope");
        }
    }

    @Test
    void siteCheckReportsWhetherItStarted() {
        when(scheduler.triggerNow()).thenReturn(true, false);
        assertThat(call("run_site_link_check", Map.of())).containsEntry("started", true);
        assertThat(call("run_site_link_check", Map.of())).containsEntry("started", false);
    }

    @Test
    void everyToolRequiresAuthentication() {
        var user = new TestingAuthenticationToken("mcp", "n/a", "ROLE_x");
        provider.tools().toIterable().forEach(t -> {
            var check = t.permission().check(new McpToolInvocation(t.name(), Map.of()));
            assertThat(check.block()).isFalse();
            assertThat(check.contextWrite(ReactiveSecurityContextHolder.withAuthentication(user)).block()).isTrue();
        });
    }
}
