package com.example.trading.learning.validation;

import com.example.trading.fundamentals.AnnualFundamentalsEntity;
import com.example.trading.fundamentals.CompoundingPersistence;
import com.example.trading.fundamentals.CompoundingPersistence.Verdict;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SPEC §58: the point-in-time back-test of the compounding track record.
 *
 * <p>The fixtures are two kinds of company, built so §43 reads one as a proven compounder and
 * the other as NO (pinned by the first test, so a change to §43 shows up here as a broken
 * fixture rather than as a mysterious reading). Prices are one close per 1 September, which is
 * all the back-test asks for, plus a daily close where a test needs one.
 */
class LensBacktestTest {

    private static final LocalDate SEP_2020 = LocalDate.of(2020, 9, 1);

    // ------------------------------------------------------------------ fixtures

    private static AnnualFundamentalsEntity row(String sym, int fy, double sales, double op, double np,
                                                double equity, double borrow, double shares,
                                                LocalDate filed) {
        return AnnualFundamentalsEntity.builder().symbol(sym).fiscalYear(fy).sales(sales)
                .operatingProfit(op).netProfit(np).profitBeforeTax(np * 1.3).interestCost(borrow * 0.09)
                .equity(equity).borrowings(borrow).shareCount(shares).faceValue(1.0)
                .availableFrom(filed).availableFromEstimated(false).consolidated(true).build();
    }

    /** Fifteen years compounding at 15%: steady margin, low debt, high return on capital. */
    private static List<AnnualFundamentalsEntity> proven(String sym) {
        List<AnnualFundamentalsEntity> h = new ArrayList<>();
        for (int fy = 2011; fy <= 2025; fy++) {
            double g = Math.pow(1.15, fy - 2011);
            h.add(row(sym, fy, 1000 * g, 200 * g, 120 * g, 500 * g, 50 * g, 10, LocalDate.of(fy, 6, 1)));
        }
        return h;
    }

    /** Flat sales, a loss every other year, heavy debt, a growing share count. */
    private static List<AnnualFundamentalsEntity> weak(String sym) {
        List<AnnualFundamentalsEntity> h = new ArrayList<>();
        for (int fy = 2011; fy <= 2025; fy++) {
            double np = fy % 2 == 0 ? 30 : -20;
            h.add(row(sym, fy, 1000, np + 20, np, 500, 600, 10 * Math.pow(1.07, fy - 2011),
                    LocalDate.of(fy, 6, 1)));
        }
        return h;
    }

    /** One close each 1 September from {@code firstYear}, growing by {@code returns[i]} percent. */
    private static NavigableMap<LocalDate, Double> path(int firstYear, double... returns) {
        NavigableMap<LocalDate, Double> m = new TreeMap<>();
        double p = 100;
        m.put(LocalDate.of(firstYear, 9, 1), p);
        for (int i = 0; i < returns.length; i++) {
            p *= 1 + returns[i] / 100.0;
            m.put(LocalDate.of(firstYear + i + 1, 9, 1), p);
        }
        return m;
    }

    private static NavigableMap<LocalDate, Double> flat(int fromYear, int toYear) {
        NavigableMap<LocalDate, Double> m = new TreeMap<>();
        for (int y = fromYear; y <= toYear; y++) m.put(LocalDate.of(y, 9, 1), 100.0);
        return m;
    }

    /**
     * Five compounders and five weak companies. From 2016 the weak ones stay flat and the
     * compounders move by {@code gaps[i]} percent in formation year 2016 + i.
     */
    private record World(List<LensBacktest.Stock> stocks, Map<String, NavigableMap<LocalDate, Double>> closes) {
    }

    private static World world(double... gaps) {
        List<LensBacktest.Stock> stocks = new ArrayList<>();
        Map<String, NavigableMap<LocalDate, Double>> closes = new HashMap<>();
        double[] zero = new double[gaps.length];
        for (int i = 0; i < 5; i++) {
            stocks.add(new LensBacktest.Stock("NSE:P" + i, false, proven("NSE:P" + i)));
            closes.put("NSE:P" + i, path(2016, gaps));
            stocks.add(new LensBacktest.Stock("NSE:W" + i, false, weak("NSE:W" + i)));
            closes.put("NSE:W" + i, path(2016, zero));
        }
        return new World(stocks, closes);
    }

    // ------------------------------------------------------------------ fixture sanity

    @Test
    void fixturesReadAsIntended() {
        assertThat(CompoundingPersistence.analyse(LensBacktest.knownAt(proven("X"), SEP_2020), false)
                .verdict()).isEqualTo(Verdict.PROVEN_COMPOUNDER);
        assertThat(CompoundingPersistence.analyse(LensBacktest.knownAt(weak("X"), SEP_2020), false)
                .verdict()).isEqualTo(Verdict.NO);
    }

