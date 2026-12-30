package com.example.trading.multibagger;

import com.example.trading.broker.kite.TokenManagementService;
import com.example.trading.jobs.JobRunTestSupport;
import com.example.trading.scheduler.MarketHoursService;
import com.example.trading.universe.UniverseExpansionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B-032's missing verification (B-052 item 6). Saturday has no token refresh cron, so the
 * only login is the one at startup. If it failed, the 08:00 weekly screening must not run:
 * a run on a dead token persists a full screening of garbage that looks completed, and the
 * retirement pass would then age the promoted set against it.
 */
class MultibaggerSchedulerTokenGuardTest {

    private MultibaggerScreenerService screener;
    private MarketHoursService marketHours;
    private TokenManagementService tokens;
    private UniverseExpansionService universe;
    private MultibaggerScheduler scheduler;

    @BeforeEach
    void setUp() {
        screener = mock(MultibaggerScreenerService.class);
        marketHours = mock(MarketHoursService.class);
        tokens = mock(TokenManagementService.class);
        universe = mock(UniverseExpansionService.class);
        MultibaggerConfig config = new MultibaggerConfig();
        config.setEnabled(true);
        when(marketHours.isSaturdayScreeningWindow()).thenReturn(true);
        scheduler = new MultibaggerScheduler(screener, mock(MultibaggerReportService.class),
                config, marketHours, tokens, universe, new com.example.trading.universe.UniverseConfig());
        JobRunTestSupport.beginRun("MultibaggerScheduler.weeklyFullScreening");
    }

    @AfterEach
    void tearDown() {
        JobRunTestSupport.endRun();
    }

    @Test
    @DisplayName("No token inside the Saturday window: nothing is screened, nothing retires, and the run says why")
    void noTokenAbortsAndNamesTheReason() {
        when(tokens.sessionProblem()).thenReturn("No Kite session: the last login, at 26 Dec 07:52, failed (Invalid `api_key`.).");

        scheduler.weeklyFullScreening();

        verify(screener, never()).runFullScreening();
        verify(universe, never()).retireWeakSymbols(anyMap());
        verify(universe, never()).rescorePromotedMissingFrom(any(), any());
        verify(universe, never()).runCoarseScan();
        // Without the skip the jobs page reads this return as a two-millisecond success.
        assertThat(JobRunTestSupport.skipReason())
                .isNotNull()
                .containsIgnoringCase("token");
    }

    @Test
    @DisplayName("With a token the screening and the retirement pass both run, and nothing is skipped")
    void validTokenRunsScreeningAndRetirement() {
        when(tokens.sessionProblem()).thenReturn(null);   // a session is live
        MultibaggerScore s = MultibaggerScore.builder().symbol("NSE:ABC").compositeScore(70).build();
        when(screener.getLatestScores()).thenReturn(List.of(s));
        // In observation mode a promoted symbol is not in the run, so it is re-scored here.
        when(universe.rescorePromotedMissingFrom(any(), any())).thenReturn(java.util.Map.of("NSE:PROMO", 41));

        scheduler.weeklyFullScreening();

        verify(screener).runFullScreening();
        verify(universe).rescorePromotedMissingFrom(org.mockito.ArgumentMatchers.eq(java.util.Set.of("NSE:ABC")), any());
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<java.util.Map<String, Integer>> fed =
                org.mockito.ArgumentCaptor.forClass(java.util.Map.class);
        verify(universe).retireWeakSymbols(fed.capture());
        // B-055: retirement sees both the run's scores and the re-scored promoted rows.
        assertThat(fed.getValue()).containsEntry("NSE:ABC", 70).containsEntry("NSE:PROMO", 41);
        assertThat(JobRunTestSupport.skipReason()).isNull();
    }
}
