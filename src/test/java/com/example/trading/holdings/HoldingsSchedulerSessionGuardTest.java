package com.example.trading.holdings;

import com.example.trading.broker.kite.TokenManagementService;
import com.example.trading.jobs.JobRunTestSupport;
import com.example.trading.portfolio.core.CoreClassificationService;
import com.example.trading.portfolio.core.CoreOverlayService;
import com.example.trading.scheduler.MarketHoursService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * B-218: with no Kite session the holdings jobs skip and say why, instead of running. The report
 * matters most: on 28 and 29 Dec 2026 it ran on a dead session, sent an email with 24 Dec prices,
 * and wrote that day's holdings-history snapshot from them.
 */
class HoldingsSchedulerSessionGuardTest {

    private static final String NO_SESSION =
            "No Kite session: the last login, at 29 Dec 09:02, failed (Auth flow failed with status 400 BAD_REQUEST: Invalid `api_key`.).";

    private HoldingsAnalysisService analysis;
    private HoldingsReportService report;
    private TokenManagementService tokens;
    private HoldingsScheduler scheduler;

    @BeforeEach
    void setUp() {
        analysis = mock(HoldingsAnalysisService.class);
        report = mock(HoldingsReportService.class);
        tokens = mock(TokenManagementService.class);
        MarketHoursService hours = mock(MarketHoursService.class);
        when(hours.isMarketOpen()).thenReturn(true);
        when(hours.getMarketZone()).thenReturn(ZoneId.of("Asia/Kolkata"));
        scheduler = new HoldingsScheduler(analysis, report, hours, mock(CoreClassificationService.class),
                mock(CoreOverlayService.class), tokens);
        ReflectionTestUtils.setField(scheduler, "schedulerEnabled", true);
    }

    @AfterEach
    void tearDown() {
        JobRunTestSupport.endRun();
    }

    @Test
    @DisplayName("No session: the 15:18 report sends nothing and writes no snapshot, and the run names the login failure")
    void reportSkipsWithoutASession() {
        when(tokens.sessionProblem()).thenReturn(NO_SESSION);
        JobRunTestSupport.beginRun("HoldingsScheduler.sendHoldingsReport");

        scheduler.sendHoldingsReport();

        verifyNoInteractions(analysis, report);
        assertThat(JobRunTestSupport.skipReason()).contains("Invalid `api_key`");
    }

    @Test
    @DisplayName("No session: the sync and the hourly price refresh do not call the broker either")
    void syncAndRefreshSkip() {
        when(tokens.sessionProblem()).thenReturn(NO_SESSION);

        JobRunTestSupport.beginRun("HoldingsScheduler.syncHoldingsFromBroker");
        scheduler.syncHoldingsFromBroker();
        assertThat(JobRunTestSupport.skipReason()).startsWith("No Kite session");
        JobRunTestSupport.endRun();

        JobRunTestSupport.beginRun("HoldingsScheduler.refreshHoldingsPrices");
        scheduler.refreshHoldingsPrices();
        assertThat(JobRunTestSupport.skipReason()).startsWith("No Kite session");

        verify(analysis, never()).syncHoldingsFromBroker();
    }

    @Test
    @DisplayName("With a session the sync runs and nothing is skipped")
    void sessionLiveRuns() {
        when(tokens.sessionProblem()).thenReturn(null);
        JobRunTestSupport.beginRun("HoldingsScheduler.syncHoldingsFromBroker");

        scheduler.syncHoldingsFromBroker();

        verify(analysis).syncHoldingsFromBroker();
        assertThat(JobRunTestSupport.skipReason()).isNull();
    }

    @Test
    @DisplayName("Outside market hours the window guard answers first and no login is attempted")
    void windowGuardComesFirst() {
        MarketHoursService closed = mock(MarketHoursService.class);
        when(closed.isMarketOpen()).thenReturn(false);
        HoldingsScheduler s = new HoldingsScheduler(analysis, report, closed,
                mock(CoreClassificationService.class), mock(CoreOverlayService.class), tokens);
        ReflectionTestUtils.setField(s, "schedulerEnabled", true);

        s.syncHoldingsFromBroker();

        verifyNoInteractions(tokens, analysis);
    }
}
