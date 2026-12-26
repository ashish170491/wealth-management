package com.example.trading.broker.kite;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pins the checked ticker-change list (B-206).
 *
 * <p>Old rows keep the ticker they had. When NSE renames or retires one, Kite stops knowing it,
 * and every job that still prices an old row logged an ERROR for it on every run: ICICIPRULI in
 * the 13:20 analyst pass daily from October, while the company traded on as ICICILIFE.
 */
class KiteSymbolChangesTest {

    private static KiteBrokerClient kiteKnowing(Set<String> known, List<String> asked) {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request -> {
            String i = request.url().getQuery() == null ? "" :
                    java.net.URLDecoder.decode(request.url().getQuery().replaceFirst("^i=", ""),
                            java.nio.charset.StandardCharsets.UTF_8);
            asked.add(i);
            String body = known.contains(i)
                    ? "{\"status\":\"success\",\"data\":{\"" + i + "\":{\"instrument_token\":777,\"last_price\":428.0}}}"
                    : "{\"status\":\"success\",\"data\":{}}";
            return Mono.just(ClientResponse.create(HttpStatus.OK)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .body(body).build());
        });
        return new KiteBrokerClient(new KiteConfig(), builder);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> dataOf(Map<String, Object> quote) {
        return (Map<String, Object>) quote.get("data");
    }

    @Test
    @DisplayName("A checked rename is priced under its new ticker and answered under the old one")
    void renameIsAnsweredUnderTheOldTicker() {
        List<String> asked = Collections.synchronizedList(new ArrayList<>());
        KiteBrokerClient kite = kiteKnowing(Set.of("NSE:ICICILIFE"), asked);
        assertThat(dataOf(kite.getQuote("NSE:ICICIPRULI"))).containsKey("NSE:ICICIPRULI");
        assertThat(asked).containsExactly("NSE:ICICILIFE");   // never asks for the dead name
    }

    @Test
    @DisplayName("A retired ticker costs no Kite call and returns no price - it is never mapped to a successor")
    void retiredTickerAsksNothing() {
        List<String> asked = Collections.synchronizedList(new ArrayList<>());
        // HEGAM and HEGRAPHITE both trade, and neither carries the whole old HEG share.
        KiteBrokerClient kite = kiteKnowing(Set.of("NSE:HEGAM", "NSE:HEGRAPHITE"), asked);
        assertThat(dataOf(kite.getQuote("NSE:HEG"))).isEmpty();
        assertThat(dataOf(kite.getQuote("NSE:GUJGASLTD"))).isEmpty();
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("Asking a retired ticker for candles fails as 'no price', without calling Kite")
    void retiredTickerHasNoCandles() {
        List<String> asked = Collections.synchronizedList(new ArrayList<>());
        KiteBrokerClient kite = kiteKnowing(Set.of(), asked);
        assertThatThrownBy(() -> kite.getHistoricalData("NSE:JBCHEPHARM", "day", "2026-01-01", "2026-12-01"))
                .hasMessageContaining("JBCHEPHARM");
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("The shipped list loads, and every rename carries its ISIN and every row its evidence")
    void shippedListIsWellFormed() {
        Map<String, SymbolChanges.Change> all = SymbolChanges.all();
        assertThat(all).containsKeys("NSE:ICICIPRULI", "NSE:HEG", "NSE:GUJGASLTD", "NSE:GSPL", "NSE:JBCHEPHARM");
        assertThat(all.values()).allSatisfy(c -> assertThat(c.evidence()).isNotBlank());
        assertThat(all.values()).filteredOn(c -> !c.retired())
                .allSatisfy(c -> assertThat(c.isin()).isNotBlank());
        assertThat(SymbolChanges.lookup("NSE:ICICIPRULI").newSymbol()).isEqualTo("NSE:ICICILIFE");
        // A ticker changed together with a demerger is not a rename: its new ticker carries only part of the share.
        assertThat(SymbolChanges.lookup("NSE:HEG").retired()).isTrue();
        assertThat(SymbolChanges.lookup("NSE:GUJGASLTD").retired()).isTrue();
        assertThat(SymbolChanges.lookup("NSE:TCS")).isNull();
    }

    @Test
    @DisplayName("A row that could be a guess is refused at load")
    void guessesAreRefused() {
        String h = "old,new,kind,isin,evidence";
        assertThatThrownBy(() -> SymbolChanges.parse(List.of(h, "NSE:A,NSE:B,RENAMED,,seen on NSE"), "t"))
                .hasMessageContaining("ISIN");
        assertThatThrownBy(() -> SymbolChanges.parse(List.of(h, "NSE:A,NSE:B,RETIRED,X,seen"), "t"))
                .hasMessageContaining("RENAMED");
        assertThatThrownBy(() -> SymbolChanges.parse(List.of(h, "NSE:A,,RETIRED,,"), "t"))
                .hasMessageContaining("evidence");
        assertThatThrownBy(() -> SymbolChanges.parse(List.of(h, "A,,RETIRED,,gone"), "t"))
                .hasMessageContaining("exchange prefix");
        assertThatThrownBy(() -> SymbolChanges.parse(List.of(h, "NSE:A,,RETIRED,,gone", "NSE:A,,RETIRED,,gone"), "t"))
                .hasMessageContaining("twice");
    }
}
