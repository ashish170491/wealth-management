package com.example.trading.api;

import com.example.trading.intelligence.recommendation.RecommendationAccuracyReportService;
import com.example.trading.intelligence.recommendation.RecommendationAccuracyService;
import com.example.trading.intelligence.recommendation.RecommendationAccuracyService.SourceHorizonStats;
import com.example.trading.intelligence.recommendation.RecommendationOutcomeScheduler;
import com.example.trading.learning.ScreeningCoverageService;
import com.example.trading.persistence.RecommendationEntity;
import com.example.trading.persistence.RecommendationRepository;
import com.example.trading.persistence.ScreeningCoverageEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * REST endpoints for the recommendation accuracy tracker.
 * See SPEC.md §23.
 */
@RestController
@RequestMapping("/api/accuracy")
@Slf4j
@RequiredArgsConstructor
public class RecommendationAccuracyController {

    private final RecommendationAccuracyService accuracyService;
    private final RecommendationAccuracyReportService reportService;
    private final RecommendationOutcomeScheduler outcomeScheduler;
    private final RecommendationRepository recommendationRepository;
    private final com.example.trading.intelligence.recommendation.RetroBacktestService retroBacktestService;
    private final ScreeningCoverageService coverageService;
    private final com.example.trading.scanner.DiscoveryConfig discoveryConfig;

    @GetMapping("/summary")
    public List<SourceHorizonStats> summary() {
        return accuracyService.summarize();
    }

    /**
     * Macro-exposure readings scored as readings (SPEC 48.7): hit rate is "the reading was right",
     * mean return and excess are signed by verdict. Never part of the picks summary (B-162).
     */
    @GetMapping("/macro")
    public List<RecommendationAccuracyService.SourceHorizonStats> macro() {
        return accuracyService.macroReadings();
    }

    @GetMapping("/by-source/{source}")
    public List<SourceHorizonStats> bySource(@PathVariable String source) {
        RecommendationEntity.Source src = RecommendationEntity.Source.valueOf(source.toUpperCase());
        return List.of(
                accuracyService.computeFor(src, 30),
                accuracyService.computeFor(src, 90),
                accuracyService.computeFor(src, 180),
                accuracyService.computeFor(src, 365));
    }

    /**
     * Every pick this app has made for one stock.
     *
     * <p>MACRO_EVENT rows are excluded by default and that is deliberate. They are measurements,
     * not picks: a row saying "this business faced a headwind on 9 September" is a risk note filed
     * so it can be checked later, and listing it under "the app's picks for this stock" would turn
     * a note about the weather into a recommendation to own something. Pass
     * {@code includeMacro=true} to see them when auditing the accuracy record itself.
     *
     * <p>Every other row is kept - the history is the evidence (SPEC 25.1) - but each says whether
     * the investor was ever shown it (B-201, Gotcha 165). A deleted engine's rows and the discovery
     * picks recorded while {@code trading.discovery.actionable} is false are measured, not shown,
     * so the stock page must not list them as recommendations.
     */
    @GetMapping("/by-symbol/{symbol}")
    public List<PickHistoryRow> bySymbol(@PathVariable String symbol,
                                         @RequestParam(defaultValue = "false") boolean includeMacro) {
        return pickHistory(recommendationRepository.findBySymbolOrderByIssuedDateDesc(symbol),
                discoveryConfig.isActionable(), includeMacro);
    }

    /** What a stock-page row says about whether the investor was shown it. */
    public static final String STATUS_MEASURED_NOT_SHOWN = "MEASURED_NOT_SHOWN";
    public static final String STATUS_ENGINE_REMOVED = "ENGINE_REMOVED";
    /** A discovery pick made while the picks were still emailed: shown then, switched off since. */
    public static final String STATUS_SWITCHED_OFF_SINCE = "SWITCHED_OFF_SINCE";
    public static final String STATUS_READING = "READING";

    /**
     * The first issue date on which discovery picks were recorded but no longer emailed (B-201).
     * The switch was deployed at 17:05 on 2026-12-18, after that day's 10:00 email had already gone
     * out, so picks dated 2026-12-18 and earlier were shown. Saying "you were never shown this" of
     * an earlier pick would be false about something the investor actually received.
     */
    public static final LocalDate DISCOVERY_FIRST_UNSHOWN_DATE = LocalDate.of(2026, 12, 19);

    /**
     * One recorded row plus whether it reached the investor. The entity's own fields are
     * unwrapped, so the JSON keeps every field the page already reads ({@code r.issuedDate},
     * {@code r.source}, ...) and gains three beside them.
     *
     * @param shownToInvestor true when the pick reached the investor, false when it was recorded
     *                        only to be measured, null when this app cannot say (the deleted
     *                        sector engine was suppressed for its last days, so some of its rows
     *                        were emailed and some were not)
     * @param status null for a current, shown pick; otherwise why the row is not one
     */
    public record PickHistoryRow(
            @com.fasterxml.jackson.annotation.JsonUnwrapped RecommendationEntity recommendation,
            Boolean shownToInvestor,
            String status,
            String note) {
    }

    /** Package-free and static so the rule can be pinned without a Spring context (B-201). */
    public static List<PickHistoryRow> pickHistory(List<RecommendationEntity> all, boolean discoveryActionable,
                                                   boolean includeMacro) {
        return all.stream()
                .filter(r -> includeMacro || !RecommendationEntity.Source.MACRO_EVENT.name().equals(r.getSource()))
                .map(r -> markShown(r, discoveryActionable))
                .toList();
    }

