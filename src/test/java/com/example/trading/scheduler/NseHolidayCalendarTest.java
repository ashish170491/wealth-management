package com.example.trading.scheduler;

import com.example.trading.jobs.JobOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pins the NSE holiday calendar (B-204).
 *
 * <p>Without it, 25 December 2026 would have run every job against a closed market: a screening
 * dated the holiday on the previous day's prices, every pick recorded a second time, the usual
 * emails. The app was stopped by hand that day.
 */
class NseHolidayCalendarTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Test
    @DisplayName("The shipped list is NSE's own: 20 equity holidays in 2026, 18 in 2027, Christmas 2026 among them")
    void shippedListMatchesNse() {
        assertThat(NseHolidayCalendar.coveredYears()).contains(2026, 2027);
        assertThat(NseHolidayCalendar.isHoliday(LocalDate.of(2026, 12, 25))).isTrue();
        assertThat(NseHolidayCalendar.holidayName(LocalDate.of(2026, 12, 25))).contains("Christmas");
        assertThat(NseHolidayCalendar.isHoliday(LocalDate.of(2026, 12, 24))).isFalse();
        // Counted against NSE's holiday-master API (segment CM) on 2026-12-25.
        long y2026 = countIn(2026), y2027 = countIn(2027);
        assertThat(y2026).isEqualTo(20);
        assertThat(y2027).isEqualTo(18);
    }

    private static long countIn(int year) {
        return LocalDate.of(year, 1, 1).datesUntil(LocalDate.of(year + 1, 1, 1))
                .filter(NseHolidayCalendar::isHoliday).count();
    }

    @Test
    @DisplayName("On a holiday the market is closed all day; the trading day before it is unaffected")
    void holidayClosesTheMarket() {
        ZonedDateTime christmasNoon = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, IST);
        assertThat(MarketHoursService.isMarketOpenAt(christmasNoon)).isFalse();
        assertThat(MarketHoursService.isMarketOpenAt(christmasNoon.minusDays(1))).isTrue();
        assertThat(MarketHoursService.isTradingDay(LocalDate.of(2026, 12, 25))).isFalse();
        assertThat(MarketHoursService.isTradingDay(LocalDate.of(2026, 12, 24))).isTrue();
        assertThat(MarketHoursService.isTradingDay(LocalDate.of(2026, 12, 26))).isFalse(); // a Saturday
    }

    @Test
    @DisplayName("The Saturday screening window does not depend on the exchange: a Saturday holiday still screens")
    void saturdayCarveOutIgnoresHolidays() {
        // 21 March 2026 is a Saturday that NSE lists as Id-Ul-Fitr.
        assertThat(NseHolidayCalendar.isHoliday(LocalDate.of(2026, 3, 21))).isTrue();
        assertThat(MarketHoursService.isSaturdayScreeningWindowAt(
                ZonedDateTime.of(2026, 3, 21, 8, 0, 0, 0, IST))).isTrue();
    }

    @Test
    @DisplayName("A year the list does not cover has no holidays - the app never guesses a trading day closed")
    void uncoveredYearIsNotGuessed() {
        assertThat(NseHolidayCalendar.coveredYears()).doesNotContain(2031);
        assertThat(NseHolidayCalendar.isHoliday(LocalDate.of(2031, 12, 25))).isFalse();
        assertThat(MarketHoursService.isMarketOpenAt(ZonedDateTime.of(2031, 12, 25, 11, 0, 0, 0, IST))).isTrue();
    }

    @Test
    @DisplayName("A bad line stops the load with its line number - a skipped line would be a holiday the app runs through")
    void malformedListFailsLoudly() {
        String h = "date,description";
        assertThatThrownBy(() -> NseHolidayCalendar.parse(List.of("# COVERS: 2026", h, "25-12-2026,Christmas"), "t"))
                .hasMessageContaining("line 3");
        assertThatThrownBy(() -> NseHolidayCalendar.parse(List.of("# COVERS: 2026", h, "2027-01-26,Republic Day"), "t"))
                .hasMessageContaining("COVERS");
        assertThatThrownBy(() -> NseHolidayCalendar.parse(List.of("# COVERS: 2026", "2026-12-25,Christmas"), "t"))
                .hasMessageContaining("header");
        var ok = NseHolidayCalendar.parse(List.of("# COVERS: 2026", "# FETCHED: 2026-12-25", h, "2026-12-25,Christmas"), "t");
        assertThat(ok.holidays()).containsKey(LocalDate.of(2026, 12, 25));
        assertThat(ok.fetchedOn()).isEqualTo(LocalDate.of(2026, 12, 25));
    }

    @Test
    @DisplayName("A job skipped on a holiday says which holiday, not 'outside its window'")
    void skipReasonNamesTheHoliday() {
        assertThat(JobOutcome.windowSkipReason(LocalDate.of(2026, 12, 25))).contains("Christmas");
        assertThat(JobOutcome.windowSkipReason(LocalDate.of(2026, 12, 24))).isEqualTo(JobOutcome.WINDOW_SKIP_REASON);
        assertThat(JobOutcome.windowSkipReason(null)).isEqualTo(JobOutcome.WINDOW_SKIP_REASON);
    }
}
