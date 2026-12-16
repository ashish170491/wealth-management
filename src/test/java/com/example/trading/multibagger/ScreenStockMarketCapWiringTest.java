package com.example.trading.multibagger;

import com.example.trading.ai.AnalystSignalService;
import com.example.trading.ai.IntrinsicValuationService;
import com.example.trading.ai.NseDataService;
import com.example.trading.broker.BrokerClient;
import com.example.trading.fiidii.FiiDiiSectorAnalysisService;
import com.example.trading.holdings.StockValuationService;
import com.example.trading.holdings.StockValuationService.ValuationData;
import com.example.trading.marketdata.MarketDataService;
import com.example.trading.persistence.HoldingsRepository;
import com.example.trading.persistence.MultibaggerScoreRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
 * B-186 through the real screening path: {@code evaluateSingleStock} runs the same private
 * {@code screenStock} the 14:00 job runs, and - unlike {@code screenSingleStock} - never persists
 * (B-035), so it is a seam that needs no test hook. Every collaborator is a Mockito default mock
 * except the broker's candles, the cached valuation and the real {@link MultibaggerConfig}; a
 * default mock answers null or empty, which each optional enrichment already treats as "not
 * measured".
 *
 * <p>Fixture: 100 crore shares, a valuation cached when the price was 101 (market cap 10,100 cr,
 * mid cap) and a row whose last candle closes at 99 (9,900 cr at the row's price, small cap). The
 * default small-cap ceiling of 10,000 cr sits between the two, so the stale and the corrected value
 * give visibly different answers on every surface the market cap reaches.
 */
class ScreenStockMarketCapWiringTest {

    private static final String SYMBOL = "NSE:TESTCO";
    private static final double SHARES_CR = 100.0;
    private static final double CACHED_PRICE = 101.0;
    private static final double ROW_PRICE = 99.0;

    private BrokerClient broker;
    private StockValuationService valuationService;
    private MultibaggerScoreRepository scoreRepository;
    private MultibaggerScreenerService screener;
    private ValuationData cached;

    @BeforeEach
    void setUp() {
        broker = mock(BrokerClient.class);
        valuationService = mock(StockValuationService.class);
        scoreRepository = mock(MultibaggerScoreRepository.class);
        screener = new MultibaggerScreenerService(
                broker, mock(MarketDataService.class), valuationService, mock(HoldingsRepository.class),
                scoreRepository, mock(FiiDiiSectorAnalysisService.class), mock(NseDataService.class),
                mock(IntrinsicValuationService.class), mock(AnalystSignalService.class),
                mock(com.example.trading.analyst.AnalystTargetCaptureService.class),
                new MultibaggerConfig(),
                mock(com.example.trading.scanner.Nifty200WatchlistService.class),
                mock(com.example.trading.intelligence.recommendation.RecommendationTracker.class),
                mock(UnderDiscoveryService.class),
                mock(com.example.trading.insider.InsiderPulseService.class),
                mock(com.example.trading.fundamentals.FundamentalsHistoryService.class),
                mock(com.example.trading.fundamentals.TurnaroundDetectionService.class),
                mock(com.example.trading.fundamentals.ForensicScreenService.class),
                mock(com.example.trading.fundamentals.CapexCycleService.class),
                mock(com.example.trading.learning.ScoringVersionRegistry.class),
                mock(com.example.trading.learning.ScreeningCoverageService.class),
                mock(com.example.trading.learning.ShadowCompositeService.class),
                mock(com.example.trading.earnings.QuarterlyResultService.class),
                mock(com.example.trading.earnings.EarningsConfig.class));

        when(broker.getHistoricalData(anyString(), eq("day"), anyString(), anyString()))
                .thenAnswer(inv -> candlesEndingAt(ROW_PRICE));

        cached = new ValuationData();
        cached.setSymbol("TESTCO");
        cached.setMarketCap(CACHED_PRICE * SHARES_CR);
        cached.setSharesOutstandingCr(SHARES_CR);
        when(valuationService.getValuationData(anyString(), any())).thenReturn(cached);
    }

    /** 260 daily candles drifting up to the given close, oldest first. */
    private static List<Map<String, Object>> candlesEndingAt(double lastClose) {
        List<Map<String, Object>> out = new ArrayList<>();
        int n = 260;
        for (int i = 0; i < n; i++) {
            double close = lastClose * (0.8 + 0.2 * i / (n - 1));
            Map<String, Object> c = new HashMap<>();
            c.put("open", close);
            c.put("high", close * 1.01);
            c.put("low", close * 0.99);
            c.put("close", close);
            c.put("volume", 100_000.0);
            out.add(c);
        }
        return out;
    }

    @Test
    @DisplayName("The row stores its own price x the share count, not the cached market cap")
    void rowMarketCapIsPricedAtTheRowPrice() {
        MultibaggerScore score = screener.evaluateSingleStock(SYMBOL);

        assertThat(score).isNotNull();
        assertThat(score.getCurrentPrice()).isCloseTo(ROW_PRICE, within(1e-9));
        assertThat(score.getMarketCapCrores()).isCloseTo(ROW_PRICE * SHARES_CR, within(1e-6));
        // The gate the valuation-gap lens applies reads exactly these two stored fields.
        assertThat(score.getMarketCapCrores() / score.getCurrentPrice()).isCloseTo(SHARES_CR, within(1e-9));
    }

    @Test
    @DisplayName("Category, size bonus and the valuation size band all follow the row market cap")
    void everySizeReaderAgrees() {
        MultibaggerScore score = screener.evaluateSingleStock(SYMBOL);

        assertThat(score.getMarketCapCategory()).isEqualTo("SMALL_CAP");
        assertThat(score.getMarketCapCategory()).isEqualTo(MultibaggerScore.classifyMarketCap(
                score.getMarketCapCrores(), new MultibaggerConfig().getSmallCapMax(), new MultibaggerConfig().getMidCapMax()));
        // The +5 composite bonus is applied only on the SMALL_CAP branch, which names itself.
        assertThat(score.getBullishFactors()).contains("Small-cap: higher growth potential");
        // No PE and no DCF on this fixture, so the Valuation dimension is the size band alone:
        // 50 + 20 for small cap. The cached 10,100 cr would give 50 + 10.
        assertThat(score.getValuationScore()).isEqualTo(70);
    }

    @Test
    @DisplayName("A full screening call leaves the shared cached valuation untouched")
    void cachedValuationIsNotMutated() {
        screener.evaluateSingleStock(SYMBOL);
        screener.evaluateSingleStock(SYMBOL);

        assertThat(cached.getMarketCap()).isEqualTo(CACHED_PRICE * SHARES_CR);
        assertThat(cached.getSharesOutstandingCr()).isEqualTo(SHARES_CR);
        assertThat(cached.getStockPe()).isNull();
        assertThat(cached.getPeDeviation()).isNull();
        // And evaluating persists nothing (B-035), so this test cannot write a row anywhere.
        verify(scoreRepository, never()).save(any());
    }

    @Test
    @DisplayName("A market cap with no share count behind it (the NSE quote path) is stored as given")
    void noShareCountKeepsTheValuationsMarketCap() {
        cached.setSharesOutstandingCr(null);

        MultibaggerScore score = screener.evaluateSingleStock(SYMBOL);

        assertThat(score.getMarketCapCrores()).isEqualTo(CACHED_PRICE * SHARES_CR);
        assertThat(score.getMarketCapCategory()).isEqualTo("MID_CAP");
    }

    @Test
    @DisplayName("No valuation at all leaves the market cap unmeasured, never zero")
    void noValuationIsUnmeasured() {
        when(valuationService.getValuationData(anyString(), any())).thenReturn(null);

        MultibaggerScore score = screener.evaluateSingleStock(SYMBOL);

        assertThat(score.getMarketCapCrores()).isNull();
        assertThat(score.getMarketCapCategory()).isEqualTo("UNKNOWN");
    }
}
