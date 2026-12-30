package com.example.trading.scanner;

import com.example.trading.jobs.JobRerun;
import com.example.trading.scheduler.MarketHoursService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduler for quantitative stock discovery scan.
 *
 * Schedule:
 * - Daily discovery scan: 10:00 AM IST weekdays (after market data is flowing)
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class QuantitativeDiscoveryScheduler {

    private final QuantitativeDiscoveryReportService reportService;

    private final MarketHoursService marketHoursService;
    private final com.example.trading.broker.kite.TokenManagementService tokenManagementService;

    /**
     * Run quantitative discovery scan at 10:00 AM IST.
     * NSE data and market prices are available by this time.
     */
    @Scheduled(cron = "0 0 10 * * MON-FRI", zone = "Asia/Kolkata")
    public void dailyDiscoveryScan() {
        if (!marketHoursService.isMarketOpen()) return; // SPEC §3.4: market-hours only.
        if (com.example.trading.jobs.JobRunContext.skipWhen(tokenManagementService.sessionProblem())) return; // B-218: no Kite session.
        runNow();
    }

    /** The work of {@link #dailyDiscoveryScan()} without its guard (SPEC 56.9). */
    @JobRerun("dailyDiscoveryScan")
    public void runNow() {
        log.info("Discovery Scheduler: Running daily quantitative scan...");
        try {
            reportService.runAndSendReport();
            // The report service's own line says whether anything was emailed (B-201).
            log.info("Discovery Scheduler: Daily scan complete");
        } catch (Exception e) {
            log.error("Discovery Scheduler: Daily scan failed: {}", e.getMessage(), e);
        }
    }
}
