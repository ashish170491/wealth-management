package com.example.trading.multibagger;

import com.example.trading.persistence.MultibaggerScoreRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B-180: "the latest screening run" is the latest COMPLETE run - a date carrying at least 90% of
 * the rows of the largest run in the fortnight ending at the newest screening date - never the
 * newest date with any rows. Dates from the live table: 2026-04-19 (1 row), 2026-05-24 (2) and
 * 2026-08-22 (86) were single-stock screens and a partial run.
 */
class ScreeningRunsTest {

    private static ScreeningRuns.DateCount dc(String date, long rows) {
        return new ScreeningRuns.DateCount(LocalDate.parse(date), rows);
    }

    @Test
    @DisplayName("A 305-row run followed by a newer 1-row date returns the 305-row run")
    void oneRowDateIsNotTheRun() {
        // "First date with rows" would answer 2026-12-27 here - the rule and its alternative disagree.
        assertThat(ScreeningRuns.latestComplete(List.of(
                dc("2026-12-27", 1), dc("2026-12-26", 305), dc("2026-12-24", 304))))
                .contains(LocalDate.parse("2026-12-26"));
    }

    @Test
    @DisplayName("An 86-of-305 partial date is skipped; 290 of 305 is accepted")
    void thresholdIsNinetyPercent() {
        assertThat(ScreeningRuns.latestComplete(List.of(
                dc("2026-08-22", 86), dc("2026-08-21", 305))))
                .contains(LocalDate.parse("2026-08-21"));
        assertThat(ScreeningRuns.latestComplete(List.of(
                dc("2026-08-22", 290), dc("2026-08-21", 305))))
                .contains(LocalDate.parse("2026-08-22"));
    }

    @Test
    @DisplayName("No dates, or only empty ones, gives no run")
    void nothingScreened() {
        assertThat(ScreeningRuns.latestComplete(List.of())).isEmpty();
        assertThat(ScreeningRuns.latestComplete(null)).isEmpty();
        assertThat(ScreeningRuns.latestComplete(List.of(dc("2026-12-26", 0)))).isEmpty();
    }

    @Test
    @DisplayName("The fortnight is measured from the newest screening date, so a smaller universe is not hidden")
    void universeThatShrankIsStillARun() {
        // March-April 2026 runs held 82 rows because the universe was 82 stocks then. A larger run
        // more than a fortnight older must not make every later run look partial.
        assertThat(ScreeningRuns.latestComplete(List.of(
                dc("2026-04-17", 82), dc("2026-04-16", 82), dc("2026-03-20", 305))))
                .contains(LocalDate.parse("2026-04-17"));
    }

    @Test
    @DisplayName("After a long gap the last run is still found, never 'nothing'")
    void longGapStillAnswers() {
        assertThat(ScreeningRuns.latestComplete(List.of(dc("2026-10-01", 300))))
                .contains(LocalDate.parse("2026-10-01"));
    }

    @Test
    @DisplayName("A lone single-stock date after a gap longer than the fortnight is still not the run")
    void lonePartialDateAfterLongGapIsNotTheRun() {
        // The live table has a 33-day gap (2026-11-12 -> 2026-12-15). A single-stock screen landing
        // first after such a gap is alone in its own fortnight, so measured against that window
        // alone it would be "100% of the largest run" - the rule must still compare it with the
        // run before it.
        assertThat(ScreeningRuns.latestComplete(List.of(
                dc("2026-12-14", 1), dc("2026-11-12", 304), dc("2026-11-11", 303))))
                .contains(LocalDate.parse("2026-11-12"));
    }

    @Test
    @DisplayName("Readers that walk back start at the complete run and never at a newer partial date")
    void walkBackStartsAtTheCompleteRun() {
        MultibaggerScoreRepository repo = mock(MultibaggerScoreRepository.class);
        when(repo.findScreeningDateRowCounts()).thenReturn(List.of(
                new Object[]{LocalDate.parse("2026-12-27"), 1L},
                new Object[]{LocalDate.parse("2026-12-26"), 305L},
                new Object[]{LocalDate.parse("2026-12-24"), 304L}));

        assertThat(ScreeningRuns.latestCompleteDate(repo)).contains(LocalDate.parse("2026-12-26"));
        assertThat(ScreeningRuns.datesFromLatestComplete(repo))
                .containsExactly(LocalDate.parse("2026-12-26"), LocalDate.parse("2026-12-24"));
    }

    @Test
    @DisplayName("A failing count query reads as 'no run', never as an exception into a page load")
    void queryFailureIsEmpty() {
        MultibaggerScoreRepository repo = mock(MultibaggerScoreRepository.class);
        when(repo.findScreeningDateRowCounts()).thenThrow(new RuntimeException("db down"));
        assertThat(ScreeningRuns.latestCompleteDate(repo)).isEmpty();
        assertThat(ScreeningRuns.datesFromLatestComplete(repo)).isEmpty();
    }
}
