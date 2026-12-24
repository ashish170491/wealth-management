package com.example.trading.learning.validation;

import com.example.trading.fundamentals.AnnualFundamentalsEntity;
import com.example.trading.fundamentals.CompoundingPersistence;
import com.example.trading.fundamentals.CompoundingPersistence.Verdict;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;

/**
 * Would the compounding track record (SPEC §43) have picked better long-term stocks in the past?
 * (SPEC §58.)
 *
 * <h2>Why this exists</h2>
 * The pick score's forward record cannot answer a long-term question for years: the first
 * picks reach 365 days in April 2027, and a significance check needs twelve independent periods
 * (§38.10). The §43 lens reads only annual accounts, and every stored year records the day its
 * filing became public ({@code available_from}, §32.2, Gotcha 100). So the lens can be asked, as
 * of any past date, using only what an investor could have read that day, and the answer checked
 * against what the prices then did. That is SPEC §40.3 item 5, and the only way to get evidence
 * at a long horizon without waiting for it.
 *
 * <h2>The rule, fixed before any result was seen</h2>
 * <ul>
 *   <li>One formation date a year, {@link #FORMATION_DAY} (1 September): March year-end accounts
 *       are filed by the end of May, so by September the latest year is public for nearly every
 *       company, and the check below still refuses any year filed later.</li>
 *   <li>On each date every stock is sorted by {@link CompoundingPersistence#analyse} over the
 *       years public by then. Proven compounders are compared with the <b>rest of the measured
 *       stocks</b> (PARTIAL and NO), never with the Nifty alone: the universe is today's list of
 *       companies, all of them survivors, so every group's absolute return is flattered and only
 *       a comparison inside the same list mostly cancels that.</li>
 *   <li>A year counts only when both sides hold at least {@link #MIN_GROUP} priced stocks. A
 *       median over three stocks is one company's story.</li>
 *   <li>Years are <b>counted, never averaged</b> (Gotcha 103): one spectacular year must not carry
 *       the result. {@link Reading#HELPED} needs compounders ahead in at least
 *       {@link #CONSISTENT_SHARE} of {@link #MIN_YEARS} or more counted years <em>and</em> a
 *       positive median gap; {@link Reading#HURT} is the mirror image; anything else is
 *       {@link Reading#NO_CLEAR_DIFFERENCE}.</li>
 *   <li>No p-value and no significance language anywhere (Gotcha 147): stocks in one year move
 *       together, so they are nothing like independent draws, and the honest sample size is the
 *       number of non-overlapping years, which is reported as {@code independentPeriods}.</li>
 * </ul>
 *
 * <h2>What it refuses</h2>
 * <ul>
 *   <li>A missing price is an absent observation, never a zero return.</li>
 *   <li>A window containing a one-day move the market's own limits rule out
 *       ({@link #DISCONTINUITY_LOW} / {@link #DISCONTINUITY_HIGH}) is dropped and named: that is a
 *       split or bonus the price series was not adjusted for, and measured across it a 1:1 bonus
 *       reads as a 50% loss.</li>
 *   <li>A year whose filing date is unknown is treated as not yet public. Guessing it public
 *       would leak a result the investor could not have read, in the flattering direction.</li>
 * </ul>
 *
 * <p>Pure: no repository, no clock, no network. It changes no score and adjusts no weight; what
 * the evidence means for the composite goes through §38.10 like everything else (Gotcha 27).
 */
public final class LensBacktest {

    private LensBacktest() {
    }

    /** The one day a year on which the lens is asked. */
    public static final MonthDay FORMATION_DAY = MonthDay.of(9, 1);

    /** Fewest priced stocks either side of the comparison for a year to count. */
    public static final int MIN_GROUP = 5;

    /** Fewest counted years before any reading but {@link Reading#TOO_FEW_YEARS}. */
    public static final int MIN_YEARS = 5;

    /** Share of counted years compounders must lead (or trail) in for a directional reading. */
    public static final double CONSISTENT_SHARE = 0.7;

    /**
     * One-day close ratios outside this band mark a window as discontinuous. Indian price bands
     * cap most stocks at 20% a day; even stocks without a band have not fallen 45% in a session
     * without a corporate action behind it, while an unadjusted 1:1 bonus reads exactly 0.5.
     */
    public static final double DISCONTINUITY_LOW = 0.55;
    public static final double DISCONTINUITY_HIGH = 1.9;