    // ------------------------------------------------------------------ point in time

    @Test
    void aYearFiledAfterTheFormationDateIsNotKnownOnIt() {
        List<AnnualFundamentalsEntity> h = proven("X");
        h.get(9).setAvailableFrom(LocalDate.of(2020, 9, 15));   // FY2020, filed late
        List<AnnualFundamentalsEntity> known = LensBacktest.knownAt(h, SEP_2020);
        assertThat(known).extracting(AnnualFundamentalsEntity::getFiscalYear)
                .containsExactly(2011, 2012, 2013, 2014, 2015, 2016, 2017, 2018, 2019);
    }

    @Test
    void aYearWithNoFilingDateIsNeverAssumedPublic() {
        List<AnnualFundamentalsEntity> h = proven("X");
        h.get(9).setAvailableFrom(null);
        assertThat(LensBacktest.knownAt(h, LocalDate.of(2030, 1, 1)))
                .extracting(AnnualFundamentalsEntity::getFiscalYear).doesNotContain(2020);
    }

    @Test
    void aCompanyWithTooShortARecordOnTheDateIsNotMeasuredThenEvenIfItLaterQualifies() {
        List<AnnualFundamentalsEntity> h = new ArrayList<>(proven("X").subList(6, 15)); // FY2017-2025
        assertThat(CompoundingPersistence.analyse(LensBacktest.knownAt(h, LocalDate.of(2019, 9, 1)), false)
                .verdict()).isEqualTo(Verdict.NOT_MEASURED);
        assertThat(CompoundingPersistence.analyse(LensBacktest.knownAt(h, LocalDate.of(2022, 9, 1)), false)
                .verdict()).isEqualTo(Verdict.PROVEN_COMPOUNDER);
    }

    // ------------------------------------------------------------------ prices

    @Test
    void aCloseIsNeverTakenFromAfterTheDateOrFromMoreThanFiveDaysBefore() {
        NavigableMap<LocalDate, Double> s = new TreeMap<>();
        s.put(LocalDate.of(2020, 8, 25), 90.0);
        s.put(LocalDate.of(2020, 9, 2), 110.0);
        assertThat(LensBacktest.closeOnOrBefore(s, SEP_2020)).isNull();          // 7 days back, 1 ahead
        s.put(LocalDate.of(2020, 8, 28), 95.0);                                   // a Friday
        assertThat(LensBacktest.closeOnOrBefore(s, SEP_2020)).isEqualTo(95.0);
    }

