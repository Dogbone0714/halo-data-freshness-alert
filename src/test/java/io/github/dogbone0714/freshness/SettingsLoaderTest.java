package io.github.dogbone0714.freshness;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SettingsLoaderTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void parsesAllGroups() {
        Map<String, JsonNode> groups = Map.of(
                "basic", mapper.readTree("""
                        {"enabled":false,"defaultCycleMonths":"6","fallbackDate":"publishTime","dueSoonDays":14,
                         "zoneId":"Asia/Tokyo"}"""),
                "notice", mapper.readTree("""
                        {"displayMode":"always","position":"both","expiredTemplate":""}"""),
                "categories", mapper.readTree("""
                        {"rules":[{"category":"a","cycleMonths":6},{"category":"a","cycleMonths":3},
                                  {"category":"b","cycleMonths":"12"}]}"""),
                "links", mapper.readTree("""
                        {"officialOnly":false,"officialDomains":"gov.tw\\n .edu.tw \\n","timeoutSeconds":5,
                         "scheduleFrequency":"daily","scheduleHour":"30","scheduleScope":"attention"}"""),
                "notify", mapper.readTree("""
                        {"enabled":true,"mode":"always","notifyOwner":false,"users":" admin，editor , admin"}"""));
        var s = SettingsLoader.parse(groups);
        assertThat(s.enabled()).isFalse();
        assertThat(s.defaultCycleMonths()).isEqualTo(6);
        assertThat(s.fallbackDate()).isEqualTo(FreshnessSettings.FallbackDate.PUBLISH_TIME);
        assertThat(s.dueSoonDays()).isEqualTo(14);
        assertThat(s.zoneId().getId()).isEqualTo("Asia/Tokyo");
        assertThat(s.displayMode()).isEqualTo(FreshnessSettings.DisplayMode.ALWAYS);
        assertThat(s.position()).isEqualTo(FreshnessSettings.Position.BOTH);
        assertThat(s.expiredTemplate()).isEqualTo(FreshnessSettings.DEFAULT_EXPIRED_TEMPLATE);
        assertThat(s.categoryCycles()).containsEntry("a", 3).containsEntry("b", 12);
        assertThat(s.officialOnly()).isFalse();
        assertThat(s.officialDomains()).containsExactly("gov.tw", "edu.tw");
        assertThat(s.timeoutSeconds()).isEqualTo(5);
        assertThat(s.schedule().frequency()).isEqualTo(FreshnessSettings.Frequency.DAILY);
        assertThat(s.schedule().hour()).isEqualTo(23);
        assertThat(s.schedule().scope()).isEqualTo(FreshnessSettings.ScheduleScope.ATTENTION);
        assertThat(s.schedule().cron()).isEqualTo("0 0 23 * * *");
        assertThat(s.notification().newOnly()).isFalse();
        assertThat(s.notification().notifyOwner()).isFalse();
        assertThat(s.notification().users()).containsExactly("admin", "editor");
    }

    @Test
    void emptySettingsUseDefaults() {
        assertThat(SettingsLoader.parse(Map.of())).isEqualTo(FreshnessSettings.defaults());
    }
}
