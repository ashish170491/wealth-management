package com.example.trading.analyst;

import com.example.trading.analyst.AnalystTargetRetirementService.Outcome;
import com.example.trading.analyst.AnalystTargetRetirementService.Result;
import com.example.trading.marketdata.MarketDataService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins how a target on a ticker that no longer trades is closed (B-199): only after the broker has
 * been asked, only open rows, and row by row.
 */
class AnalystTargetRetirementTest {

    private AnalystTargetRepository repository;
    private MarketDataService marketData;
    private AnalystTargetRetirementService service;

    @BeforeEach
    void setUp() {
        repository = mock(AnalystTargetRepository.class);
        marketData = mock(MarketDataService.class);
        service = new AnalystTargetRetirementService(repository, marketData);
    }

    private static AnalystTargetEntity row(long id, String symbol, String status) {
        AnalystTargetEntity t = AnalystTargetEntity.builder()
                .symbol(symbol).brokerage("Emkay").status(status)
                .targetPrice(100.0).issuedOn(LocalDate.of(2026, 1, 22)).horizonDays(365)
                .dedupKey("k" + id).build();
        t.setId(id);
        return t;
    }

    @Test
    @DisplayName("A dead ticker's open targets are closed; resolved and revised ones are left alone")
    void closesOnlyOpenRows() {
        AnalystTargetEntity pending = row(1, "NSE:GSPL", "PENDING");
        AnalystTargetEntity unpriced = row(2, "NSE:GSPL", "UNPRICED");
        AnalystTargetEntity revised = row(3, "NSE:GSPL", "SUPERSEDED");
        AnalystTargetEntity reached = row(4, "NSE:GSPL", "REACHED");
        when(repository.findBySymbolOrderByIssuedOnDesc("NSE:GSPL"))
                .thenReturn(List.of(pending, unpriced, revised, reached));
        when(marketData.getCurrentPrice("NSE:GSPL")).thenReturn(0.0);   // Gotcha 22: 0.0 is "no price"

        Result r = service.markUnpriceable(" nse:gspl ");

        assertThat(r.outcome()).isEqualTo(Outcome.CLOSED);
        assertThat(r.closed()).isEqualTo(2);
        assertThat(pending.getStatus()).isEqualTo("UNPRICEABLE");
        assertThat(unpriced.getStatus()).isEqualTo("UNPRICEABLE");
        assertThat(revised.getStatus()).isEqualTo("SUPERSEDED");
        assertThat(reached.getStatus()).isEqualTo("REACHED");
    }

    @Test
    @DisplayName("A ticker the broker still prices is never closed - a lookup gap is not a dead ticker")
    void refusesWhenTheBrokerPricesIt() {
        // The B-199 trusts: EMBASSY looked dead until the lookup learned the -RR series.
        AnalystTargetEntity t = row(1, "NSE:EMBASSY", "UNPRICED");
        when(repository.findBySymbolOrderByIssuedOnDesc("NSE:EMBASSY")).thenReturn(List.of(t));
        when(marketData.getCurrentPrice("NSE:EMBASSY")).thenReturn(423.89);

        Result r = service.markUnpriceable("NSE:EMBASSY");

        assertThat(r.outcome()).isEqualTo(Outcome.STILL_TRADES);
        assertThat(t.getStatus()).isEqualTo("UNPRICED");
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("No open target means nothing is closed and the broker is not asked")
    void nothingOpen() {
        when(repository.findBySymbolOrderByIssuedOnDesc("NSE:PEL"))
                .thenReturn(List.of(row(1, "NSE:PEL", "SUPERSEDED")));

        Result r = service.markUnpriceable("NSE:PEL");

        assertThat(r.outcome()).isEqualTo(Outcome.NO_OPEN_TARGETS);
        verify(marketData, never()).getCurrentPrice(any());
    }

    @Test
    @DisplayName("One row that fails to save does not lose the others (B-128)")
    void savesRowByRow() {
        AnalystTargetEntity a = row(1, "NSE:PEL", "UNPRICED");
        AnalystTargetEntity b = row(2, "NSE:PEL", "UNPRICED");
        when(repository.findBySymbolOrderByIssuedOnDesc("NSE:PEL")).thenReturn(List.of(a, b));
        when(marketData.getCurrentPrice("NSE:PEL")).thenReturn(0.0);
        when(repository.save(argThat(t -> t != null && Long.valueOf(1L).equals(t.getId()))))
                .thenThrow(new RuntimeException("boom"));

        Result r = service.markUnpriceable("NSE:PEL");

        assertThat(r.closed()).isEqualTo(1);
        assertThat(r.failed()).isEqualTo(1);
        assertThat(r.message()).contains("run it again");
    }
}
