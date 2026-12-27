package com.example.trading.integrity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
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

    @Test
    @DisplayName("Rows dated on a weekday holiday are WATCH and named, with their counts")
    void holidayDatedRowsAreListed() {
        // 2 Oct 2026 (Gandhi Jayanti, a Friday) and 28 May 2026 (Bakri Id, a Thursday) carry rows.
        DataHealth.Finding f = DataHealth.holidayDatedRows(
                Map.of(LocalDate.of(2026, 10, 2), 305L, LocalDate.of(2026, 5, 28), 288L),
                Map.of(LocalDate.of(2026, 10, 2), 66L));
        assertThat(f.severity()).isEqualTo(DataHealth.Severity.WATCH);
        assertThat(f.detail()).contains("2026-10-02").contains("2026-05-28").contains("Mahatma Gandhi Jayanti");
        assertThat(f.figure()).isEqualTo("2 dates, 593 screening rows, 66 picks");
    }

    @Test
    @DisplayName("No rows on a holiday is OK; an ordinary trading day is never flagged")
    void tradingDaysAreNotFlagged() {
        DataHealth.Finding f = DataHealth.holidayDatedRows(
                Map.of(LocalDate.of(2026, 12, 24), 300L),     // a Thursday, trading day
                Map.of(LocalDate.of(2026, 12, 24), 40L, LocalDate.of(2026, 10, 2), 0L));
        assertThat(f.severity()).isEqualTo(DataHealth.Severity.OK);
        assertThat(f.figure()).isEqualTo("0 dates");
    }

    @Test
    @DisplayName("A Saturday holiday is not flagged: the Saturday window ignores holidays by design")
    void saturdayHolidayIsNotFlagged() {
        // 21 Mar 2026, Id-Ul-Fitr, is a Saturday: the weekly screening rightly ran.
        DataHealth.Finding f = DataHealth.holidayDatedRows(
                Map.of(LocalDate.of(2026, 3, 21), 290L), Map.of(LocalDate.of(2026, 3, 21), 60L));
        assertThat(f.severity()).isEqualTo(DataHealth.Severity.OK);
    }

    @Test
    @DisplayName("The check is never PROBLEM, however many rows sit on holidays")
    void neverProblem() {
        DataHealth.Finding f = DataHealth.holidayDatedRows(
                Map.of(LocalDate.of(2026, 3, 26), 82L, LocalDate.of(2026, 5, 28), 288L,
                        LocalDate.of(2026, 9, 14), 278L, LocalDate.of(2026, 10, 2), 305L,
                        LocalDate.of(2026, 10, 20), 302L),
                Map.of(LocalDate.of(2026, 10, 20), 1000L));
        assertThat(f.severity()).isEqualTo(DataHealth.Severity.WATCH);
        assertThat(f.headline()).contains("5");
    }

    @Test
    @DisplayName("Null inputs mean nothing was counted, never a clean result")
    void nullIsNotChecked() {
        assertThat(DataHealth.holidayDatedRows(null, null).severity()).isEqualTo(DataHealth.Severity.WATCH);
    }
}
