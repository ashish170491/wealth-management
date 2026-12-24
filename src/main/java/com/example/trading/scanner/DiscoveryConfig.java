package com.example.trading.scanner;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Settings for the quantitative discovery scan (SPEC.md §12.3, §25.6).
 *
 * <p>{@code actionable} decides whether the scan's picks are <b>shown</b>: the 10:00 email, the
 * email sent by {@code GET /api/research/discover/quantitative}, and the target-hit alert for
 * those picks. It does <b>not</b> decide whether the scan runs or whether its picks are recorded
 * with {@code RecommendationTracker}. Both continue either way, so the 30/90/180/365-day record
 * keeps building while nothing is shown (B-201).
 *
 * <p>It defaults to {@code false} because of the measured record on 2026-12-18: the picks
 * trailed the Nifty by <b>2.4 pp at 30 days (663 picks) and 6.3 pp at 90 days
 * (373)</b>, hit their stop-loss about 40% of the time against their target 15-26%, and the
 * score's IC was 0.007 and 0.023. The 180-day row reads positive, on 57 picks. That is the
 * §25.6 precedent exactly: when SECTOR_REVERSAL first read negative, its email was suppressed and
 * its scan kept running so that it went on being measured. The email also carries entry, stop and
 * target levels, which §19 has barred as a buy/sell signal engine since 2026-09-05.
 *
 * <p>Set it back to {@code true} only on the record: the measured 180- and 365-day rows, read
 * against their independent-period count, not their row count (Gotcha 92). A test fails if the
 * default moves ({@code DiscoveryShadowModeTest}).
 */
@Component
@ConfigurationProperties(prefix = "trading.discovery")
@Data
public class DiscoveryConfig {

    /** Show the scan's picks (email, target-hit alert). Off: measured, not shown. */
    private boolean actionable = false;
}
