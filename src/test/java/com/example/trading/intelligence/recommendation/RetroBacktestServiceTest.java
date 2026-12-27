package com.example.trading.intelligence.recommendation;

import com.example.trading.intelligence.recommendation.RetroBacktestService.DimensionSeparation;
import com.example.trading.intelligence.recommendation.RetroBacktestService.RetroBacktestResult;
import com.example.trading.intelligence.recommendation.RetroBacktestService.RetroCase;
import com.example.trading.intelligence.recommendation.RetroBacktestService.RetroSkip;
import com.example.trading.marketdata.MarketDataService;
import com.example.trading.multibagger.MultibaggerConfig;
import com.example.trading.multibagger.MultibaggerScreenerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B-050: the retro-backtest's output must say which group lost which case and why, how spread
 * out each group is, and how much one case moves the answer - and its fixture must report the
 * cases that can never be scored instead of dropping them at run time.
 */
class RetroBacktestServiceTest {

    private MarketDataService marketData;
    private MultibaggerScreenerService screener;
    private RetroBacktestService service;

    @BeforeEach
    void setUp() {
        marketData = mock(MarketDataService.class);
        screener = mock(MultibaggerScreenerService.class);
        service = new RetroBacktestService(marketData, screener);
    }

    private static List<Map<String, Object>> candles(int n) {
        List<Map<String, Object>> out = new ArrayList<>();
        double p = 100;
        for (int i = 0; i < n; i++) {
            Map<String, Object> c = new HashMap<>();
            c.put("open", p);
            c.put("high", p * 1.01);
            c.put("low", p * 0.99);
            c.put("close", p);
            c.put("volume", 100_000 + (i % 7) * 10_000);
            out.add(c);
            p *= 1.002;
        }
        return out;
    }

    @Test
    @DisplayName("A case with 170 candles is skipped, attributed to its group, with its candle count")
    void shortHistoryIsAttributedToItsGroup() {
        when(marketData.getRecentCandles(eq("NSE:SHORT"), anyString(), anyString(), anyString()))
                .thenReturn(candles(170));
        when(marketData.getRecentCandles(eq("NSE:LONG"), anyString(), anyString(), anyString()))
                .thenReturn(candles(700));
        when(marketData.getRecentCandles(eq("NSE:NIFTY 50"), anyString(), anyString(), anyString()))
                .thenReturn(candles(700));
        when(screener.scoreTechnicalDimensions(any(), any(), org.mockito.ArgumentMatchers.anyDouble()))
                .thenReturn(Map.of("Technical Momentum", 60));

        RetroBacktestResult r = service.run(List.of(
                new RetroCase("NSE:SHORT", 2020, false, "IT"),
                new RetroCase("NSE:LONG", 2020, true, "IT")));

        assertThat(r.getSkipDetails()).hasSize(1);
        RetroSkip skip = r.getSkipDetails().get(0);
        assertThat(skip.symbol()).isEqualTo("NSE:SHORT");
        assertThat(skip.baseYear()).isEqualTo(2020);
        assertThat(skip.group()).isEqualTo("CONTROL");
        assertThat(skip.reason()).isEqualTo("INSUFFICIENT_HISTORY");
        assertThat(skip.candles()).isEqualTo(170);
        assertThat(r.getControlsRequested()).isEqualTo(1);
        assertThat(r.getControlsScored()).isZero();
        assertThat(r.getWinnersRequested()).isEqualTo(1);
        assertThat(r.getWinnersScored()).isEqualTo(1);
        assertThat(r.getMinHistoryCandles()).isEqualTo(RetroBacktestService.MIN_HISTORY_CANDLES);
    }

