package com.example.trading.integrity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The data-health screen and NSE's holiday list (B-204).
 *
 * <p>Once every job skips on a holiday, a holiday must stop counting as a session the job owed.
 * Otherwise the screen would call a correctly idle job "one session behind" after every holiday,
 * and the reader learns to ignore the colour.
 */
class DataHealthHolidayTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private static DataHealth.ScheduleSpec weekday1030() {
        return DataHealth.resolve(DataHealth.SCHEDULE.get("holdingsAnalyzed"), "0 30 10 * * MON-FRI");
    }

    @Test
    @DisplayName("A weekday job owes nothing for a holiday: Thursday's row is current after Christmas Friday")
    void holidayIsNotAMissedSession() {
        // 24 Dec 2026 is a Thursday, 25 Dec the Christmas holiday, 28 Dec the next Monday.
        DataHealth.Finding onSat = DataHealth.freshness(weekday1030(), LocalDate.of(2026, 12, 24),
                ZonedDateTime.of(2026, 12, 26, 12, 0, 0, 0, IST));
        assertThat(onSat.severity()).isEqualTo(DataHealth.Severity.OK);
        DataHealth.Finding monMorning = DataHealth.freshness(weekday1030(), LocalDate.of(2026, 12, 24),
                ZonedDateTime.of(2026, 12, 28, 9, 0, 0, 0, IST));
        assertThat(monMorning.severity()).isEqualTo(DataHealth.Severity.OK);
    }

    @Test
    @DisplayName("A real missed session either side of a holiday is still counted")
    void missedDayNextToAHolidayStillCounts() {
        // Newest row 23 Dec; 24 Dec (a trading day) was missed; checked on Monday 28th after 10:30.
        DataHealth.Finding f = DataHealth.freshness(weekday1030(), LocalDate.of(2026, 12, 23),
                ZonedDateTime.of(2026, 12, 28, 12, 0, 0, 0, IST));
        // 24th and 28th owed, 25th not: two sessions.
        assertThat(f.figure()).startsWith("2 sessions behind");
    }

    @Test
    @DisplayName("The holiday-list check: OK while covered, WATCH from November without next year, never PROBLEM")
    void holidayListCheck() {
        LocalDate dec = LocalDate.of(2026, 12, 25);
        assertThat(DataHealth.holidayCalendar(Set.of(2026, 2027), dec, dec).severity())
                .isEqualTo(DataHealth.Severity.OK);
        DataHealth.Finding late = DataHealth.holidayCalendar(Set.of(2026), dec, LocalDate.of(2026, 11, 2));
        assertThat(late.severity()).isEqualTo(DataHealth.Severity.WATCH);
        assertThat(late.headline()).contains("2027");
        assertThat(DataHealth.holidayCalendar(Set.of(2026), dec, LocalDate.of(2026, 10, 30)).severity())
                .isEqualTo(DataHealth.Severity.OK);
        DataHealth.Finding none = DataHealth.holidayCalendar(Set.of(), null, LocalDate.of(2028, 3, 1));
        assertThat(none.severity()).isEqualTo(DataHealth.Severity.WATCH);
        assertThat(none.detail()).contains("every weekday counts as a trading day");
    }
}
