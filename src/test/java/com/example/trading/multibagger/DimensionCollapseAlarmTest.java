package com.example.trading.multibagger;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.trading.learning.ScreeningCoverageService;
import com.example.trading.persistence.ScreeningCoverageRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * B-045: a collapsed spread is an ERROR only for a signal that carries weight in the composite.
 *
 * <p>A zero-weight shadow signal or lens (Insider Pulse, Under-Discovery, Capex, earnings
 * consistency, weekly/monthly RSI) that stops separating stocks is worth a WARN: its IC and
 * shadow record for the run are uninformative, but today's ranking is untouched. Logging it as
 * an ERROR claims a composite impact that does not exist, and turns a clean 14:00 screening into
 * COMPLETED_WITH_ERRORS on the jobs page (Gotcha 152b) - which is how an alarm gets ignored.
 *
 * <p>The other half: no weighted dimension may ever be downgraded to WARN. The case that started
 * this tripwire (Institutional Interest at a constant 40 for three months) must stay loud.
 *
 * <p>These tests read the log output of the live tripwire ({@code logDimensionVariance}) and of
 * the persisted coverage summary, because the log level is the behaviour under test.
 */
class DimensionCollapseAlarmTest {

    private static final List<String> WEIGHTED = List.of(
            "TechnicalMomentum", "VolumeAccumulation", "RelativeStrength", "PriceStructure",
            "Valuation", "InstitutionalInterest", "FinancialQuality");

    private MultibaggerScreenerService screener;
    private ListAppender<ILoggingEvent> screenerLog;
    private ListAppender<ILoggingEvent> coverageLog;

    @BeforeEach
    void setUp() {
        screener = new MultibaggerScreenerService(
                null, null, null, null, null, null, null, null, null, null, new MultibaggerConfig(),
                null, null, null, null, null, null, null, null, null, null, null, null, null);
        screenerLog = attach(MultibaggerScreenerService.class);
        coverageLog = attach(ScreeningCoverageService.class);
    }

    @AfterEach
    void tearDown() {
        detach(MultibaggerScreenerService.class, screenerLog);
        detach(ScreeningCoverageService.class, coverageLog);
    }

    private static ListAppender<ILoggingEvent> attach(Class<?> c) {
        ListAppender<ILoggingEvent> a = new ListAppender<>();
        a.start();
        ((Logger) LoggerFactory.getLogger(c)).addAppender(a);
        return a;
    }

    private static void detach(Class<?> c, ListAppender<ILoggingEvent> a) {
        ((Logger) LoggerFactory.getLogger(c)).detachAppender(a);
    }

    /**
     * Twenty stocks with every 0-100 signal well spread, then one signal pinned to a constant.
     * Signals the customiser does not touch are spread too, so only the pinned one collapses.
     */
    private static List<MultibaggerScore> universe(BiConsumer<MultibaggerScore, Integer> pin) {
        List<MultibaggerScore> out = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            int v = 5 + i * 4;   // 5..81, sd ~23
            MultibaggerScore s = MultibaggerScore.builder()
                    .symbol("NSE:S" + i)
                    .technicalMomentumScore(v).volumeAccumulationScore(v)
                    .relativeStrengthScore(v).priceStructureScore(v)
                    .valuationScore(v).institutionalInterestScore(v).financialQualityScore(v)
                    .underDiscoveryScore(v).insiderPulseScore(v).capexScore(v)
                    .earningsConsistencyScore(v)
                    .weeklyRsi((double) v).monthlyRsi((double) v)
                    .compositeScore(v)
                    .build();
            pin.accept(s, i);
            out.add(s);
        }
        return out;
    }

    private static List<ILoggingEvent> at(ListAppender<ILoggingEvent> a, Level level, String signal) {
        return a.list.stream()
                .filter(e -> e.getLevel() == level)
                .filter(e -> e.getFormattedMessage().contains(signal))
                .toList();
    }

    @Test
    @DisplayName("A collapsed zero-weight signal (Insider Pulse) is a WARN that says the composite is unaffected")
    void zeroWeightCollapseIsWarn() {
        screener.logDimensionVariance(universe((s, i) -> s.setInsiderPulseScore(50)));

        assertThat(at(screenerLog, Level.ERROR, "InsiderPulse")).isEmpty();
        List<ILoggingEvent> warns = at(screenerLog, Level.WARN, "InsiderPulse");
        assertThat(warns).hasSize(1);
        String msg = warns.get(0).getFormattedMessage();
        assertThat(msg).contains("no weight").contains("unaffected");
        assertThat(msg).doesNotContain("contributing no information to the composite");
    }

    @Test
    @DisplayName("A collapsed weighted dimension (Financial Quality) is an ERROR")
    void weightedCollapseIsError() {
        screener.logDimensionVariance(universe((s, i) -> s.setFinancialQualityScore(40)));

        assertThat(at(screenerLog, Level.ERROR, "FinancialQuality")).hasSize(1);
        assertThat(at(screenerLog, Level.WARN, "FinancialQuality")).isEmpty();
    }

    @Test
    @DisplayName("No weighted dimension is ever downgraded to WARN")
    void everyWeightedDimensionStaysError() {
        List<BiConsumer<MultibaggerScore, Integer>> pins = List.of(
                (s, i) -> s.setTechnicalMomentumScore(40),
                (s, i) -> s.setVolumeAccumulationScore(40),
                (s, i) -> s.setRelativeStrengthScore(40),
                (s, i) -> s.setPriceStructureScore(40),
                (s, i) -> s.setValuationScore(40),
                (s, i) -> s.setInstitutionalInterestScore(40),
                (s, i) -> s.setFinancialQualityScore(40));
        for (int k = 0; k < WEIGHTED.size(); k++) {
            screenerLog.list.clear();
            screener.logDimensionVariance(universe(pins.get(k)));
            String name = WEIGHTED.get(k);
            assertThat(at(screenerLog, Level.ERROR, "'" + name + "'"))
                    .as("%s collapsed must raise an ERROR", name).hasSize(1);
            assertThat(at(screenerLog, Level.WARN, "'" + name + "'"))
                    .as("%s must never be a WARN", name).isEmpty();
        }
    }

    @Test
    @DisplayName("The live tripwire checks Capex too - it had dropped out of the hand-kept list")
    void capexIsChecked() {
        screener.logDimensionVariance(universe((s, i) -> s.setCapexScore(50)));

        assertThat(at(screenerLog, Level.WARN, "CapexScore")).hasSize(1);
        assertThat(at(screenerLog, Level.ERROR, "CapexScore")).isEmpty();
    }

    @Test
    @DisplayName("The coverage summary never raises an ERROR for a zero-weight collapse")
    void coverageSummaryDoesNotErrorOnShadowSignal() {
        ScreeningCoverageService svc = new ScreeningCoverageService(mock(ScreeningCoverageRepository.class));
        svc.capture(LocalDate.of(2026, 12, 24), "v", 20, 0, 0,
                universe((s, i) -> s.setEarningsConsistencyScore(70)));

        assertThat(coverageLog.list.stream().filter(e -> e.getLevel() == Level.ERROR)).isEmpty();
    }

    @Test
    @DisplayName("A healthy run raises nothing at all")
    void healthyRunIsQuiet() {
        screener.logDimensionVariance(universe((s, i) -> { }));

        assertThat(screenerLog.list.stream()
                .filter(e -> e.getLevel() == Level.ERROR || e.getLevel() == Level.WARN)).isEmpty();
    }
}
