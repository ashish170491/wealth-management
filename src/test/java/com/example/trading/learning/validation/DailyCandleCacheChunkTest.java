package com.example.trading.learning.validation;

import com.example.trading.marketdata.MarketDataService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kite serves at most 2,000 days of daily candles per request. Before SPEC §58 every caller
 * asked for under two years, so a long window had never been requested; asked for in one piece
 * it fails, and the cache counted that the same way as a stock with no history at all.
 */
class DailyCandleCacheChunkTest {

    private static Map<String, Object> candle(LocalDate d, double close) {
        return Map.of("timestamp", d.toString() + "T00:00+05:30", "close", close);
    }

    @Test
    void aLongWindowIsFetchedInPiecesUnderTheBrokerLimitWithNoGapAndNoOverlap() throws Exception {
        MarketDataService md = mock(MarketDataService.class);
        // The broker includes both end days of each request, so boundaries can repeat.
        when(md.getRecentCandles(anyString(), eq("day"), anyString(), anyString())).thenAnswer(inv -> {
            LocalDate a = LocalDate.parse(inv.getArgument(2));
            LocalDate b = LocalDate.parse(inv.getArgument(3));
            return List.of(candle(a.minusDays(1), 1.0), candle(a, 1.0), candle(b, 1.0));
        });
        DailyCandleCache cache = new DailyCandleCache(md);
        LocalDate from = LocalDate.of(2016, 8, 22);
        LocalDate to = LocalDate.of(2026, 12, 23);

        List<Map<String, Object>> all = cache.fetchChunked("NSE:X", from, to);

        ArgumentCaptor<String> starts = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> ends = ArgumentCaptor.forClass(String.class);
        verify(md, atLeastOnce()).getRecentCandles(eq("NSE:X"), eq("day"), starts.capture(), ends.capture());
        List<LocalDate> s = starts.getAllValues().stream().map(LocalDate::parse).toList();
        List<LocalDate> e = ends.getAllValues().stream().map(LocalDate::parse).toList();
        assertThat(s.get(0)).isEqualTo(from);
        assertThat(e.get(e.size() - 1)).isEqualTo(to);
        for (int i = 0; i < s.size(); i++) {
            assertThat(ChronoUnit.DAYS.between(s.get(i), e.get(i)) + 1)
                    .isLessThanOrEqualTo(DailyCandleCache.MAX_DAYS_PER_REQUEST);
            if (i > 0) assertThat(s.get(i)).isEqualTo(e.get(i - 1).plusDays(1));
        }

        List<LocalDate> dates = new ArrayList<>();
        for (Map<String, Object> c : all) dates.add(DailyCandleCache.parseCandleDate(c.get("timestamp")));
        assertThat(dates).isSorted().doesNotHaveDuplicates();
    }

    @Test
    void aPieceThatFailsFailsTheWholeSymbolRatherThanLeavingAHoleInTheMiddle() {
        MarketDataService md = mock(MarketDataService.class);
        when(md.getRecentCandles(anyString(), eq("day"), anyString(), anyString())).thenAnswer(inv -> {
            LocalDate a = LocalDate.parse(inv.getArgument(2));
            if (a.getYear() > 2016) throw new RuntimeException("Request failed");
            return List.of(candle(a, 10.0));
        });
        DailyCandleCache cache = new DailyCandleCache(md);
        LocalDate from = LocalDate.of(2016, 8, 22);

        DailyCandleCache.WarmResult r = cache.warm(List.of("NSE:X"), from);

        assertThat(r.failed()).isEqualTo(1);
        assertThat(cache.covers("NSE:X", from)).isFalse();
        assertThat(cache.dailyCloses("NSE:X")).isEmpty();
    }

    @Test
    void anEmptyEarlyPieceIsAStockNotYetListedNotAFailure() {
        MarketDataService md = mock(MarketDataService.class);
        when(md.getRecentCandles(anyString(), eq("day"), anyString(), anyString())).thenAnswer(inv -> {
            LocalDate a = LocalDate.parse(inv.getArgument(2));
            return a.getYear() < 2021 ? List.of() : List.of(candle(a, 50.0));
        });
        DailyCandleCache cache = new DailyCandleCache(md);
        LocalDate from = LocalDate.of(2016, 8, 22);

        DailyCandleCache.WarmResult r = cache.warm(List.of("NSE:NEW"), from);

        assertThat(r.failed()).isZero();
        assertThat(cache.dailyCloses("NSE:NEW")).isNotEmpty();
        assertThat(cache.closeOnOrBefore("NSE:NEW", LocalDate.of(2018, 9, 3)))
                .as("no price before listing, never the first price it ever had").isNull();
    }
}
