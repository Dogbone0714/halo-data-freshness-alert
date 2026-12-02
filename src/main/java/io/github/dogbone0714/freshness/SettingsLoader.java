package io.github.dogbone0714.freshness;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import run.halo.app.plugin.ReactiveSettingFetcher;
import tools.jackson.databind.JsonNode;

/**
 * 讀取外掛設定並轉為 {@link FreshnessSettings}。所有欄位都容錯，缺漏時回到預設值。
 */
@Component
public class SettingsLoader {

    private static final Logger log = LoggerFactory.getLogger(SettingsLoader.class);

    private final ReactiveSettingFetcher settingFetcher;

    public SettingsLoader(ReactiveSettingFetcher settingFetcher) {
        this.settingFetcher = settingFetcher;
    }

    public Mono<FreshnessSettings> load() {
        return settingFetcher
                .getSettingValues()
                .map(SettingsLoader::parse)
                .onErrorResume(e -> {
                    log.warn("Failed to load data-freshness-alert settings, using defaults", e);
                    return Mono.just(FreshnessSettings.defaults());
                })
                .defaultIfEmpty(FreshnessSettings.defaults());
    }

    static FreshnessSettings parse(Map<String, JsonNode> groups) {
        var d = FreshnessSettings.defaults();
        var basic = groups.get("basic");
        var notice = groups.get("notice");
        var categories = groups.get("categories");
        var links = groups.get("links");
        var notify = groups.get("notify");

        var fallback = "publishTime".equals(text(basic, "fallbackDate", "none"))
                ? FreshnessSettings.FallbackDate.PUBLISH_TIME
                : FreshnessSettings.FallbackDate.NONE;

        var displayMode =
                switch (text(notice, "displayMode", "expired")) {
                    case "always" -> FreshnessSettings.DisplayMode.ALWAYS;
                    case "expiredOrDueSoon" -> FreshnessSettings.DisplayMode.EXPIRED_OR_DUE_SOON;
                    default -> FreshnessSettings.DisplayMode.EXPIRED;
                };

        var position =
                switch (text(notice, "position", "top")) {
                    case "bottom" -> FreshnessSettings.Position.BOTTOM;
                    case "both" -> FreshnessSettings.Position.BOTH;
                    default -> FreshnessSettings.Position.TOP;
                };

        Map<String, Integer> categoryCycles = new LinkedHashMap<>();
        if (categories != null && categories.get("rules") != null && categories.get("rules").isArray()) {
            for (JsonNode rule : categories.get("rules")) {
                var category = text(rule, "category", "");
                var months = integer(rule, "cycleMonths", -1);
                if (StringUtils.hasText(category) && months >= 0) {
                    categoryCycles.merge(category, months, Math::min);
                }
            }
        }

        List<String> domains = new ArrayList<>();
        var rawDomains = text(links, "officialDomains", String.join("\n", d.officialDomains()));
        Arrays.stream(rawDomains.split("[\\r\\n,]+"))
                .map(String::trim)
                .map(s -> s.startsWith(".") ? s.substring(1) : s)
                .map(String::toLowerCase)
                .filter(StringUtils::hasText)
                .forEach(domains::add);

        return new FreshnessSettings(
                bool(basic, "enabled", d.enabled()),
                Math.max(0, integer(basic, "defaultCycleMonths", d.defaultCycleMonths())),
                fallback,
                Math.max(0, integer(basic, "dueSoonDays", d.dueSoonDays())),
                zone(text(basic, "zoneId", ""), d.zoneId()),
                displayMode,
                position,
                textOrDefault(notice, "expiredTemplate", d.expiredTemplate()),
                textOrDefault(notice, "dueSoonTemplate", d.dueSoonTemplate()),
                textOrDefault(notice, "freshTemplate", d.freshTemplate()),
                text(notice, "defaultNote", d.defaultNote()),
                Map.copyOf(categoryCycles),
                bool(links, "officialOnly", d.officialOnly()),
                List.copyOf(domains),
                Math.max(1, integer(links, "timeoutSeconds", d.timeoutSeconds())),
                new FreshnessSettings.Schedule(
                        switch (text(links, "scheduleFrequency", "weekly")) {
                            case "off" -> FreshnessSettings.Frequency.OFF;
                            case "daily" -> FreshnessSettings.Frequency.DAILY;
                            case "monthly" -> FreshnessSettings.Frequency.MONTHLY;
                            default -> FreshnessSettings.Frequency.WEEKLY;
                        },
                        Math.min(23, Math.max(0, integer(links, "scheduleHour", d.schedule().hour()))),
                        "attention".equals(text(links, "scheduleScope", "published"))
                                ? FreshnessSettings.ScheduleScope.ATTENTION
                                : FreshnessSettings.ScheduleScope.PUBLISHED),
                new FreshnessSettings.Notify(
                        bool(notify, "enabled", d.notification().enabled()),
                        !"always".equals(text(notify, "mode", "newOnly")),
                        bool(notify, "notifyOwner", d.notification().notifyOwner()),
                        Arrays.stream(text(notify, "users", "").split("[,，\\s]+"))
                                .map(String::trim)
                                .filter(StringUtils::hasText)
                                .distinct()
                                .toList()));
    }

    private static ZoneId zone(String value, ZoneId fallback) {
        if (!StringUtils.hasText(value)) {
            return fallback;
        }
        try {
            return ZoneId.of(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String text(JsonNode node, String field, String fallback) {
        if (node == null) {
            return fallback;
        }
        var value = node.get(field);
        if (value == null || value.isNull()) {
            return fallback;
        }
        return value.asString();
    }

    private static String textOrDefault(JsonNode node, String field, String fallback) {
        var value = text(node, field, fallback);
        return StringUtils.hasText(value) ? value : fallback;
    }

    private static int integer(JsonNode node, String field, int fallback) {
        if (node == null) {
            return fallback;
        }
        var value = node.get(field);
        if (value == null || value.isNull()) {
            return fallback;
        }
        if (value.isNumber()) {
            return value.asInt();
        }
        try {
            return Integer.parseInt(value.asString().trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean bool(JsonNode node, String field, boolean fallback) {
        if (node == null) {
            return fallback;
        }
        var value = node.get(field);
        if (value == null || value.isNull()) {
            return fallback;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        return Boolean.parseBoolean(value.asString());
    }
}
