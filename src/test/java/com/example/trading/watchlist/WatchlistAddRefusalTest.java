package com.example.trading.watchlist;

import com.example.trading.analyst.AnalystTargetViewService;
import com.example.trading.broker.BrokerClient;
import com.example.trading.holdings.HoldingsDecayService;
import com.example.trading.macro.MacroExposureService;
import com.example.trading.marketdata.MarketDataService;
import com.example.trading.multibagger.CompoundingLensService;
import com.example.trading.multibagger.MultibaggerScreenerService;
import com.example.trading.multibagger.SectorStandingService;
import com.example.trading.persistence.HoldingsRepository;
import com.example.trading.persistence.MultibaggerScoreRepository;
import com.example.trading.watchlist.WatchlistTrackingService.WatchlistException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B-095. A watchlist add that cannot be priced used to say "check the symbol" whatever the cause,
 * so a broker outage, a DNS failure or a dead session told the investor their ticker was wrong.
 * Only Kite's genuine empty answer ({status=success, data={}}) is evidence about the symbol.
 */
class WatchlistAddRefusalTest {

    private BrokerClient broker;
    private WatchlistTrackingService service;

    @BeforeEach
    void setUp() {
        broker = mock(BrokerClient.class);
        MarketDataService marketData = new MarketDataService(broker);
        service = new WatchlistTrackingService(
                mock(WatchlistRepository.class),
                mock(WatchlistSnapshotRepository.class),
                mock(MultibaggerScoreRepository.class),
                mock(HoldingsRepository.class),
                mock(HoldingsDecayService.class),
                mock(WatchlistAnalysisService.class),
                marketData,
                mock(MultibaggerScreenerService.class),
                mock(AnalystTargetViewService.class),
                mock(CompoundingLensService.class),
                mock(MacroExposureService.class),
                mock(SectorStandingService.class),
                mock(WatchlistConfig.class));
    }

    private WatchlistException addRefusal() {
        return catchThrowableOfType(() -> service.add("NSE:TCS", null), WatchlistException.class);
    }

    @Test @DisplayName("broker unreachable (DNS / gateway) -> 503, and the symbol is not blamed")
    void unreachableIs503() {
        when(broker.getQuote(anyString())).thenThrow(new RuntimeException("Failed to resolve 'api.kite.trade'"));
        WatchlistException e = addRefusal();
        assertThat(e).isNotNull();
        assertThat(e.status()).isEqualTo(503);
        assertThat(e.getMessage()).contains("Could not reach the broker")
                .contains("Failed to resolve")
                .contains("the symbol was not checked")
                .doesNotContain("check the symbol");
    }

    @Test @DisplayName("a dead session arrives as an exception and is named in the 503 text")
    void deadSessionIs503NamingTheSession() {
        when(broker.getQuote(anyString())).thenThrow(
                new RuntimeException("TokenException: Incorrect `api_key` or `access_token`."));
        WatchlistException e = addRefusal();
        assertThat(e.status()).isEqualTo(503);
        assertThat(e.getMessage()).contains("access_token").doesNotContain("check the symbol");
    }

    @Test @DisplayName("Kite's genuine empty answer -> 422 with the symbol advice")
    void emptyAnswerIs422() {
        when(broker.getQuote(anyString())).thenReturn(Map.of("status", "success", "data", Map.of()));
        WatchlistException e = addRefusal();
        assertThat(e.status()).isEqualTo(422);
        assertThat(e.getMessage()).contains("check the symbol");
    }

    @Test @DisplayName("a payload with no last_price -> 502 naming what was missing")
    void malformedIs502() {
        when(broker.getQuote(anyString())).thenReturn(
                Map.of("status", "success", "data", Map.of("NSE:TCS", Map.of("volume", 10))));
        WatchlistException e = addRefusal();
        assertThat(e.status()).isEqualTo(502);
        assertThat(e.getMessage()).contains("last_price").doesNotContain("check the symbol");
    }
}