    /** How far back a close may be taken when the date itself has none (weekend plus holiday). */
    static final int MAX_BACKWARD_DAYS = 5;

    public enum Reading { HELPED, HURT, NO_CLEAR_DIFFERENCE, TOO_FEW_YEARS }

    /** One company: its annual history (any order) and whether it is a lender (§43's leverage gate). */
    public record Stock(String symbol, boolean lender, List<AnnualFundamentalsEntity> history) {
    }

    /**
     * @param medianExcess   median of (stock return minus the index's) in percentage points
     * @param beatIndexShare share of the group that did better than the index, 0-100
     */
    public record GroupStats(Verdict verdict, int stocks, Double medianReturn, Double medianExcess,
                             Double beatIndexShare) {
    }

    /**
     * One formation date.
     *
     * @param compoundersMinusRest median return of proven compounders minus median return of the
     *                             other measured stocks; null when the year does not count
     * @param counted              whether both sides had {@link #MIN_GROUP} priced stocks
     * @param unpriced             classified stocks with no usable price at one end (not yet
     *                             listed, or a gap in the series), left out
     * @param discontinuous        symbols dropped for an unadjusted split or bonus in the window
     */
    public record YearResult(LocalDate formed, LocalDate measuredTo, Double indexReturn,
                             Double universeMedianReturn, List<GroupStats> groups,
                             Double compoundersMinusRest, Double compoundersMinusNo,
                             boolean counted, int unpriced, List<String> discontinuous,
                             List<String> compounders, String note) {
    }

    public record HorizonResult(int months, List<YearResult> years, int yearsCounted,
                                int yearsCompoundersAhead, Double medianGap,
                                int independentPeriods, Reading reading, String sentence) {
    }

    // ------------------------------------------------------------------ point in time

    /**
     * The years an investor could have read on {@code asOf}: filed on or before it, oldest first.
     * A year with no filing date is excluded, never assumed public.
     */
    public static List<AnnualFundamentalsEntity> knownAt(List<AnnualFundamentalsEntity> history,
                                                         LocalDate asOf) {
        List<AnnualFundamentalsEntity> out = new ArrayList<>();
        if (history == null || asOf == null) return out;
        for (AnnualFundamentalsEntity r : history) {
            if (r.getAvailableFrom() != null && !r.getAvailableFrom().isAfter(asOf)
                    && r.getFiscalYear() != null) {
                out.add(r);
            }
        }
        out.sort((a, b) -> Integer.compare(a.getFiscalYear(), b.getFiscalYear()));
        return out;
    }

    // ------------------------------------------------------------------ prices

    /** Close on {@code d}, or the latest within {@link #MAX_BACKWARD_DAYS} before it; never after. */
    public static Double closeOnOrBefore(NavigableMap<LocalDate, Double> series, LocalDate d) {
        if (series == null || series.isEmpty() || d == null) return null;
        Map.Entry<LocalDate, Double> e = series.floorEntry(d);
        if (e == null || e.getKey().isBefore(d.minusDays(MAX_BACKWARD_DAYS))) return null;
        Double v = e.getValue();
        return v == null || v <= 0 ? null : v;
    }

    /** True when any one-day move inside {@code [from, to]} falls outside the discontinuity band. */
    static boolean discontinuous(NavigableMap<LocalDate, Double> series, LocalDate from, LocalDate to) {
        Double prev = null;
        for (Double c : series.subMap(from.minusDays(MAX_BACKWARD_DAYS), true, to, true).values()) {
            if (c == null || c <= 0) continue;
            if (prev != null) {
                double r = c / prev;
                if (r < DISCONTINUITY_LOW || r > DISCONTINUITY_HIGH) return true;
            }
            prev = c;
        }
        return false;
    }

    // ------------------------------------------------------------------ the run

