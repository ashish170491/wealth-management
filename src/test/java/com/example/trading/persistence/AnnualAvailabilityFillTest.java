package com.example.trading.persistence;

import com.example.trading.fundamentals.FundamentalsHistoryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The one-time fill of a missing annual availability date (B-177). */
class AnnualAvailabilityFillTest {

    @Test
    @DisplayName("Only rows with no date are touched, with the writer's own estimate, flagged estimated")
    void fillsOnlyNullRowsWithTheWritersEstimate() {
        String sql = SchemaMigrationRunner.FILL_ANNUAL_AVAILABILITY_SQL;
        assertThat(sql).contains("WHERE available_from IS NULL");
        assertThat(sql).contains("available_from_estimated = true");
        // Only filing rows: the writer applies the estimate to XBRL years only.
        assertThat(sql).contains("source = 'XBRL'");
        assertThat(sql).contains("make_date(fiscal_year, 3, 31)");
        assertThat(sql).contains("interval '" + FundamentalsHistoryService.ESTIMATED_FILING_LAG_MONTHS
                + " months'");
        // The SQL and the writer agree: 31 March + 5 months is 31 August.
        assertThat(LocalDate.of(2026, 3, 31)
                .plusMonths(FundamentalsHistoryService.ESTIMATED_FILING_LAG_MONTHS))
                .isEqualTo(LocalDate.of(2026, 8, 31));
    }

    @Test
    @DisplayName("Nothing pending: no update is issued, so a second boot changes nothing")
    void idempotent() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(0);
        new SchemaMigrationRunner(jdbc).fillEstimatedAnnualAvailability();
        verify(jdbc, never()).update(anyString());
    }

    @Test
    @DisplayName("Rows pending: one update with the fill statement")
    void updatesWhenPending() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(96);
        when(jdbc.update(SchemaMigrationRunner.FILL_ANNUAL_AVAILABILITY_SQL)).thenReturn(96);
        new SchemaMigrationRunner(jdbc).fillEstimatedAnnualAvailability();
        verify(jdbc).update(SchemaMigrationRunner.FILL_ANNUAL_AVAILABILITY_SQL);
    }
}
