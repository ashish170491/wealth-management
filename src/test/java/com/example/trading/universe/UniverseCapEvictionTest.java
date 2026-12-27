package com.example.trading.universe;

import com.example.trading.multibagger.MultibaggerScore;
import com.example.trading.multibagger.MultibaggerScreenerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B-055: the 100-symbol cap must rank promoted rows only on composites recent enough to compare.
 *
 * <p>Driven through {@code processQueue()}, the real caller: a queued symbol is deep-scored
 * today, promoted, and the cap is then enforced against the existing promoted set. Before the
 * fix the cap sorted on {@code lastCompositeScore} whatever its age and read a null as 0, so a
 * name promoted today at 70 lost its slot to one that scored 98 four months ago and has not been
 * looked at since - and was then locked out of rediscovery for six months.
 */
class UniverseCapEvictionTest {

    private DynamicUniverseRepository repository;
    private MultibaggerScreenerService screener;
    private UniverseExpansionService service;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void setUp() {
        repository = mock(DynamicUniverseRepository.class);
        screener = mock(MultibaggerScreenerService.class);
        UniverseConfig config = new UniverseConfig();
        config.setMaxActiveSymbols(1);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service = new UniverseExpansionService(null, null, screener, null, repository, config, null);
    }

    private static DynamicUniverseEntity promoted(String symbol, Integer composite, LocalDate screened) {
        return DynamicUniverseEntity.builder().symbol(symbol).status("PROMOTED").active(true)
                .lastCompositeScore(composite).lastScreenedDate(screened).promotedDate(screened)
                .build();
    }

    /** Queue one symbol that scores {@code composite} today, alongside the given promoted rows. */
    private DynamicUniverseEntity promoteToday(int composite, DynamicUniverseEntity... existing) {
        DynamicUniverseEntity fresh = DynamicUniverseEntity.builder()
                .symbol("NSE:FRESH").status("QUEUED").active(true).build();
        when(repository.findActiveByStatus("QUEUED")).thenReturn(List.of(fresh));
        when(screener.evaluateSingleStock("NSE:FRESH")).thenReturn(MultibaggerScore.builder()
                .symbol("NSE:FRESH").compositeScore(composite)
                .financialQualityVerdict("DECENT").liquidityTier("MODERATE").build());
        List<DynamicUniverseEntity> all = new ArrayList<>(List.of(existing));
        all.add(fresh);
        when(repository.findPromoted()).thenAnswer(inv -> new ArrayList<>(all));
        service.processQueue();
        return fresh;
    }

    @Test
    @DisplayName("A 70 scored today is never evicted on a 98 that is 122 days old: the cap waits instead")
    void staleScoreNeverDecidesAnEviction() {
        DynamicUniverseEntity old = promoted("NSE:OLD", 98, today.minusDays(122));

        DynamicUniverseEntity fresh = promoteToday(70, old);

        // Ranking on the stored numbers would evict FRESH (70 < 98). Neither row may go: the
        // old score says nothing about the stock today, so the weakest is not known.
        assertThat(fresh.getStatus()).isEqualTo("PROMOTED");
        assertThat(old.getStatus()).isEqualTo("PROMOTED");
        assertThat(old.isActive()).isTrue();
    }

    @Test
    @DisplayName("A null score is never evicted as if it were 0")
    void nullScoreIsNotZero() {
        DynamicUniverseEntity unscored = promoted("NSE:NOSCORE", null, today);

        DynamicUniverseEntity fresh = promoteToday(70, unscored);

        assertThat(unscored.getStatus()).isEqualTo("PROMOTED");
        assertThat(fresh.getStatus()).isEqualTo("PROMOTED");
    }

    @Test
    @DisplayName("When every row was scored recently, the cap still evicts the weakest")
    void recentScoresAreRanked() {
        // Re-scored two days ago on the Saturday pass: the 98 it was promoted at is gone.
        DynamicUniverseEntity faded = promoted("NSE:FADED", 40, today.minusDays(2));

        DynamicUniverseEntity fresh = promoteToday(70, faded);

        assertThat(faded.getStatus()).isEqualTo("RETIRED");
        assertThat(faded.isActive()).isFalse();
        assertThat(fresh.getStatus()).isEqualTo("PROMOTED");
    }
}