    /**
     * Run the back-test at one horizon.
     *
     * @param closes    daily closes per symbol (missing symbol = no prices)
     * @param index     the benchmark's daily closes (Nifty 50)
     * @param months    holding period after each formation date
     * @param firstYear first formation year to try; earlier years cannot be judged anyway
     * @param lastPrice latest date prices exist for; a window ending after it is not formed
     */
    public static HorizonResult run(Collection<Stock> stocks,
                                    Map<String, NavigableMap<LocalDate, Double>> closes,
                                    NavigableMap<LocalDate, Double> index,
                                    int months, int firstYear, LocalDate lastPrice) {
        List<YearResult> years = new ArrayList<>();
        for (int y = firstYear; ; y++) {
            LocalDate formed = FORMATION_DAY.atYear(y);
            LocalDate to = formed.plusMonths(months);
            if (to.isAfter(lastPrice)) break;
            years.add(year(stocks, closes, index, formed, to));
        }

        List<Double> gaps = new ArrayList<>();
        int ahead = 0;
        List<Integer> countedYears = new ArrayList<>();
        for (YearResult yr : years) {
            if (!yr.counted()) continue;
            gaps.add(yr.compoundersMinusRest());
            if (yr.compoundersMinusRest() > 0) ahead++;
            countedYears.add(yr.formed().getYear());
        }
        Double medianGap = median(gaps);
        int independent = independentPeriods(countedYears, months);

        Reading reading;
        int counted = gaps.size();
        if (counted < MIN_YEARS) {
            reading = Reading.TOO_FEW_YEARS;
        } else if (ahead >= Math.ceil(counted * CONSISTENT_SHARE) && medianGap != null && medianGap > 0) {
            reading = Reading.HELPED;
        } else if (counted - ahead >= Math.ceil(counted * CONSISTENT_SHARE)
                && medianGap != null && medianGap < 0) {
            reading = Reading.HURT;
        } else {
            reading = Reading.NO_CLEAR_DIFFERENCE;
        }
        return new HorizonResult(months, years, counted, ahead, medianGap, independent, reading,
                sentence(reading, months, counted, ahead, medianGap, independent));
    }

    static YearResult year(Collection<Stock> stocks, Map<String, NavigableMap<LocalDate, Double>> closes,
                           NavigableMap<LocalDate, Double> index, LocalDate formed, LocalDate to) {
        Double i0 = closeOnOrBefore(index, formed);
        Double i1 = closeOnOrBefore(index, to);
        Double indexReturn = i0 == null || i1 == null ? null : (i1 / i0 - 1) * 100.0;

        Map<Verdict, List<Double>> returns = new EnumMap<>(Verdict.class);
        for (Verdict v : Verdict.values()) returns.put(v, new ArrayList<>());
        List<Double> universe = new ArrayList<>();
        List<String> discontinuous = new ArrayList<>();
        List<String> compounders = new ArrayList<>();
        int unpriced = 0;

        for (Stock s : stocks) {
            Verdict v = CompoundingPersistence.analyse(knownAt(s.history(), formed), s.lender()).verdict();
            NavigableMap<LocalDate, Double> series = closes.get(s.symbol());
            Double p0 = closeOnOrBefore(series, formed);
            Double p1 = closeOnOrBefore(series, to);
            if (p0 == null || p1 == null) {
                if (v != Verdict.NOT_MEASURED) unpriced++;
                continue;
            }
            if (discontinuous(series, formed, to)) {
                discontinuous.add(s.symbol());
                continue;
            }
            double r = (p1 / p0 - 1) * 100.0;
            returns.get(v).add(r);
            universe.add(r);
            if (v == Verdict.PROVEN_COMPOUNDER) compounders.add(s.symbol());
        }

        List<GroupStats> groups = new ArrayList<>();
        for (Verdict v : Verdict.values()) groups.add(stats(v, returns.get(v), indexReturn));

        List<Double> proven = returns.get(Verdict.PROVEN_COMPOUNDER);
        List<Double> rest = new ArrayList<>(returns.get(Verdict.PARTIAL));
        rest.addAll(returns.get(Verdict.NO));
        List<Double> no = returns.get(Verdict.NO);

        boolean counted = proven.size() >= MIN_GROUP && rest.size() >= MIN_GROUP;
        Double gap = counted ? median(proven) - median(rest) : null;
        Double gapNo = proven.size() >= MIN_GROUP && no.size() >= MIN_GROUP
                ? median(proven) - median(no) : null;
        String note = counted ? null
                : String.format("Not counted: %d proven compounder(s) and %d other measured stock(s) "
                        + "had prices at both ends; each side needs %d.", proven.size(), rest.size(), MIN_GROUP);

        compounders.sort(String::compareTo);
        discontinuous.sort(String::compareTo);
        return new YearResult(formed, to, indexReturn, median(universe), groups, gap, gapNo, counted,
                unpriced, discontinuous, compounders, note);
    }

