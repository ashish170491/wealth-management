package com.example.trading.fiidii;

import com.example.trading.fiidii.FiiDiiDTO.DailyActivity;
import com.example.trading.fiidii.FiiDiiDTO.FiiDiiReport;
import com.example.trading.fiidii.FiiDiiDTO.HistoricalTrend;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * B-192: when NSE did not answer, this app invented FII/DII figures with a random number generator
 * and emailed them as "Data Source: NSE India". Not available must now read as not available.
 */
class FiiDiiAvailabilityTest {

    private static final LocalDate MON_14_DEC = LocalDate.of(2026, 12, 14);

    /** Verbatim from NSE on 15 Dec 2026. */
    private static final String LIVE = "[{\"buyValue\":\"14303.37\",\"category\":\"DII\",\"date\":\"14-Dec-2026\","
            + "\"netValue\":\"812.33\",\"sellValue\":\"13491.04\"},{\"buyValue\":\"15806.22\",\"category\":\"FII/FPI\","
            + "\"date\":\"14-Dec-2026\",\"netValue\":\"1741.99\",\"sellValue\":\"14064.23\"}]";

    private final FiiDiiConfig config = new FiiDiiConfig();

    /** A data service whose NSE answers with this body; null means NSE could not be read. */
    private FiiDiiDataService nseAnswers(String body, int[] calls) {
        return new FiiDiiDataService(config, new ObjectMapper()) {
            @Override
            DailyActivity fetchLatestPublished() {
                calls[0]++;
                return body == null ? null : parseDailyActivity(body);
            }
        };
    }

    private FiiDiiDataService nseAnswers(String body) {
        return nseAnswers(body, new int[1]);
    }

    private static DailyActivity day(LocalDate date, double fiiNet, double diiNet) {
        return DailyActivity.builder().date(date)
                .fiiBuyValue(10000 + fiiNet).fiiSellValue(10000).fiiNetValue(fiiNet)
                .diiBuyValue(10000 + diiNet).diiSellValue(10000).diiNetValue(diiNet).build();
    }

    @Test
    @DisplayName("NSE unreachable gives no figure at all, not an estimate")
    void unreachableIsNull() {
        assertThat(nseAnswers(null).fetchDailyActivity(MON_14_DEC)).isNull();
        // The old code had "known" figures for January 2026, one of them commented "estimated".
        assertThat(nseAnswers(null).fetchDailyActivity(LocalDate.of(2026, 1, 27))).isNull();
    }

    @Test
    @DisplayName("The real figures for 14 Dec 2026 are read as NSE published them")
    void liveResponse() {
        DailyActivity a = nseAnswers(LIVE).fetchDailyActivity(MON_14_DEC);
        assertThat(a.getFiiNetValue()).isCloseTo(1741.99, within(0.01));
        assertThat(a.getDiiNetValue()).isCloseTo(812.33, within(0.01));
        assertThat(a.getDate()).isEqualTo(MON_14_DEC);
    }

    @Test
    @DisplayName("NSE's latest day is never filed under another date")
    void latestDayIsNotAnotherDay() {
        assertThat(nseAnswers(LIVE).fetchDailyActivity(LocalDate.of(2026, 12, 11))).isNull();
    }

    @Test
    @DisplayName("One published day is one day of history, however many were asked for")
    void oneDayIsNotFive() {
        int[] calls = new int[1];
        FiiDiiDataService s = nseAnswers(LIVE, calls);
        LocalDate newest = s.getPreviousTradingDay(LocalDate.now().minusDays(1));
        s.updateRealData(newest, 11000, 10000, 10000, 10500);
        assertThat(s.fetchHistoricalData(5)).extracting(DailyActivity::getDate).containsExactly(newest);
        assertThat(calls[0]).as("older days are not asked of a feed that cannot answer them").isZero();
    }

