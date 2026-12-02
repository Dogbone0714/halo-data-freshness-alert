package io.github.dogbone0714.freshness;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;
import io.github.dogbone0714.freshness.link.LinkCheckScheduler;
import run.halo.app.core.extension.endpoint.CustomEndpoint;
import run.halo.app.extension.GroupVersion;

/**
 * 後台 API，路徑前綴為 /apis/console.api.freshness.dogbone0714.github.io/v1alpha1。
 */
@Component
public class FreshnessEndpoint implements CustomEndpoint {

    public static final String GROUP = "console.api.freshness.dogbone0714.github.io";

    private final FreshnessService service;
    private final LinkCheckScheduler scheduler;

    public FreshnessEndpoint(FreshnessService service, LinkCheckScheduler scheduler) {
        this.service = service;
        this.scheduler = scheduler;
    }

    public record MarkReviewedRequest(String date) {}

    @Override
    public RouterFunction<ServerResponse> endpoint() {
        return RouterFunctions.route()
                .GET("/posts", this::list)
                .POST("/posts/{name}/mark-reviewed", this::markReviewed)
                .POST("/posts/{name}/check-links", this::checkLinks)
                .GET("/posts/{name}/link-report", this::linkReport)
                .GET("/link-checks/-/status", request ->
                        scheduler.status().flatMap(status -> ServerResponse.ok().bodyValue(status)))
                .POST("/link-checks/-/run", request -> scheduler.triggerNow()
                        ? ServerResponse.accepted().build()
                        : ServerResponse.status(HttpStatus.CONFLICT).build())
                .build();
    }

    @Override
    public GroupVersion groupVersion() {
        return new GroupVersion(GROUP, "v1alpha1");
    }

    private Mono<ServerResponse> list(ServerRequest request) {
        return service.list().flatMap(body -> ServerResponse.ok().bodyValue(body));
    }

    private Mono<ServerResponse> markReviewed(ServerRequest request) {
        var name = request.pathVariable("name");
        return request.bodyToMono(MarkReviewedRequest.class)
                .onErrorResume(e -> Mono.empty())
                .map(body -> Optional.ofNullable(parseDate(body.date())))
                .defaultIfEmpty(Optional.empty())
                .flatMap(date -> service.markReviewed(name, date.orElse(null)))
                .flatMap(item -> ServerResponse.ok().bodyValue(item));
    }

    private Mono<ServerResponse> checkLinks(ServerRequest request) {
        return service.checkLinks(request.pathVariable("name"))
                .flatMap(report -> ServerResponse.ok().bodyValue(report));
    }

    private Mono<ServerResponse> linkReport(ServerRequest request) {
        return service.linkReport(request.pathVariable("name"))
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "尚未檢查過連結")))
                .flatMap(report -> ServerResponse.ok().bodyValue(report));
    }

    private static LocalDate parseDate(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new ServerWebInputException("日期格式需為 yyyy-MM-dd");
        }
    }
}