    @Test
    void anUnadjustedBonusIsDroppedAndNamedRatherThanReadAsAHalving() {
        World w = world(0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        // P0 has a 1:1 bonus in the 2020 window that its prices were never adjusted for.
        NavigableMap<LocalDate, Double> p0 = w.closes().get("NSE:P0");
        double before = p0.get(SEP_2020);
        p0.put(LocalDate.of(2021, 2, 1), before);
        p0.put(LocalDate.of(2021, 2, 2), before / 2);
        p0.put(LocalDate.of(2021, 9, 1), before / 2);

        LensBacktest.YearResult y = LensBacktest.year(w.stocks(), w.closes(), flat(2016, 2026),
                SEP_2020, SEP_2020.plusMonths(12));

        assertThat(y.discontinuous()).containsExactly("NSE:P0");
        assertThat(y.compounders()).doesNotContain("NSE:P0");
        LensBacktest.GroupStats proven = group(y, Verdict.PROVEN_COMPOUNDER);
        assertThat(proven.stocks()).isEqualTo(4);
        assertThat(proven.medianReturn()).isEqualTo(0.0);   // not dragged to -50
    }

    @Test
    void aMissingPriceIsAnAbsentObservationNotAZeroReturn() {
        World w = world(10, 10, 10, 10, 10, 10, 10, 10, 10, 10);
        w.closes().remove("NSE:P0");
        w.closes().put("NSE:P1", new TreeMap<>());
        LensBacktest.YearResult y = LensBacktest.year(w.stocks(), w.closes(), flat(2016, 2026),
                SEP_2020, SEP_2020.plusMonths(12));
        assertThat(y.unpriced()).isEqualTo(2);
        assertThat(group(y, Verdict.PROVEN_COMPOUNDER).stocks()).isEqualTo(3);
        assertThat(group(y, Verdict.PROVEN_COMPOUNDER).medianReturn()).isCloseTo(10.0, within());
        assertThat(y.counted()).as("3 compounders is under the floor of 5").isFalse();
        assertThat(y.note()).contains("each side needs 5");
    }

    // ------------------------------------------------------------------ the reading

    @Test
    void yearsAreCountedNotAveraged_oneHugeYearDoesNotCarryTheResult() {
        // Mean gap +13.0 points, median +2: averaging says compounders won. They led in 4 of 6
        // years, under the 70% the rule needs, so the honest reading is no clear difference.
        World w = world(80, 2, 2, 2, -3, -3);
        LensBacktest.HorizonResult r = LensBacktest.run(w.stocks(), w.closes(), flat(2016, 2022),
                12, 2016, LocalDate.of(2022, 9, 1));
        assertThat(r.yearsCounted()).isEqualTo(6);
        assertThat(r.yearsCompoundersAhead()).isEqualTo(4);
        assertThat(r.medianGap()).isCloseTo(2.0, within());
        assertThat(r.reading()).isEqualTo(LensBacktest.Reading.NO_CLEAR_DIFFERENCE);
    }

    @Test
    void consistentlyAheadWithAPositiveMedianGapIsHelped() {
        World w = world(5, 3, 2, 4, 1, -1);
        LensBacktest.HorizonResult r = LensBacktest.run(w.stocks(), w.closes(), flat(2016, 2022),
                12, 2016, LocalDate.of(2022, 9, 1));
        assertThat(r.yearsCompoundersAhead()).isEqualTo(5);
        assertThat(r.reading()).isEqualTo(LensBacktest.Reading.HELPED);
        assertThat(r.sentence()).contains("5 of 6 years").contains("not as proof");
    }

    @Test
    void consistentlyBehindIsHurt() {
        World w = world(-5, -3, -2, -4, -1, 1);
        LensBacktest.HorizonResult r = LensBacktest.run(w.stocks(), w.closes(), flat(2016, 2022),
                12, 2016, LocalDate.of(2022, 9, 1));
        assertThat(r.reading()).isEqualTo(LensBacktest.Reading.HURT);
    }

    @Test
    void fewerThanFiveComparableYearsSaysNothingEitherWay() {
        World w = world(9, 9, 9, 9, 9, 9);
        LensBacktest.HorizonResult r = LensBacktest.run(w.stocks(), w.closes(), flat(2016, 2022),
                12, 2016, LocalDate.of(2020, 9, 1));
        assertThat(r.years()).hasSize(4);   // 2016..2019; a window ending after the last price is not formed
        assertThat(r.reading()).isEqualTo(LensBacktest.Reading.TOO_FEW_YEARS);
    }

    @Test
    void overlappingThreeYearWindowsAreNotSeparatePeriods() {
        assertThat(LensBacktest.independentPeriods(List.of(2016, 2017, 2018, 2019, 2020, 2021), 36))
                .isEqualTo(2);
        assertThat(LensBacktest.independentPeriods(List.of(2016, 2017, 2019), 12)).isEqualTo(3);
        assertThat(LensBacktest.independentPeriods(List.of(2016, 2018, 2021), 36)).isEqualTo(2);
    }

    @Test
    void groupsAreSetBesideTheIndex() {
        World w = world(10, 10, 10, 10, 10, 10, 10, 10, 10, 10);
        LensBacktest.YearResult y = LensBacktest.year(w.stocks(), w.closes(), path(2016, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4),
                SEP_2020, SEP_2020.plusMonths(12));
        assertThat(y.indexReturn()).isCloseTo(4.0, within());
        LensBacktest.GroupStats p = group(y, Verdict.PROVEN_COMPOUNDER);
        assertThat(p.medianExcess()).isCloseTo(6.0, within());
        assertThat(p.beatIndexShare()).isEqualTo(100.0);
        assertThat(group(y, Verdict.NO).beatIndexShare()).isEqualTo(0.0);
    }

    // ------------------------------------------------------------------ wording

    private static final Pattern FORBIDDEN = Pattern.compile(
            "\\b(buy|sell|significant|significance|p-value|guarantee|will rise|recommend)\\b",
            Pattern.CASE_INSENSITIVE);

    @Test
    void noSentenceClaimsSignificanceOrTellsTheReaderToTransact() {
        List<String> texts = new ArrayList<>(LensBacktest.caveats());
        for (LensBacktest.Reading r : LensBacktest.Reading.values()) {
            texts.add(LensBacktest.sentence(r, 12, 6, 4, 2.0, 6));
            texts.add(LensBacktest.sentence(r, 36, 6, 2, -1.0, 2));
        }
        for (String t : texts) assertThat(FORBIDDEN.matcher(t).find()).as(t).isFalse();
    }

    private static LensBacktest.GroupStats group(LensBacktest.YearResult y, Verdict v) {
        return y.groups().stream().filter(g -> g.verdict() == v).findFirst().orElseThrow();
    }

    private static org.assertj.core.data.Offset<Double> within() {
        return org.assertj.core.data.Offset.offset(1e-6);
    }
}
