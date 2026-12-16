package com.example.trading.multibagger;

import com.example.trading.holdings.StockValuationService.ValuationData;
import com.example.trading.valuation.EpsSeries;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Pins that a screening row's market cap is priced at that row's own price (the share-basis timing
 * defect, B-186).
 *
 * <p>{@code ValuationData} is cached for 24 hours and its market cap is price x shares at the
 * moment it was computed - on a weekday that is usually the 10:00 discovery scan - while the row's
 * {@code current_price} is the 14:xx candle close. Stored side by side, market cap / price then
 * measured the intraday move, and the valuation-gap share-basis gate (SPEC 57, G7) refused stocks
 * for it: 4 refusals from the evening-only run of 13 Oct, 25 from the 14:00 run of 21 Oct.
 *
 * <p><b>What is measured and what is reconstructed.</b> The stored market caps, row prices, scan
 * prices and FY0 share counts are verbatim from the database (read-only, 26 Oct 2026). The quarterly
 * share count behind a stored market cap is <b>not persisted anywhere</b>, so every share count used
 * here is <b>reconstructed, approximate, and not checked against any filing</b>: stored market cap
 * / the price it is believed to have been priced at.
 * <ul>
 *   <li>INFY and BBOX: divided by the 10:00 discovery-scan price, which the scan takes seconds after
 *       warming the valuation cache (fit within 0.05%). The valuation's own price is never stored,
 *       so this is an inference: INFY's 474,660 is exactly 405 x 1,172.00, suggesting the valuation
 *       priced at 1,172.00 rather than the scan's 1,171.95 - a 0.004% difference that does not change
 *       any assertion here.</li>
 *   <li>The five persistent cases: divided by the row's own price, from Saturday or evening runs
 *       whose boot ran no earlier job, so both prices are the same moment.</li>
 * </ul>
 * The figures pin the arithmetic of the fix, not the true share counts of these companies.
 */
class ScreeningRowMarketCapTest {

    /** Share count behind a stored market cap, recovered from the price it was priced at. */
    private static double sharesBehind(double storedMarketCapCr, double pricedAt) {
        return storedMarketCapCr / pricedAt;
    }

    /** A cached valuation as StockValuationService's fundamentals path builds it. */
    private static ValuationData cached(double marketCapCr, double sharesCr) {
        ValuationData v = new ValuationData();
        v.setSymbol("TEST");
        v.setMarketCap(marketCapCr);
        v.setSharesOutstandingCr(sharesCr);
        return v;
    }

    /** The G7 gate, exactly as ValuationGapService calls it: null means it passes. */
    private static Double gate(Double rowMarketCap, double rowPrice, double fy0SharesCr) {
        return EpsSeries.shareBasisGap(rowMarketCap, rowPrice, fy0SharesCr);
    }

    // ------------------------------------------------------------------ the timing artefact

    @Nested
    @DisplayName("Timing artefacts no longer refuse a stock")
    class TimingArtefacts {

        @Test
        @DisplayName("INFY 22 Oct: market cap priced at 1,171.95 beside a 1,147.70 row price")
        void infy() {
            double stored = 474_660.0, scanPrice = 1171.95, rowPrice = 1147.70, fy0 = 404.8;
            double shares = sharesBehind(stored, scanPrice);
            ValuationData v = cached(stored, shares);

            // Before: the stored market cap read +2.17% against the FY0 share count and was refused.
            assertThat(gate(stored, rowPrice, fy0)).isNotNull().isCloseTo(0.0217, within(0.0002));

            Double row = MultibaggerScreenerService.rowMarketCap(v, rowPrice);
            assertThat(row).isCloseTo(rowPrice * shares, within(1e-6));
            assertThat(row).isCloseTo(464_838.3, within(0.1));
            assertThat(gate(row, rowPrice, fy0)).as("timing alone must no longer refuse INFY").isNull();
        }

        @Test
        @DisplayName("BBOX 19 Oct: market cap priced at 918.55 beside an 899.15 row price")
        void bbox() {
            double stored = 16_313.448, scanPrice = 918.55, rowPrice = 899.15, fy0 = 17.75;
            double shares = sharesBehind(stored, scanPrice);
            assertThat(shares).isCloseTo(17.76, within(1e-9));
            ValuationData v = cached(stored, shares);

            assertThat(gate(stored, rowPrice, fy0)).isNotNull().isCloseTo(0.0222, within(0.0002));

            Double row = MultibaggerScreenerService.rowMarketCap(v, rowPrice);
            assertThat(row).isCloseTo(899.15 * 17.76, within(1e-6));
            assertThat(row).isCloseTo(15_968.904, within(0.001));
            assertThat(gate(row, rowPrice, fy0)).as("timing alone must no longer refuse BBOX").isNull();
        }

        @Test
        @DisplayName("A valuation cached at 100 meeting a candle close of 103 is priced at 103")
        void cachedPriceIsNotUsed() {
            ValuationData v = cached(100.0 * 50.0, 50.0);

            assertThat(MultibaggerScreenerService.rowMarketCap(v, 103.0)).isCloseTo(5150.0, within(1e-9));
            assertThat(gate(MultibaggerScreenerService.rowMarketCap(v, 103.0), 103.0, 50.0)).isNull();
            assertThat(v.getMarketCap()).as("the shared cached object must not be mutated").isEqualTo(5000.0);
        }
    }

