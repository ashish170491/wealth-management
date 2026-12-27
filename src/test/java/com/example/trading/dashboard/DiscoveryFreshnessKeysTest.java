package com.example.trading.dashboard;

import com.example.trading.api.MultibaggerController;
import com.example.trading.integrity.DataHealth;
import com.example.trading.multibagger.MultibaggerConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-052: the discovery page's two non-screening sources carry freshness stamps judged against
 * their own schedules, and the under-radar floors come from one place.
 */
class DiscoveryFreshnessKeysTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Test
    @DisplayName("Both keys are judged by Data Health")
    void bothKeysHaveASchedule() {
        assertThat(DataHealth.SCHEDULE).containsKeys("insiderDisclosures", "dynamicUniverse");
        assertThat(DataHealth.SCHEDULE.get("insiderDisclosures").saturday()).isFalse();
    }

    @Test
    @DisplayName("health() stamps both keys, from the tables they describe")
    void healthServesBothKeys() throws Exception {
        String service = Files.readString(Path.of(
                "src/main/java/com/example/trading/dashboard/DashboardService.java"));
        assertThat(service).contains("out.put(\"insiderDisclosures\"");
        assertThat(service).contains("insiderDisclosureRepository::findLatestCapturedAt");
        assertThat(service).contains("out.put(\"dynamicUniverse\"");
        assertThat(service).contains("dynamicUniverseRepository::findLatestUpdatedAt");
    }

    @Test
    @DisplayName("The weekly expansion funnel never reads stale on a weekday")
    void dynamicUniverseIsWeekly() {
        DataHealth.ScheduleSpec spec = DataHealth.SCHEDULE.get("dynamicUniverse");
        LocalDate saturday = LocalDate.of(2026, 12, 19);
        // Thursday 24 Dec, five weekdays after the Saturday run: still up to date.
        ZonedDateTime thursday = LocalDateTime.of(2026, 12, 24, 13, 0).atZone(IST);
        assertThat(DataHealth.freshness(spec, saturday, thursday).severity())
                .isEqualTo(DataHealth.Severity.OK);
        // Once the next Saturday window has closed, last week's stamp is one run behind.
        ZonedDateTime nextSunday = LocalDateTime.of(2026, 12, 27, 12, 0).atZone(IST);
        assertThat(DataHealth.freshness(spec, saturday, nextSunday).severity())
                .isNotEqualTo(DataHealth.Severity.OK);
    }

    @Test
    @DisplayName("Insider capture runs at 14:45 on weekdays")
    void insiderIsWeekdayAfternoon() {
        DataHealth.ScheduleSpec spec = DataHealth.SCHEDULE.get("insiderDisclosures");
        assertThat(spec.hour()).isEqualTo(14);
        assertThat(spec.minute()).isEqualTo(45);
    }

    @Test
    @DisplayName("The under-radar composite floor is one named constant, matching SPEC 12.10")
    void underRadarCompositeFloorHasOneSource() throws Exception {
        assertThat(MultibaggerConfig.UNDER_RADAR_MIN_COMPOSITE).isEqualTo(65);
        String controller = Files.readString(Path.of(
                "src/main/java/com/example/trading/api/MultibaggerController.java"));
        assertThat(controller).doesNotContain("getCompositeScore() >= 65");
        assertThat(controller).contains("UNDER_RADAR_MIN_COMPOSITE");
        // The screener payload the discovery page loads carries both floors.
        assertThat(DashboardDto.ScreenerResponse.class.getRecordComponents())
                .anySatisfy(c -> assertThat(c.getName()).isEqualTo("underRadarFloors"));
        assertThat(MultibaggerController.class).isNotNull();
    }
}
