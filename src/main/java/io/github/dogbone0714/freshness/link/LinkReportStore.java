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
import run.halo.app.extension.ExtensionUtil;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * 將連結檢查報告存在一個 ConfigMap 中（key＝文章名稱，value＝JSON），避免更動文章本身。
 */
@Component
public class LinkReportStore {

    static final String CONFIG_MAP_NAME = "data-freshness-alert-link-reports";
    static final String STATE_CONFIG_MAP_NAME = "data-freshness-alert-link-check-state";
    static final String STATE_KEY = "state";

    private static final Logger log = LoggerFactory.getLogger(LinkReportStore.class);

    private final ReactiveExtensionClient client;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public LinkReportStore(ReactiveExtensionClient client) {
        this.client = client;
    }

    /** 讀取時忽略刪除中的 ConfigMap（Halo 的刪除需等 finalizer 完成）。 */
    private Mono<ConfigMap> fetchActive(String name) {
        return client.fetch(ConfigMap.class, name).filter(c -> !ExtensionUtil.isDeleted(c));
    }

    public Mono<Map<String, LinkReport>> findAll() {
        return fetchActive(CONFIG_MAP_NAME)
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
        return fetchActive(CONFIG_MAP_NAME)
                .mapNotNull(configMap -> configMap.getData() == null ? null : configMap.getData().get(postName))
                .mapNotNull(this::read);
    }

    public Mono<LinkReport> save(LinkReport report) {
        return put(CONFIG_MAP_NAME, report.postName(), mapper.writeValueAsString(report)).thenReturn(report);
    }

    public Mono<LinkCheckRunState> getState() {
        return fetchActive(STATE_CONFIG_MAP_NAME)
                .mapNotNull(configMap -> configMap.getData() == null ? null : configMap.getData().get(STATE_KEY))
                .mapNotNull(json -> {
                    try {
                        return mapper.readValue(json, LinkCheckRunState.class);
                    } catch (Exception e) {
                        log.debug("Ignore malformed link check state: {}", json, e);
                        return null;
                    }
                });
    }

    public Mono<LinkCheckRunState> saveState(LinkCheckRunState state) {
        return put(STATE_CONFIG_MAP_NAME, STATE_KEY, mapper.writeValueAsString(state)).thenReturn(state);
    }

    private Mono<Void> put(String configMapName, String key, String json) {
        return Mono.defer(() -> client.fetch(ConfigMap.class, configMapName)
                        .flatMap(configMap -> {
                            var data = configMap.getData() == null
                                    ? new HashMap<String, String>()
                                    : new HashMap<>(configMap.getData());
                            data.put(key, json);
                            configMap.setData(data);
                            return client.update(configMap);
                        })
                        .switchIfEmpty(Mono.defer(() -> {
                            var configMap = new ConfigMap();
                            var metadata = new Metadata();
                            metadata.setName(configMapName);
                            configMap.setMetadata(metadata);
                            configMap.setData(new HashMap<>(Map.of(key, json)));
                            return client.create(configMap);
                        })))
                .retryWhen(Retry.backoff(5, Duration.ofMillis(100))
                        .filter(OptimisticLockingFailureException.class::isInstance))
                .then();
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
