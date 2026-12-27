package com.example.trading.intelligence.recommendation;

import com.example.trading.marketdata.MarketDataService;
import com.example.trading.multibagger.MultibaggerScreenerService;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Retrospective test of the technical scoring dimensions against known outcomes
 * (SPEC §33, plan feature F6).
 *
 * <p>Forward accuracy tracking (SPEC §23) only started in Apr-2026 and needs quarters to
 * mature. This asks a different question that can be answered today: <b>as of a past date,
 * would our dimensions have separated the eventual winners from their sector peers?</b>
 *
 * <h2>What this can and cannot prove</h2>
 * It can prove a dimension was <b>blind</b> — if the winners scored no better than the
 * controls on Price Structure in their base year, Price Structure was not going to find
 * them. It <b>cannot</b> prove a dimension works: both lists were chosen in 2026 with full
 * knowledge of what happened, so the winners are survivorship-selected and the controls are
 * selected to be unremarkable. A positive separation here is a hypothesis for the forward IC
 * to test, never a result to re-weight on.
 *
 * <p>Fundamental dimensions (Valuation, Financial Quality, Institutional Interest, and every
 * earnings-based bonus) <b>cannot be computed as-of a past date</b> — NSE's integrated-filing
 * data only reaches back to ~Mar-2025 and there is no point-in-time fundamentals store. Those
 * dimensions are reported as untested rather than quietly skipped: a coverage report that
 * looks complete when it is partial is worse than no report.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetroBacktestService {

    private final MarketDataService marketDataService;
    private final MultibaggerScreenerService screenerService;

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** Dimensions computable from price/volume history alone, i.e. testable as-of a past date. */
    static final List<String> TESTED_DIMENSIONS =
            List.of("Technical Momentum", "Volume Accumulation", "Relative Strength", "Price Structure");

    /**
     * Dimensions that exist in the live composite but cannot be reconstructed historically.
     * Named explicitly in the output — see the class note on silent partial coverage.
     */
    static final List<String> UNTESTED_DIMENSIONS =
            List.of("Valuation", "Institutional Interest", "Sector Tailwind", "Financial Quality",
                    "Earnings Growth bonus", "Insider Activity bonus", "Capital Efficiency bonus",
                    "Wealth Signals bonus", "Analyst Signal bonus", "Insider Pulse");

    /**
     * Candles required before a case is scored. At or above every scorer's own minimum
     * (weekly momentum needs 26 weekly bars, about 130 days; volume 60; relative strength and
     * price structure 50), so no dimension is scored on its insufficient-data default. Pinned
     * by RetroBacktestServiceTest (Gotcha 78).
     */
    static final int MIN_HISTORY_CANDLES = 200;

    /**
     * The longest window any tested scorer reads: Price Structure's 52-week range (252 bars;
     * Relative Strength's one-year return reads 250). A case scored on less sees a truncated
     * window, so the fixture's listing-age rule is derived from this rather than stated as a
     * free constant (B-050).
     */
    static final int LONGEST_SCORER_LOOKBACK_BARS = 252;

    /** NSE trading days in a calendar year: 52 weeks of 5 days less about 12 exchange holidays. */
    static final double NSE_TRADING_DAYS_PER_YEAR = 248.0;

    /**
     * Months a stock must have been listed before the as-of date (31-Dec of the year before
     * its base year) for the longest scorer window to be full: 252 bars at ~248 a year rounds
     * up to 13 calendar months.
     */
    static int minMonthsListedBeforeWindowEnd() {
        return (int) Math.ceil(LONGEST_SCORER_LOOKBACK_BARS / NSE_TRADING_DAYS_PER_YEAR * 12);
    }

    /**
     * Acknowledged 2018-2023 multibaggers with the year their run began, paired with control
     * stocks from comparable sectors that did <i>not</i> multiply. Controls are not optional
     * garnish: without them a "winners scored 72 on momentum" figure means nothing, because
     * the whole market may have scored 72 that year.
     */
    static final List<RetroCase> DEFAULT_CASES = List.of(
            // KPITTECH, POLYCAB and SONACOMS carry their listing month because each listed too
            // close to its base year to ever be scored (B-050). They are kept, and reported by
            // validateFixture() and in every run's skipDetails, rather than swapped: choosing
            // a replacement or a later base year is a judgement for SPEC §33, not a code fix.
            new RetroCase("NSE:KPITTECH", 2020, true, "IT", YearMonth.of(2019, 4)),
            new RetroCase("NSE:TANLA", 2020, true, "IT"),
            new RetroCase("NSE:DEEPAKNTR", 2019, true, "Chemicals"),
            new RetroCase("NSE:VBL", 2020, true, "Consumer"),
            new RetroCase("NSE:POLYCAB", 2020, true, "Capital Goods", YearMonth.of(2019, 4)),
            new RetroCase("NSE:CGPOWER", 2021, true, "Capital Goods"),
            new RetroCase("NSE:APLAPOLLO", 2019, true, "Metals"),
            new RetroCase("NSE:PERSISTENT", 2020, true, "IT"),
            // JBCHEPHARM deliberately omitted: B-027 established the ticker no longer
            // resolves at the broker. Per Gotcha 14, a dead symbol is removed, never
            // replaced with a guess.
            new RetroCase("NSE:SONACOMS", 2021, true, "Auto", YearMonth.of(2021, 6)),

            new RetroCase("NSE:WIPRO", 2020, false, "IT"),
            new RetroCase("NSE:TECHM", 2020, false, "IT"),
            new RetroCase("NSE:TATACHEM", 2019, false, "Chemicals"),
            new RetroCase("NSE:TATACONSUM", 2020, false, "Consumer"),
            new RetroCase("NSE:BHEL", 2020, false, "Capital Goods"),
            new RetroCase("NSE:NBCC", 2021, false, "Capital Goods"),
            new RetroCase("NSE:SAIL", 2019, false, "Metals"),
            new RetroCase("NSE:LTTS", 2020, false, "IT"),
            new RetroCase("NSE:LUPIN", 2020, false, "Pharma"),
            new RetroCase("NSE:BOSCHLTD", 2021, false, "Auto"));

    /**
     * Score every case as-of its base year and report per-dimension separation between
     * winners and controls.
     *
     * @param cases null to use {@link #DEFAULT_CASES}
     */
    public RetroBacktestResult run(List<RetroCase> cases) {
        List<RetroCase> work = (cases == null || cases.isEmpty()) ? DEFAULT_CASES : cases;
        List<RetroScore> scored = new ArrayList<>();
        List<RetroSkip> skips = new ArrayList<>();

        for (RetroCase c : work) {
            // A case whose listing cannot fill the longest scorer window is reported up front,
            // and costs no broker call: no amount of history fetching can score it.
            Optional<String> listing = listingProblem(c);
            if (listing.isPresent()) {
                skips.add(new RetroSkip(c.symbol(), c.baseYear(), group(c), "LISTED_TOO_RECENTLY",
                        null, listing.get()));
                continue;
            }
            try {
                Attempt a = scoreAsOf(c);
                if (a.score() != null) scored.add(a.score());
                else skips.add(a.skip());
            } catch (Exception e) {
                skips.add(new RetroSkip(c.symbol(), c.baseYear(), group(c), "ERROR", null, e.getMessage()));
            }
        }

        Map<String, DimensionSeparation> separation = new LinkedHashMap<>();
        for (String dim : TESTED_DIMENSIONS) {
            List<Integer> win = new ArrayList<>();
            List<Integer> ctl = new ArrayList<>();
            for (RetroScore s : scored) {
                Integer v = s.getDimensionScores().get(dim);
                if (v == null) continue;
                (s.isWinner() ? win : ctl).add(v);
            }
            separation.put(dim, DimensionSeparation.of(dim, win, ctl));
        }

        List<String> skipped = skips.stream()
                .map(k -> k.symbol() + " (" + k.baseYear() + ", " + k.group().toLowerCase() + "): " + k.detail())
                .toList();
        // Loud about what was dropped: a silent cap reads as full coverage (no-silent-caps rule).
        if (!skips.isEmpty()) {
            log.warn("Retro-backtest: {} of {} cases could not be scored: {}",
                    skips.size(), work.size(), skipped);
        }

        int winnersRequested = (int) work.stream().filter(RetroCase::winner).count();
        int winnersScored = (int) scored.stream().filter(RetroScore::isWinner).count();

        return RetroBacktestResult.builder()
                .casesRequested(work.size())
                .casesScored(scored.size())
                .winnersRequested(winnersRequested)
                .winnersScored(winnersScored)
                .controlsRequested(work.size() - winnersRequested)
                .controlsScored(scored.size() - winnersScored)
                .skipped(skipped)
                .skipDetails(skips)
                .scores(scored)
                .separation(separation)
                .testedDimensions(TESTED_DIMENSIONS)
                .untestedDimensions(UNTESTED_DIMENSIONS)
                .minHistoryCandles(MIN_HISTORY_CANDLES)
                .listingRule(String.format("A case needs at least %d candles before 31-Dec of the year "
                                + "before its base year, and a listing at least %d months before that date "
                                + "(the longest scorer window is %d trading days).",
                        MIN_HISTORY_CANDLES, minMonthsListedBeforeWindowEnd(), LONGEST_SCORER_LOOKBACK_BARS))
                .caveat("Winners and controls were both selected in 2026 with knowledge of what "
                        + "happened. This can show a dimension was blind to the winners; it cannot "
                        + "show a dimension works. Fundamental dimensions are untested - no "
                        + "point-in-time fundamentals exist before ~Mar-2025. With a handful of "
                        + "cases a side, one stock can move a group's average a long way: read the "
                        + "median, the spread and the leave-one-out shift beside every gap.")
                .build();
    }

    /**
     * Cases in a fixture that can never be scored, with the reason. A case without a recorded
     * listing month is not checked here; the candle gate still checks it at run time.
     */
    static List<FixtureProblem> validateFixture(List<RetroCase> cases) {
        List<FixtureProblem> out = new ArrayList<>();
        for (RetroCase c : cases) {
            listingProblem(c).ifPresent(r -> out.add(new FixtureProblem(c.symbol(), c.baseYear(), group(c), r)));
        }
        return out;
    }

    private static Optional<String> listingProblem(RetroCase c) {
        if (c.listedOn() == null) return Optional.empty();
        LocalDate asOf = LocalDate.of(c.baseYear() - 1, 12, 31);
        LocalDate latestListing = asOf.minusMonths(minMonthsListedBeforeWindowEnd());
        // Conservative: treat the listing as the end of its month.
        if (c.listedOn().atEndOfMonth().isAfter(latestListing)) {
            return Optional.of(String.format("listed %s, but base year %d needs a listing by %s to "
                            + "fill the %d-day scoring window ending %s",
                    c.listedOn(), c.baseYear(), YearMonth.from(latestListing),
                    LONGEST_SCORER_LOOKBACK_BARS, asOf));
        }
        return Optional.empty();
    }

    private static String group(RetroCase c) {
        return c.winner() ? "WINNER" : "CONTROL";
    }

    /**
     * Reconstruct the price/volume-only dimensions using candles up to 31-Dec of the year
     * BEFORE the base year, so the scoring never sees the move it is supposed to predict.
     */
    private Attempt scoreAsOf(RetroCase c) {
        String to = (c.baseYear() - 1) + "-12-31 15:30:00";
        String from = (c.baseYear() - 4) + "-01-01 09:15:00";

        List<Map<String, Object>> history = marketDataService.getRecentCandles(c.symbol(), "day", from, to);
        int candles = history == null ? 0 : history.size();
        if (candles < MIN_HISTORY_CANDLES) {
            return Attempt.skipped(new RetroSkip(c.symbol(), c.baseYear(), group(c), "INSUFFICIENT_HISTORY",
                    candles, String.format("%d daily candles between %s and %s, %d needed",
                            candles, from.substring(0, 10), to.substring(0, 10), MIN_HISTORY_CANDLES)));
        }

        List<Map<String, Object>> nifty = marketDataService.getRecentCandles("NSE:NIFTY 50", "day", from, to);
        double asOfPrice = closeOf(history.get(history.size() - 1));
        if (asOfPrice <= 0) {
            return Attempt.skipped(new RetroSkip(c.symbol(), c.baseYear(), group(c), "NO_AS_OF_PRICE",
                    candles, "the last candle before the base year has no usable close"));
        }

        Map<String, Integer> dims = screenerService.scoreTechnicalDimensions(history, nifty, asOfPrice);

        Double forwardReturn = null;
        try {
            String fwdTo = (c.baseYear() + 3) + "-12-31 15:30:00";
            List<Map<String, Object>> fwd = marketDataService.getRecentCandles(
                    c.symbol(), "day", (c.baseYear()) + "-01-01 09:15:00", fwdTo);
            if (fwd != null && !fwd.isEmpty()) {
                double end = closeOf(fwd.get(fwd.size() - 1));
                if (end > 0) forwardReturn = 100.0 * (end - asOfPrice) / asOfPrice;
            }
        } catch (Exception e) {
            log.debug("Retro-backtest: forward return unavailable for {}: {}", c.symbol(), e.getMessage());
        }

        return Attempt.scored(RetroScore.builder()
                .symbol(c.symbol())
                .baseYear(c.baseYear())
                .winner(c.winner())
                .sector(c.sector())
                .asOfPrice(asOfPrice)
                .forwardReturnPercent(forwardReturn)
                .dimensionScores(dims)
                .build());
    }

    private static double closeOf(Map<String, Object> candle) {
        Object v = candle.get("close");
        return v instanceof Number n ? n.doubleValue() : 0;
    }

    // ---- DTOs ----

    /**
     * One fixture case. {@code listedOn} is the listing month when it matters (a listing close
     * to the base year); null means it was not recorded, and the candle gate checks at run time.
     */
    public record RetroCase(String symbol, int baseYear, boolean winner, String sector, YearMonth listedOn) {
        public RetroCase(String symbol, int baseYear, boolean winner, String sector) {
            this(symbol, baseYear, winner, sector, null);
        }
    }

    /**
     * A case that was not scored. {@code group} is WINNER or CONTROL so a reader can see which
     * side of the comparison lost it; {@code candles} is null when no history was fetched.
     * Reasons: LISTED_TOO_RECENTLY, INSUFFICIENT_HISTORY, NO_AS_OF_PRICE, ERROR.
     */
    public record RetroSkip(String symbol, int baseYear, String group, String reason, Integer candles,
                            String detail) {}

    /** A fixture case that can never be scored, found before any broker call. */
    public record FixtureProblem(String symbol, int baseYear, String group, String reason) {}

    private record Attempt(RetroScore score, RetroSkip skip) {
        static Attempt scored(RetroScore s) {
            return new Attempt(s, null);
        }

        static Attempt skipped(RetroSkip k) {
            return new Attempt(null, k);
        }
    }

    @Data
    @Builder
    public static class RetroScore {
        private String symbol;
        private int baseYear;
        private boolean winner;
        private String sector;
        private double asOfPrice;
        private Double forwardReturnPercent;
        private Map<String, Integer> dimensionScores;
    }

    /** Winners-vs-controls separation for one dimension. */
    @Data
    @Builder
    public static class DimensionSeparation {
        private String dimension;
        private Double winnerMean;
        private Double controlMean;
        private Double gap;              // winnerMean - controlMean
        private int winnerCount;
        private int controlCount;
        /** Sample standard deviation; null below two values, never zero by default. */
        private Double winnerSd;
        private Double controlSd;
        private Double winnerMedian;
        private Double controlMedian;
        /**
         * The largest change in {@code gap} from leaving out any one case, either side. A gap
         * of +12 with a shift of 20 rests on one stock. Null when no case can be dropped
         * while leaving both sides measured.
         */
        private Double leaveOneOutMaxShift;
        private String reading;

        static DimensionSeparation of(String dim, List<Integer> win, List<Integer> ctl) {
            Double wm = mean(win);
            Double cm = mean(ctl);
            Double gap = (wm != null && cm != null) ? wm - cm : null;
            String reading;
            if (win.size() < 3 || ctl.size() < 3) {
                reading = "TOO_FEW_CASES";
            } else if (gap == null) {
                reading = "NOT_MEASURED";
            } else if (gap >= 10) {
                reading = "SEPARATED_WINNERS";
            } else if (gap <= -10) {
                reading = "FAVOURED_CONTROLS";
            } else {
                reading = "BLIND";           // could not tell the two groups apart
            }
            return DimensionSeparation.builder()
                    .dimension(dim).winnerMean(wm).controlMean(cm).gap(gap)
                    .winnerCount(win.size()).controlCount(ctl.size())
                    .winnerSd(sd(win)).controlSd(sd(ctl))
                    .winnerMedian(median(win)).controlMedian(median(ctl))
                    .leaveOneOutMaxShift(gap == null ? null : leaveOneOutMaxShift(win, ctl, gap))
                    .reading(reading)
                    .build();
        }

        private static Double sd(List<Integer> xs) {
            if (xs == null || xs.size() < 2) return null;
            double m = mean(xs);
            double ss = 0;
            for (int x : xs) ss += (x - m) * (x - m);
            return Math.sqrt(ss / (xs.size() - 1));
        }

        private static Double median(List<Integer> xs) {
            if (xs == null || xs.isEmpty()) return null;
            List<Integer> sorted = new ArrayList<>(xs);
            Collections.sort(sorted);
            int n = sorted.size();
            return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
        }

        private static Double leaveOneOutMaxShift(List<Integer> win, List<Integer> ctl, double gap) {
            Double max = null;
            double wm = mean(win);
            double cm = mean(ctl);
            if (win.size() >= 2) {
                for (int i = 0; i < win.size(); i++) {
                    List<Integer> rest = new ArrayList<>(win);
                    rest.remove(i);
                    double shift = Math.abs((mean(rest) - cm) - gap);
                    if (max == null || shift > max) max = shift;
                }
            }
            if (ctl.size() >= 2) {
                for (int i = 0; i < ctl.size(); i++) {
                    List<Integer> rest = new ArrayList<>(ctl);
                    rest.remove(i);
                    double shift = Math.abs((wm - mean(rest)) - gap);
                    if (max == null || shift > max) max = shift;
                }
            }
            return max;
        }

        private static Double mean(List<Integer> xs) {
            if (xs == null || xs.isEmpty()) return null;
            return xs.stream().mapToInt(Integer::intValue).average().orElse(0);
        }
    }

    @Data
    @Builder
    public static class RetroBacktestResult {
        private int casesRequested;
        private int casesScored;
        private int winnersRequested;
        private int winnersScored;
        private int controlsRequested;
        private int controlsScored;
        /** Human-readable skip lines, kept for existing readers. */
        private List<String> skipped;
        /** The same skips, structured, with the group each case belonged to (B-050). */
        private List<RetroSkip> skipDetails;
        private int minHistoryCandles;
        private String listingRule;
        private List<RetroScore> scores;
        private Map<String, DimensionSeparation> separation;
        private List<String> testedDimensions;
        private List<String> untestedDimensions;
        private String caveat;
    }
}
