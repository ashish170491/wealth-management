package com.example.trading.marketdata;

import com.example.trading.broker.BrokerClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B-095 / Gotcha 22 / B-022. {@code priceLookup} names why there is no price; {@code getCurrentPrice}
 * keeps its 0.0-never-null contract and its cache rules (a real price is cached, a failure never is).
 */
class MarketDataPriceLookupTest {

    private static final String SYM = "NSE:TCS";
    private BrokerClient broker;
    private MarketDataService service;

    @BeforeEach
    void setUp() {
        broker = mock(BrokerClient.class);
        service = new MarketDataService(broker);
    }

    private static Map<String, Object> quote(Map<String, Object> data) {
        return Map.of("status", "success", "data", data);
    }

    @Test @DisplayName("a real price is found and carries no failure")
    void found() {
        when(broker.getQuote(anyString())).thenReturn(quote(Map.of(SYM, Map.of("last_price", 3500.5))));
        MarketDataService.PriceLookup r = service.priceLookup(SYM);
        assertThat(r.price()).isEqualTo(3500.5);
        assertThat(r.failure()).isNull();
        assertThat(r.found()).isTrue();
    }

    @Test @DisplayName("each failure kind is told apart, and its price is null rather than 0")
    void failureKinds() {
        when(broker.getQuote(anyString())).thenReturn(quote(Map.of()));
        assertThat(service.priceLookup(SYM).failure()).isEqualTo(MarketDataService.PriceFailure.EMPTY_ANSWER);
        assertThat(service.priceLookup(SYM).price()).isNull();

        when(broker.getQuote(anyString())).thenReturn(quote(Map.of("NSE:INFY", Map.of("last_price", 1.0))));
        assertThat(service.priceLookup(SYM).failure()).isEqualTo(MarketDataService.PriceFailure.MALFORMED);

        when(broker.getQuote(anyString())).thenReturn(quote(Map.of(SYM, Map.of("volume", 1))));
        assertThat(service.priceLookup(SYM).failure()).isEqualTo(MarketDataService.PriceFailure.MALFORMED);
        assertThat(service.priceLookup(SYM).detail()).contains("last_price");

        when(broker.getQuote(anyString())).thenReturn(quote(Map.of(SYM, Map.of("last_price", "n/a"))));
        assertThat(service.priceLookup(SYM).failure()).isEqualTo(MarketDataService.PriceFailure.MALFORMED);

        when(broker.getQuote(anyString())).thenThrow(new RuntimeException("504 Gateway Timeout"));
        MarketDataService.PriceLookup down = service.priceLookup(SYM);
        assertThat(down.failure()).isEqualTo(MarketDataService.PriceFailure.UNREACHABLE);
        assertThat(down.detail()).contains("504");
    }

    @Test @DisplayName("getCurrentPrice returns 0.0, never null, on every failure kind (Gotcha 22)")
    void zeroContract() {
        when(broker.getQuote(anyString())).thenReturn(quote(Map.of()));
        assertThat(service.getCurrentPrice(SYM)).isEqualTo(0.0);
        when(broker.getQuote(anyString())).thenReturn(quote(Map.of(SYM, Map.of())));
        assertThat(service.getCurrentPrice(SYM)).isEqualTo(0.0);
        when(broker.getQuote(anyString())).thenThrow(new RuntimeException("down"));
        assertThat(service.getCurrentPrice(SYM)).isEqualTo(0.0);
    }

    @Test @DisplayName("a failure is never cached; a real price is, and is served without a broker call (B-022)")
    void cacheRules() {
        when(broker.getQuote(anyString()))
                .thenReturn(quote(Map.of()))
                .thenReturn(quote(Map.of(SYM, Map.of("last_price", 100.0))));
        assertThat(service.getCurrentPrice(SYM)).isEqualTo(0.0);
        assertThat(service.getCurrentPrice(SYM)).isEqualTo(100.0);   // the failure did not stick
        assertThat(service.getCurrentPrice(SYM)).isEqualTo(100.0);   // served from cache
        assertThat(service.priceLookup(SYM).price()).isEqualTo(100.0);
        verify(broker, times(2)).getQuote(SYM);
    }
}
