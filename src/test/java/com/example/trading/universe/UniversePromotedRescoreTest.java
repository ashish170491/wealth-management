package com.example.trading.universe;

import com.example.trading.multibagger.MultibaggerScore;
import com.example.trading.multibagger.MultibaggerScreenerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B-055: in observation mode promoted symbols are not in the screening universe, so nothing
 * ever re-scored them. The Saturday run now evaluates them itself - evaluate, never publish
 * (B-035) - so the cap and the eight-weak-runs retirement rule work on current numbers.
 */
class UniversePromotedRescoreTest {

    private DynamicUniverseRepository repository;
    private MultibaggerScreenerService screener;
    private UniverseConfig config;
    private UniverseExpansionService service;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void setUp() {
        repository = mock(DynamicUniverseRepository.class);
        screener = mock(MultibaggerScreenerService.class);
        config = new UniverseConfig();
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service = new UniverseExpansionService(null, null, screener, null, repository, config, null);
    }

    private static DynamicUniverseEntity promoted(String symbol, Integer composite, LocalDate screened,
                                                  int weakRuns) {
        return DynamicUniverseEntity.builder().symbol(symbol).status("PROMOTED").active(true)
                .lastCompositeScore(composite).lastScreenedDate(screened).promotedDate(screened)
                .consecutiveWeakRuns(weakRuns).build();
    }

    private void scores(String symbol, int composite) {
        when(screener.evaluateSingleStock(symbol)).thenReturn(
                MultibaggerScore.builder().symbol(symbol).compositeScore(composite).build());
    }

    private Instant later() {
        return Instant.now().plusSeconds(3600);
    }

    @Test
    @DisplayName("Only promoted rows missing from this run are re-scored, by evaluation, never by publishing")
    void rescoresOnlyTheMissingAndNeverPublishes() {
        var inRun = promoted("NSE:INRUN", 90, today.minusDays(7), 0);
        var missing = promoted("NSE:MISSING", 98, today.minusDays(122), 0);
        when(repository.findPromoted()).thenReturn(new ArrayList<>(List.of(inRun, missing)));
        scores("NSE:MISSING", 52);

        Map<String, Integer> out = service.rescorePromotedMissingFrom(Set.of("NSE:INRUN"), later());

        assertThat(out).containsExactly(Map.entry("NSE:MISSING", 52));
        assertThat(missing.getLastCompositeScore()).isEqualTo(52);
        assertThat(missing.getLastScreenedDate()).isEqualTo(today);
        verify(screener, never()).evaluateSingleStock("NSE:INRUN");
        verify(screener, never()).screenSingleStock(anyString());
    }

    @Test
    @DisplayName("A failed evaluation leaves the old score in place and is not reported as a score")
    void failedEvaluationIsNotAScore() {
        var a = promoted("NSE:A", 95, today.minusDays(60), 0);
        when(repository.findPromoted()).thenReturn(new ArrayList<>(List.of(a)));
        when(screener.evaluateSingleStock("NSE:A")).thenReturn(null);

        Map<String, Integer> out = service.rescorePromotedMissingFrom(Set.of(), later());

        assertThat(out).isEmpty();
        assertThat(a.getLastCompositeScore()).isEqualTo(95);
        assertThat(a.getLastScreenedDate()).isEqualTo(today.minusDays(60));
    }

    @Test
    @DisplayName("Past the deadline nothing more is evaluated, and the oldest scores go first")
    void deadlineAndOrdering() {
        var newer = promoted("NSE:NEWER", 90, today.minusDays(10), 0);
        var oldest = promoted("NSE:OLDEST", 90, today.minusDays(120), 0);
        when(repository.findPromoted()).thenReturn(new ArrayList<>(List.of(newer, oldest)));
        scores("NSE:NEWER", 60);
        scores("NSE:OLDEST", 61);

        assertThat(service.rescorePromotedMissingFrom(Set.of(), Instant.now().minusSeconds(1))).isEmpty();
        verify(screener, never()).evaluateSingleStock(anyString());

        service.rescorePromotedMissingFrom(Set.of(), later());
        var order = inOrder(screener);
        order.verify(screener).evaluateSingleStock("NSE:OLDEST");
        order.verify(screener).evaluateSingleStock("NSE:NEWER");
    }

    @Test
    @DisplayName("Re-scored composites drive the eight-weak-runs retirement in observation mode")
    void rescoreFeedsRetirement() {
        assertThat(config.isEnabled()).isFalse();
        var weak = promoted("NSE:WEAK", 97, today.minusDays(120), config.getRetirementConsecutiveRuns() - 1);
        when(repository.findPromoted()).thenReturn(new ArrayList<>(List.of(weak)));
        scores("NSE:WEAK", config.getRetirementComposite() - 5);

        Map<String, Integer> rescored = service.rescorePromotedMissingFrom(Set.of(), later());
        service.retireWeakSymbols(rescored);

        assertThat(weak.getStatus()).isEqualTo("RETIRED");
        assertThat(weak.isActive()).isFalse();
    }
}