    private static GroupStats stats(Verdict v, List<Double> rs, Double indexReturn) {
        if (rs.isEmpty()) return new GroupStats(v, 0, null, null, null);
        Double excess = null, beat = null;
        if (indexReturn != null) {
            List<Double> ex = new ArrayList<>();
            int b = 0;
            for (double r : rs) {
                ex.add(r - indexReturn);
                if (r > indexReturn) b++;
            }
            excess = median(ex);
            beat = 100.0 * b / rs.size();
        }
        return new GroupStats(v, rs.size(), median(rs), excess, beat);
    }

    /**
     * Counted years that do not share a holding period: a 3-year window formed in 2020 overlaps
     * those formed in 2021 and 2022, so only every third year adds new information.
     */
    static int independentPeriods(List<Integer> countedYears, int months) {
        int step = Math.max(1, (int) Math.ceil(months / 12.0));
        int n = 0;
        Integer last = null;
        for (int y : countedYears.stream().sorted().toList()) {
            if (last == null || y - last >= step) {
                n++;
                last = y;
            }
        }
        return n;
    }

    static String sentence(Reading reading, int months, int counted, int ahead, Double gap,
                           int independent) {
        String horizon = months % 12 == 0 ? (months / 12) + "-year" : months + "-month";
        String sample = String.format(" That rests on %d year(s) that could be compared, of which "
                + "%d do not overlap, so read it as evidence to weigh, not as proof.", counted, independent);
        return switch (reading) {
            case TOO_FEW_YEARS -> String.format("Only %d past year(s) had enough proven compounders "
                    + "and other measured stocks with prices to compare over a %s hold; %d are needed "
                    + "before this says anything either way.", counted, horizon, MIN_YEARS);
            case HELPED -> String.format("Over a %s hold, businesses with a proven compounding record "
                    + "did better than the other measured stocks in %d of %d years, by a median of "
                    + "%.1f points a year.", horizon, ahead, counted, gap) + sample;
            case HURT -> String.format("Over a %s hold, businesses with a proven compounding record "
                    + "did worse than the other measured stocks in %d of %d years, by a median of "
                    + "%.1f points.", horizon, counted - ahead, counted, -gap) + sample;
            case NO_CLEAR_DIFFERENCE -> String.format("Over a %s hold, businesses with a proven "
                    + "compounding record did better than the other measured stocks in %d of %d "
                    + "years and worse in the rest, with a median gap of %s. No consistent "
                    + "difference either way.", horizon, ahead, counted,
                    gap == null ? "not measured" : String.format("%.1f points", gap)) + sample;
        };
    }

    static Double median(List<Double> xs) {
        if (xs == null || xs.isEmpty()) return null;
        List<Double> s = new ArrayList<>(xs);
        s.sort(Double::compareTo);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2.0;
    }

    /** What every reading of this back-test must carry beside it. Rendered, never a tooltip. */
    public static List<String> caveats() {
        return List.of(
                "Survivors only: the stocks are today's screening list, so companies that failed or "
                        + "were delisted since are missing, which flatters every group. Compare the "
                        + "groups with each other; the absolute returns are higher than an investor "
                        + "would really have had.",
                "Price returns only: dividends are left out on both sides, including the Nifty 50, "
                        + "so a high-dividend business looks slightly worse than it was.",
                "Whether a company is a lender is read from today's classification; what a business "
                        + "does rarely changes, but it is not a point-in-time fact.",
                "The 70% share each check must hold for is a judgement (SPEC §43.4), not yet "
                        + "measured against the cross-section.",
                "Older annual filings often lack the balance sheet (SPEC §32.5), so in early years "
                        + "the return-on-capital and leverage checks are often unmeasured and the "
                        + "verdict rests on the profit-and-loss checks.");
    }
}