    private static PickHistoryRow markShown(RecommendationEntity r, boolean discoveryActionable) {
        String source = r.getSource();
        if (RecommendationEntity.Source.SECTOR_REVERSAL.name().equals(source)) {
            return new PickHistoryRow(r, null, STATUS_ENGINE_REMOVED,
                    "The engine that made this pick was removed on 2026-09-03 after its picks did worse than "
                            + "the rest of the market. It is kept only so its record can be checked.");
        }
        if (RecommendationEntity.Source.QUANT_DISCOVERY.name().equals(source) && !discoveryActionable) {
            LocalDate issued = r.getIssuedDate();
            if (issued != null && issued.isBefore(DISCOVERY_FIRST_UNSHOWN_DATE)) {
                return new PickHistoryRow(r, true, STATUS_SWITCHED_OFF_SINCE,
                        "This pick was in the daily discovery email when it was made. Those picks were "
                                + "switched off on 2026-12-18 because they trailed the Nifty at 30 and 90 days; "
                                + "it is kept so their record can be checked.");
            }
            return new PickHistoryRow(r, false, STATUS_MEASURED_NOT_SHOWN,
                    "Recorded so its accuracy can be measured, but not shown to you: these picks trailed the "
                            + "Nifty at 30 and 90 days, so they are switched off until the record improves.");
        }
        if (RecommendationEntity.Source.MACRO_EVENT.name().equals(source)) {
            return new PickHistoryRow(r, false, STATUS_READING,
                    "A risk reading about the business, not a pick.");
        }
        return new PickHistoryRow(r, true, null, null);
    }

    /**
     * Per-dimension Information Coefficient for a scoring engine at the given horizon.
     * Fetches realized prices via Kite daily candles; reads each engine's sub-scores
     * from wherever they are persisted (multibagger_scores / sector_reversal_signals /
     * recommendation_dimensions). Independent of the recommendation_outcomes table so
     * numbers are usable as soon as enough picks have matured.
     *
     * Examples:
     *   GET /api/accuracy/dimension-ic?horizon=90
     *   GET /api/accuracy/dimension-ic?horizon=90&source=SECTOR_REVERSAL
     */
    @GetMapping("/dimension-ic")
    public List<RecommendationAccuracyService.DimensionIcStats> dimensionIc(
            @RequestParam(name = "horizon", defaultValue = "90") int horizonDays,
            @RequestParam(name = "source", defaultValue = "MULTIBAGGER") String source) {
        RecommendationEntity.Source src = RecommendationEntity.Source.valueOf(source.toUpperCase());
        log.info("API: Per-dimension IC requested for {} {}d horizon", src, horizonDays);
        return accuracyService.computeDimensionIC(src, horizonDays);
    }

    /**
     * Retrospective test of the technical dimensions against known 2018-2023 winners and
     * matched controls (SPEC §33). Manual only — no scheduler; it fetches years of daily
     * candles for ~40 symbols and is far too expensive for a page load (SPEC §27.4).
     *
     * <p>Deliberately NOT mounted under {@code /api/backtest}: that namespace belonged to
     * the intraday BacktestController deleted 2026-05-24, and reviving the path would
     * suggest the intraday engine is back. This is measurement, so it lives with the rest
     * of the measurement API.
     *
     * POST /api/accuracy/retro
     */
    @PostMapping("/retro")
    public com.example.trading.intelligence.recommendation.RetroBacktestService.RetroBacktestResult retro() {
        log.info("API: Retro-backtest requested");
        return retroBacktestService.run(null);
    }

    /**
     * Per-signal coverage for the most recent screening run that has rows (SPEC §38.2).
     *
     * <p>Answers the question an IC table cannot: was this signal weak, or was it simply
     * never measured on most of the universe? Reports MEASURED / NOT_APPLICABLE /
     * NOT_MEASURED separately — a bank with no ROCE is not a data gap, and neither count may
     * be folded into the other.
     *
     * <p>DB-only (one table, one date), so it is safe on a dashboard page load. Walks back to
     * the latest date that actually has rows rather than assuming today, which is empty until
     * the 14:00 screening (Gotcha 20).
     *
     * GET /api/accuracy/coverage
     * GET /api/accuracy/coverage?date=2026-08-29
     */
    @GetMapping("/coverage")
    public List<ScreeningCoverageEntity> coverage(
            @RequestParam(name = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return date != null ? coverageService.forDate(date) : coverageService.latest();
    }

    /**
     * One signal's coverage over time, oldest first — the view that shows a signal degrading
     * before its IC has enough data to say anything. DB-only.
     *
     * GET /api/accuracy/coverage/trend?signal=Valuation&days=90
     */
    @GetMapping("/coverage/trend")
    public List<ScreeningCoverageEntity> coverageTrend(
            @RequestParam(name = "signal") String signal,
            @RequestParam(name = "days", defaultValue = "90") int days) {
        return coverageService.trend(signal, days);
    }

    @PostMapping("/refresh-outcomes")
    public Map<String, String> refreshOutcomes() {
        outcomeScheduler.updateOutcomes();
        return Map.of("status", "ok");
    }

    @PostMapping("/report")
    public Map<String, String> sendReport() {
        try {
            reportService.sendReport();
            return Map.of("status", "sent");
        } catch (Exception e) {
            log.error("Accuracy report send failed", e);
            return Map.of("status", "error", "message", e.getMessage());
        }
    }
}
