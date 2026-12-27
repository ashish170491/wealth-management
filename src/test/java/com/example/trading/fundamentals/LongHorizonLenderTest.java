package com.example.trading.fundamentals;

import com.example.trading.persistence.MultibaggerScoreEntity;
import com.example.trading.persistence.MultibaggerScoreRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B-179 - the §43 panel must judge a stock a lender on its newest screening row, never on
 * "any row it ever had". CAMS carried the marker until 2026-10-10 (before B-144 taught the
 * screening that an asset manager is not a lender) and has not carried it since; the old read
 * kept treating it, and six other fee financials, as lenders for ever.
 */
class LongHorizonLenderTest {

    private static MultibaggerScoreEntity row(String symbol, LocalDate date, String capex) {
        MultibaggerScoreEntity e = new MultibaggerScoreEntity();
        e.setSymbol(symbol);
        e.setScreeningDate(date);
        e.setCapexVerdict(capex);
        return e;
    }

    private static LongHorizonRecordService service(List<MultibaggerScoreEntity> history,
                                                    List<MultibaggerScoreEntity> latest) {
        AnnualFundamentalsRepository annual = mock(AnnualFundamentalsRepository.class);
        when(annual.findHistory(anyString())).thenReturn(List.of());
        MultibaggerScoreRepository scores = mock(MultibaggerScoreRepository.class);
        when(scores.findHistoryBySymbol(anyString())).thenReturn(history);
        when(scores.findLatestForSymbolsSince(anyCollection(), any())).thenReturn(latest);
        return new LongHorizonRecordService(annual, scores);
    }

    @Test
    @DisplayName("A marker on an old row does not make today's fee financial a lender (CAMS)")
    void oldMarkerDoesNotCount() {
        MultibaggerScoreEntity newest = row("NSE:CAMS", LocalDate.of(2026, 12, 26), "STEADY");
        MultibaggerScoreEntity old = row("NSE:CAMS", LocalDate.of(2026, 10, 10), "NA_FINANCIAL");
        LongHorizonRecordService s = service(List.of(newest, old), List.of(newest));
        assertThat(s.view("NSE:CAMS").isLender()).isFalse();
    }

    @Test
    @DisplayName("A bank whose newest row carries the marker is still a lender")
    void bankStaysALender() {
        MultibaggerScoreEntity newest = row("NSE:HDFCBANK", LocalDate.of(2026, 12, 26), "NA_FINANCIAL");
        LongHorizonRecordService s = service(List.of(newest), List.of(newest));
        assertThat(s.view("NSE:HDFCBANK").isLender()).isTrue();
    }

    @Test
    @DisplayName("Never screened is not a lender")
    void neverScreened() {
        LongHorizonRecordService s = service(List.of(), List.of());
        assertThat(s.view("NSE:NEWCO").isLender()).isFalse();
    }
}