    @Test
    @DisplayName("A listing too recent for its base year is reported up front and costs no broker call")
    void tooRecentListingIsReportedWithoutFetching() {
        RetroBacktestResult r = service.run(List.of(
                new RetroCase("NSE:NEWLIST", 2020, true, "IT", YearMonth.of(2019, 4))));

        assertThat(r.getSkipDetails()).singleElement().satisfies(s -> {
            assertThat(s.group()).isEqualTo("WINNER");
            assertThat(s.reason()).isEqualTo("LISTED_TOO_RECENTLY");
            assertThat(s.candles()).isNull();
        });
        verify(marketData, never()).getRecentCandles(eq("NSE:NEWLIST"), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Separation reports n, standard deviation, median and the leave-one-out shift")
    void separationCarriesSpreadAndFragility() {
        // Winners 10, 20, 90: one outlier carries the mean. Controls 20, 20, 30, 30.
        DimensionSeparation d = DimensionSeparation.of("Relative Strength",
                List.of(10, 20, 90), List.of(20, 20, 30, 30));

        assertThat(d.getWinnerCount()).isEqualTo(3);
        assertThat(d.getControlCount()).isEqualTo(4);
        assertThat(d.getWinnerMean()).isCloseTo(40.0, within(1e-9));
        assertThat(d.getWinnerMedian()).isCloseTo(20.0, within(1e-9));
        assertThat(d.getControlMedian()).isCloseTo(25.0, within(1e-9));
        assertThat(d.getWinnerSd()).isCloseTo(43.5890, within(1e-3));          // sample sd
        assertThat(d.getControlSd()).isCloseTo(5.7735, within(1e-3));
        assertThat(d.getGap()).isCloseTo(15.0, within(1e-9));
        // Dropping the 90 takes the winner mean to 15, the gap from +15 to -10: a shift of 25.
        assertThat(d.getLeaveOneOutMaxShift()).isCloseTo(25.0, within(1e-9));
    }

    @Test
    @DisplayName("Spread is not measured from one value, and is never reported as zero")
    void spreadOfOneIsNull() {
        DimensionSeparation d = DimensionSeparation.of("Price Structure", List.of(50), List.of(40));
        assertThat(d.getWinnerSd()).isNull();
        assertThat(d.getControlSd()).isNull();
        assertThat(d.getLeaveOneOutMaxShift()).isNull();
        assertThat(d.getWinnerMedian()).isEqualTo(50.0);
    }

    @Test
    @DisplayName("Fixture validation names every default case that can never be scored")
    void fixtureValidationReportsUnscorableCases() {
        List<RetroBacktestService.FixtureProblem> problems =
                RetroBacktestService.validateFixture(RetroBacktestService.DEFAULT_CASES);

        // Reported, not fixed: which stocks belong in the fixture is a SPEC §33 judgement.
        assertThat(problems).extracting(RetroBacktestService.FixtureProblem::symbol)
                .containsExactlyInAnyOrder("NSE:KPITTECH", "NSE:POLYCAB", "NSE:SONACOMS");
        assertThat(problems).allSatisfy(p -> assertThat(p.reason()).isNotBlank());
    }

    @Test
    @DisplayName("The listing-age rule is derived from the longest scorer lookback, not a free constant")
    void listingRuleComesFromTheLongestLookback() {
        int months = RetroBacktestService.minMonthsListedBeforeWindowEnd();
        // 252 bars on NSE's ~248 trading days a year is a little over a calendar year.
        assertThat(months).isEqualTo((int) Math.ceil(
                RetroBacktestService.LONGEST_SCORER_LOOKBACK_BARS
                        / RetroBacktestService.NSE_TRADING_DAYS_PER_YEAR * 12));
        assertThat(months).isGreaterThanOrEqualTo(12);
    }

    @Test
    @DisplayName("The 200-candle gate is never below a scorer's own minimum")
    void gateIsAtLeastEveryScorersMinimum() {
        // Each scorer returns a fixed neutral default when its history is too short. At the
        // gate, every one must be computing instead: on a trending series the score at the gate
        // differs from the score on a 20-bar history, where all four fall back.
        MultibaggerScreenerService real = new MultibaggerScreenerService(
                null, null, null, null, null, null, null, null, null, null, new MultibaggerConfig(),
                null, null, null, null, null, null, null, null, null, null, null, null, null);
        List<Map<String, Object>> atGate = candles(RetroBacktestService.MIN_HISTORY_CANDLES);
        List<Map<String, Object>> tooShort = candles(20);
        double price = (double) atGate.get(atGate.size() - 1).get("close");
        List<Map<String, Object>> flatNifty = new ArrayList<>();
        for (int i = 0; i < RetroBacktestService.MIN_HISTORY_CANDLES; i++) {
            Map<String, Object> c = new HashMap<>();
            c.put("close", 100.0);
            flatNifty.add(c);
        }

        Map<String, Integer> gate = real.scoreTechnicalDimensions(atGate, flatNifty, price);
        Map<String, Integer> fallback = real.scoreTechnicalDimensions(tooShort, flatNifty.subList(0, 20),
                (double) tooShort.get(19).get("close"));

        for (String dim : RetroBacktestService.TESTED_DIMENSIONS) {
            assertThat(gate.get(dim)).as(dim).isNotEqualTo(fallback.get(dim));
        }
    }
}
