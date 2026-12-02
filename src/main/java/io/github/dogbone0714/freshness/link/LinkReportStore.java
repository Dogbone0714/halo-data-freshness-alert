package io.github.dogbone0714.freshness.link;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;
import run.halo.app.extension.ConfigMap;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * 將連結檢查報告存在一個 ConfigMap 中（key＝文章名稱，value＝JSON），避免更動文章本身。
 */
@Component
public class LinkReportStore {

    static final String CONFIG_MAP_NAME = "data-freshness-alert-link-reports";

    private static final Logger log = LoggerFactory.getLogger(LinkReportStore.class);

    private final ReactiveExtensionClient client;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public LinkReportStore(ReactiveExtensionClient client) {
        this.client = client;
    }

    public Mono<Map<String, LinkReport>> findAll() {
        return client.fetch(ConfigMap.class, CONFIG_MAP_NAME)
                .map(configMap -> {
                    var result = new HashMap<String, LinkReport>();
                    if (configMap.getData() != null) {
                        configMap.getData().forEach((postName, json) -> {
                            var report = read(json);
                            if (report != null) {
                                result.put(postName, report);
                            }
                        });
                    }
                    return (Map<String, LinkReport>) result;
                })
                .defaultIfEmpty(Map.of());
    }

    public Mono<LinkReport> find(String postName) {
        return client.fetch(ConfigMap.class, CONFIG_MAP_NAME)
                .mapNotNull(configMap -> configMap.getData() == null ? null : configMap.getData().get(postName))
                .mapNotNull(this::read);
    }

    public Mono<LinkReport> save(LinkReport report) {
        var json = mapper.writeValueAsString(report);
        return Mono.defer(() -> client.fetch(ConfigMap.class, CONFIG_MAP_NAME)
                        .flatMap(configMap -> {
                            var data = configMap.getData() == null
                                    ? new HashMap<String, String>()
                                    : new HashMap<>(configMap.getData());
                            data.put(report.postName(), json);
                            configMap.setData(data);
                            return client.update(configMap);
                        })
                        .switchIfEmpty(Mono.defer(() -> {
                            var configMap = new ConfigMap();
                            var metadata = new Metadata();
                            metadata.setName(CONFIG_MAP_NAME);
                            configMap.setMetadata(metadata);
                            configMap.setData(new HashMap<>(Map.of(report.postName(), json)));
                            return client.create(configMap);
                        })))
                .retryWhen(Retry.backoff(5, Duration.ofMillis(100))
                        .filter(OptimisticLockingFailureException.class::isInstance))
                .thenReturn(report);
    }

    private LinkReport read(String json) {
        try {
            return mapper.readValue(json, LinkReport.class);
        } catch (Exception e) {
            log.debug("Ignore malformed link report: {}", json, e);
            return null;
        }
    }
}