    @Test
    @DisplayName("A missing leg, a missing date or two dates is not a reading")
    void incompleteResponsesAreRefused() {
        FiiDiiDataService s = nseAnswers(null);
        String fii = "{\"category\":\"FII/FPI\",\"date\":\"14-Dec-2026\",\"buyValue\":\"100\",\"sellValue\":\"90\"}";
        assertThat(s.parseDailyActivity("[" + fii + "]")).as("no DII leg").isNull();
        assertThat(s.parseDailyActivity(LIVE.replace("14-Dec-2026", ""))).as("undated").isNull();
        assertThat(s.parseDailyActivity("[" + fii + ",{\"category\":\"DII\",\"date\":\"11-Dec-2026\","
                + "\"buyValue\":\"100\",\"sellValue\":\"90\"}]")).as("two dates").isNull();
        assertThat(s.parseDailyActivity("[]")).isNull();
    }

    @Test
    @DisplayName("A trend needs every day of its window; a full window still works")
    void trendNeedsEveryDay() {
        FiiDiiSectorAnalysisService analysis = new FiiDiiSectorAnalysisService(nseAnswers(null), config);
        List<DailyActivity> days = new ArrayList<>();
        for (int i = 0; i < 4; i++) days.add(day(MON_14_DEC.minusDays(i), -1000, 500));
        HistoricalTrend partial = analysis.analyzeHistoricalTrend(days, 5);
        assertThat(partial.getTotalFiiNet()).isNull();
        assertThat(partial.getFiiTrend()).isEqualTo("UNKNOWN");
        assertThat(partial.getDays()).isEqualTo(4);

        days.add(day(MON_14_DEC.minusDays(4), -1000, 500));
        HistoricalTrend full = analysis.analyzeHistoricalTrend(days, 5);
        assertThat(full.getTotalFiiNet()).isEqualTo(-5000.0);
        assertThat(full.getFiiTrend()).isEqualTo("DISTRIBUTING");
    }

    @Test
    @DisplayName("With no figures the email says so and draws no number, mood or advice")
    void theEmailSaysNotAvailable() {
        FiiDiiSectorAnalysisService analysis = new FiiDiiSectorAnalysisService(nseAnswers(null), config);
        FiiDiiReportService reports = new FiiDiiReportService(null, analysis, config, null, null);
        FiiDiiReport r = FiiDiiReport.builder().reportDate(MON_14_DEC.plusDays(1)).dataDate(MON_14_DEC)
                .sectorFlows(List.of()).significantDeals(List.of()).trendDirection("UNKNOWN").build();
        r.setAlerts(analysis.generateAlerts(null, null));
        r.setTradingInsights(analysis.generateTradingInsights(r));

        assertThat(r.getAlerts()).isEmpty();
        assertThat(r.getTradingInsights()).isEmpty();
        assertThat(reports.buildEmailSubject(r)).contains("not available").doesNotContain("₹");
        assertThat(reports.buildEmailBody(r)).contains("Not available.", "No estimate is shown", "0 of 5 days on record")
                .doesNotContain("Market Sentiment", "Daily Summary", "5-Day Net Flow");
    }

    @Test
    @DisplayName("With figures but no trend the email shows the day and withholds the trend")
    void theEmailShowsTheDayWithoutATrend() {
        FiiDiiReportService reports = new FiiDiiReportService(null, null, config, null, null);
        FiiDiiReport r = FiiDiiReport.builder().reportDate(MON_14_DEC.plusDays(1)).dataDate(MON_14_DEC)
                .dailyActivity(nseAnswers(LIVE).fetchDailyActivity(MON_14_DEC)).trendDaysOnRecord(1).build();
        assertThat(reports.buildEmailSubject(r)).contains("FII: +₹1742 Cr", "DII: +₹812 Cr");
        assertThat(reports.buildEmailBody(r)).contains("Daily Summary", "15,806.22", "1 of 5 days on record")
                .doesNotContain("5-Day Net Flow");

        r.setFii5DayNetFlow(-5000.0);
        r.setDii5DayNetFlow(2500.0);
        r.setTrendDirection("DISTRIBUTING");
        assertThat(reports.buildEmailBody(r)).contains("5-Day Net Flow", "-5000", "DISTRIBUTING");
    }
}
