package com.example.trading.ai;

import com.example.trading.persistence.MultibaggerScoreEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-179 - one answer to "is this stock a lender?" for every reader holding a screening row.
 *
 * <p>The rule is the marker on the <b>newest</b> row: {@code capexVerdict = NA_FINANCIAL}. Since
 * B-144 the screening writes that marker from {@link NseDataService#isLender}, which already folds
 * in the industry test and the fee-business exception (B-136), so a reader that re-applies either
 * one is a second copy that can disagree with the first. Figures below are the live rows of
 * 2026-12-26.
 */
class LenderRowTest {

    private static MultibaggerScoreEntity row(String symbol, LocalDate date, String capex,
                                              String industry, Double roa, Double roe) {
        MultibaggerScoreEntity e = new MultibaggerScoreEntity();
        e.setSymbol(symbol);
        e.setScreeningDate(date);
        e.setCapexVerdict(capex);
        e.setIndustry(industry);
        e.setRoaPercent(roa);
        e.setRoePercent(roe);
        return e;
    }

    @Test
    @DisplayName("CAMS: older rows carry the marker, the newest does not - not a lender today")
    void feeFinancialWithStaleMarkerIsNotALender() {
        List<MultibaggerScoreEntity> rows = List.of(
                row("NSE:CAMS", LocalDate.of(2026, 10, 10), "NA_FINANCIAL", "Financial Services", 26.0, 35.0),
                row("NSE:CAMS", LocalDate.of(2026, 12, 26), "STEADY", "Financial Services", 26.07, 35.74));
        assertThat(NseDataService.isLenderNewest(rows)).isFalse();
    }

    @Test
    @DisplayName("A bank whose newest row carries the marker is a lender")
    void bankIsALender() {
        MultibaggerScoreEntity bank = row("NSE:HDFCBANK", LocalDate.of(2026, 12, 26),
                "NA_FINANCIAL", "Banks", 1.5, 14.0);
        assertThat(NseDataService.isLenderRow(bank)).isTrue();
        assertThat(NseDataService.isLenderNewest(List.of(bank))).isTrue();
    }

    /**
     * MCX: industry "Finance", no figures, capex NO_DATA. Adding an industry clause to the row
     * test would turn it into a lender with nothing behind the call.
     */
    @Test
    @DisplayName("An industry name without the marker is not a lender (MCX)")
    void industryAloneIsNotALender() {
        MultibaggerScoreEntity mcx = row("NSE:MCX", LocalDate.of(2026, 12, 26),
                "NO_DATA", "Finance", null, null);
        assertThat(NseDataService.isLenderRow(mcx)).isFalse();
    }

    @Test
    @DisplayName("No row, or a null row, is not known to be a lender")
    void noRowIsNotALender() {
        assertThat(NseDataService.isLenderNewest(List.of())).isFalse();
        assertThat(NseDataService.isLenderNewest(null)).isFalse();
        assertThat(NseDataService.isLenderRow((MultibaggerScoreEntity) null)).isFalse();
        assertThat(NseDataService.isLenderRow((String) null)).isFalse();
    }

    @Test
    @DisplayName("The newest row decides across spellings: an old BSE marker loses to a newer NSE row")
    void newestAcrossSpellingsWins() {
        List<MultibaggerScoreEntity> rows = List.of(
                row("BSE:CAMS", LocalDate.of(2026, 6, 1), "NA_FINANCIAL", "Financial Services", null, null),
                row("NSE:CAMS", LocalDate.of(2026, 12, 26), "STEADY", "Financial Services", 26.07, 35.74));
        assertThat(NseDataService.isLenderNewest(rows)).isFalse();
    }

    @Test
    @DisplayName("A row with no screening date never outranks a dated one")
    void undatedRowNeverWins() {
        List<MultibaggerScoreEntity> rows = List.of(
                row("NSE:X", null, "NA_FINANCIAL", "Banks", null, null),
                row("NSE:X", LocalDate.of(2026, 12, 26), "STEADY", "Banks", null, null));
        assertThat(NseDataService.isLenderNewest(rows)).isFalse();
    }
}
