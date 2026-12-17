package com.example.trading.integrity;

import com.example.trading.integrity.DataHealth.Finding;
import com.example.trading.integrity.DataHealth.Severity;
import com.example.trading.learning.ScreeningCoverage;
import com.example.trading.multibagger.MultibaggerScore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins when the morning briefing opens with a data warning (SPEC 44.6, B-194). The two runs used here
 * are the stored coverage rows of 14 Nov 2026, the first day of the NSE outage, and 16 Dec 2026, a
 * healthy day.
 */
class OutageNoticeTest {

    private static final LocalDate OUTAGE = LocalDate.of(2026, 11, 14);
    private static final LocalDate HEALTHY = LocalDate.of(2026, 12, 16);

    private static Finding row(String signal, int measured, int attempted, Double percent, Double sd,
                               Boolean collapsed, LocalDate date) {
        return DataHealth.coverage(signal, measured, attempted, 0, percent, sd, collapsed, date);
    }

    private static List<Finding> healthyRun() {
        return new ArrayList<>(List.of(
                row("TechnicalMomentum", 305, 305, 100.0, 34.9, false, HEALTHY),
                row("VolumeAccumulation", 305, 305, 100.0, 23.0, false, HEALTHY),
                row("RelativeStrength", 305, 305, 100.0, 30.1, false, HEALTHY),
                row("PriceStructure", 305, 305, 100.0, 16.4, false, HEALTHY),
                row("Valuation", 290, 305, 95.1, 25.6, false, HEALTHY),
                row("InstitutionalInterest", 300, 305, 98.4, 21.6, false, HEALTHY),
                row("FinancialQuality", 305, 305, 100.0, 16.1, false, HEALTHY)));
    }

    private static List<Finding> outageRun() {
        return new ArrayList<>(List.of(
                row("TechnicalMomentum", 274, 274, 100.0, 31.1, false, OUTAGE),
                row("VolumeAccumulation", 274, 274, 100.0, 26.3, false, OUTAGE),
                row("RelativeStrength", 274, 274, 100.0, 32.5, false, OUTAGE),
                row("PriceStructure", 274, 274, 100.0, 17.5, false, OUTAGE),
                row("Valuation", 0, 274, 0.0, null, null, OUTAGE),
                row("InstitutionalInterest", 0, 274, 0.0, null, null, OUTAGE),
                row("FinancialQuality", 274, 274, 100.0, 0.0, true, OUTAGE)));
    }

    @Test
    @DisplayName("The first day of the November outage is reported, naming all three dead parts")
    void firstDayOfTheOutageIsReported() {
        OutageNotice.Notice n = OutageNotice.from(outageRun());

        assertThat(n.isOutage()).isTrue();
        assertThat(n.scoreParts()).hasSize(3);
        assertThat(n.scoreParts().get(0)).startsWith("Valuation: measured on no stock at all (0 of 274 stocks)");
        assertThat(n.scoreParts().get(1)).startsWith("Institutional holding");
        assertThat(n.scoreParts().get(2)).startsWith("Financial quality: almost the same value on every stock");
        assertThat(n.unchecked()).isEmpty();
    }

    @Test
    @DisplayName("A healthy run says nothing")
    void healthyRunIsSilent() {
        assertThat(OutageNotice.from(healthyRun()).isEmpty()).isTrue();
    }

    @Test
    @DisplayName("A scored part measured on half the universe is reported, though the screen calls it only a watch")
    void aPartialOutageOfAScoredPartIsReported() {
        List<Finding> f = healthyRun();
        f.set(4, row("Valuation", 150, 305, 49.2, 25.0, false, HEALTHY));
        assertThat(f.get(4).severity()).isEqualTo(Severity.WATCH);
        assertThat(OutageNotice.from(f).scoreParts()).hasSize(1);
    }

    @Test
    @DisplayName("A signal outside the score never raises the alarm, whatever its severity")
    void anUnscoredSignalIsLeftToTheScreen() {
        List<Finding> f = healthyRun();
        f.add(row("CapexScore", 0, 305, 0.0, null, null, HEALTHY));
        assertThat(f.get(7).severity()).isEqualTo(Severity.PROBLEM);
        assertThat(OutageNotice.from(f).isEmpty()).isTrue();
    }

    @Test
    @DisplayName("A stopped source is reported; one missed session, which looks like a holiday, is not")
    void onlyAStoppedSourceIsReported() {
        LocalDate today = LocalDate.of(2026, 12, 16);
        List<Finding> quiet = healthyRun();
        quiet.add(DataHealth.freshness(DataHealth.SCHEDULE.get("ipoIssues"), LocalDate.of(2026, 12, 14),
                today.atTime(9, 30).atZone(java.time.ZoneId.of("Asia/Kolkata"))));
        assertThat(quiet.get(7).severity()).isEqualTo(Severity.WATCH);
        assertThat(OutageNotice.from(quiet).isEmpty()).isTrue();

        List<Finding> stopped = healthyRun();
        stopped.add(DataHealth.pitFeedFreshness(LocalDate.of(2026, 11, 9), today));
        OutageNotice.Notice n = OutageNotice.from(stopped);
        assertThat(n.isOutage()).isTrue();
        assertThat(n.sources()).singleElement().asString().contains("Insider filings", "2026-11-09");
    }

    @Test
    @DisplayName("A check that did not run is reported, and is not called an outage")
    void missingChecksAreNotSilence() {
        List<Finding> f = healthyRun();
        f.remove(4);
        OutageNotice.Notice n = OutageNotice.from(f);
        assertThat(n.isOutage()).isFalse();
        assertThat(n.isEmpty()).isFalse();
        assertThat(n.unchecked()).containsExactly("Valuation");

        assertThat(OutageNotice.from(List.of()).isEmpty()).isFalse();
        assertThat(OutageNotice.from(null).isEmpty()).isFalse();
    }

    @Test
    @DisplayName("Every scored part is a signal the screening really records, so a rename fails here")
    void scoredNamesMatchTheCoverageVector() {
        var recorded = ScreeningCoverage.compute(List.of(new MultibaggerScore())).stream()
                .map(ScreeningCoverage.SignalCoverage::signal).collect(Collectors.toSet());
        assertThat(recorded).containsAll(OutageNotice.SCORED.keySet());
        assertThat(OutageNotice.SCORED).hasSize(7);
    }
}