    // ------------------------------------------------------------------ genuine discrepancies

    @Nested
    @DisplayName("Persistent discrepancies are still refused")
    class PersistentCases {

        private void stillRefused(double stored, double pricedAt, double fy0, double expectedGap) {
            ValuationData v = cached(stored, sharesBehind(stored, pricedAt));
            Double row = MultibaggerScreenerService.rowMarketCap(v, pricedAt);
            Double atRowPrice = gate(row, pricedAt, fy0);
            assertThat(atRowPrice).isNotNull().isCloseTo(expectedGap, within(0.0005));
            // And the reading no longer depends on the row's price: a 3% intraday move either way
            // leaves it exactly where it was, so only the share count can move it.
            for (double move : new double[] {0.97, 1.03}) {
                double p = pricedAt * move;
                assertThat(gate(MultibaggerScreenerService.rowMarketCap(v, p), p, fy0))
                        .isCloseTo(atRowPrice, within(1e-9));
            }
        }

        @Test
        @DisplayName("ATGL 17 Oct: a 1.000-crore share count, about 1/110 of the filed one")
        void atgl() {
            stillRefused(579.35, 579.35, 109.98, -0.99091);
        }

        @Test
        @DisplayName("WIPRO 17 Oct: 5.6% fewer shares than FY2026")
        void wipro() {
            stillRefused(182_648.2, 184.4, 1048.85, -0.05563);
        }

        @Test
        @DisplayName("COFORGE 17 Oct: 31.7% more shares than FY2026")
        void coforge() {
            stillRefused(86_371.575, 1951.9, 33.6, 0.31696);
        }

        @Test
        @DisplayName("JSWENERGY 17 Oct: 4.3% more shares than FY2026")
        void jswEnergy() {
            stillRefused(88_433.5544, 482.6, 175.618, 0.04341);
        }

        @Test
        @DisplayName("GODREJPROP 24 Oct: a 1.000-crore share count, about 1/30 of the filed one")
        void godrejProp() {
            stillRefused(1496.5, 1496.5, 30.12, -0.96680);
        }
    }

    // ------------------------------------------------------------------ null handling and fallbacks

    @Nested
    @DisplayName("Null handling")
    class NullHandling {

        @Test
        @DisplayName("No valuation is no market cap")
        void noValuation() {
            assertThat(MultibaggerScreenerService.rowMarketCap(null, 100.0)).isNull();
        }

        @Test
        @DisplayName("A market cap with no share count behind it (the NSE quote path) is kept as given")
        void noShareCount() {
            ValuationData v = new ValuationData();
            v.setMarketCap(3000.0);
            assertThat(MultibaggerScreenerService.rowMarketCap(v, 103.0)).isEqualTo(3000.0);

            v.setSharesOutstandingCr(0.0);
            assertThat(MultibaggerScreenerService.rowMarketCap(v, 103.0)).isEqualTo(3000.0);
        }

        @Test
        @DisplayName("The sector-PE fallback (nothing measured) stays unmeasured, never zero")
        void fallbackStaysNull() {
            assertThat(MultibaggerScreenerService.rowMarketCap(new ValuationData(), 103.0)).isNull();
        }

        @Test
        @DisplayName("A non-positive row price never prices the market cap")
        void badPrice() {
            ValuationData v = cached(5000.0, 50.0);
            assertThat(MultibaggerScreenerService.rowMarketCap(v, 0.0)).isEqualTo(5000.0);
        }
    }

    // ------------------------------------------------------------------ the size band uses the same value

    @Nested
    @DisplayName("The valuation score's size band reads the same market cap as the row")
    class SizeBand {

        private MultibaggerScreenerService screener;

        @BeforeEach
        void setUp() {
            screener = new MultibaggerScreenerService(
                    null, null, null, null, null, null, null, null, null, null, new MultibaggerConfig(),
                    null, null, null, null, null, null, null, null, null, null, null, null, null);
        }

        @Test
        @DisplayName("Cached at 10,100 cr (mid cap), priced at the row's close it is 9,900 cr (small cap)")
        void bandFollowsTheRowPrice() {
            // 100 crore shares; cached at 101, the row's candle closes at 99. The default small-cap
            // ceiling is 10,000 cr, so the two prices fall either side of it.
            ValuationData v = cached(10_100.0, 100.0);
            Double row = MultibaggerScreenerService.rowMarketCap(v, 99.0);
            MultibaggerConfig c = new MultibaggerConfig();

            assertThat(MultibaggerScore.classifyMarketCap(row, c.getSmallCapMax(), c.getMidCapMax()))
                    .isEqualTo("SMALL_CAP");
            // The size band inside the valuation score is the same comparison and must agree:
            // +20 for small cap against +10 for mid cap.
            Integer atRow = screener.scoreValuation(v, 99.0, new ArrayList<>(), new ArrayList<>());
            ValuationData sameAtCache = cached(10_100.0, 100.0);
            Integer atCache = screener.scoreValuation(sameAtCache, 101.0, new ArrayList<>(), new ArrayList<>());
            assertThat(atRow).isEqualTo(70);
            assertThat(atCache).isEqualTo(60);
        }
    }
}
