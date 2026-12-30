package com.example.trading.scanner;

import com.example.trading.alerts.TargetHitAlertService;
import com.example.trading.persistence.HoldingsRepository;
import com.example.trading.marketdata.MarketDataService;
import com.example.trading.notification.EmailNotificationService;
import com.example.trading.notification.EmailTemplateService;
import com.example.trading.persistence.RecommendationEntity.Source;
import com.example.trading.persistence.RecommendationRepository;
import com.example.trading.persistence.TargetHitEventRepository;
import com.example.trading.scanner.QuantitativeDiscoveryService.DiscoveredOpportunity;
import com.example.trading.scanner.QuantitativeDiscoveryService.DiscoveryReport;
import com.example.trading.scheduler.MarketHoursService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import java.time.LocalDate;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The quantitative discovery picks are measured but not shown (B-201, SPEC 12.3 / 25.6), and a
 * deleted engine's picks are never alerted (B-202).
 *
 * <p>The property being pinned is the split between <b>measuring</b> and <b>showing</b>: the scan
 * must still run (that is where every pick is recorded for accuracy tracking) while nothing
 * reaches the investor. Suppressing the scan as well would stop the record that decides whether
 * the picks are ever shown again - the §25.6 precedent kept SECTOR_REVERSAL scanning for exactly
 * that reason.
 */
class DiscoveryShadowModeTest {

    @Test
    void picksAreNotShownByDefault() {
        assertThat(new DiscoveryConfig().isActionable()).isFalse();
    }

    @Test
    void applicationYmlStatesTheSwitchExplicitly() {
        // A @ConfigurationProperties default is overridden by the yml, so the yml must say false
        // too, or the Java default above pins nothing (the B-019 lesson).
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties props = yaml.getObject();
        assertThat(props).isNotNull();
        assertThat(props.getProperty("trading.discovery.actionable")).isEqualTo("false");
    }

    @Test
    void whenNotShownTheScanStillRunsButNothingIsEmailed() throws Exception {
        Fixture f = new Fixture(false);

        DiscoveryReport report = f.service.runAndSendReport();

        verify(f.discovery, times(1)).runDiscoveryScan();     // the picks are still recorded
        verify(f.email, never()).sendHtmlEmail(anyString(), anyString());
        assertThat(report.getOpportunities()).hasSize(1);    // the caller still sees what was recorded
        assertThat(f.service.isActionable()).isFalse();
    }

    @Test
    void whenShownTheReportIsEmailedAsBefore() throws Exception {
        Fixture f = new Fixture(true);

        f.service.runAndSendReport();

        verify(f.discovery, times(1)).runDiscoveryScan();
        verify(f.email, times(1)).sendHtmlEmail(anyString(), anyString());
    }

    @Test
    void targetHitAlertSkipsDiscoveryPicksWhileTheyAreNotShown() {
        RecommendationRepository recs = mock(RecommendationRepository.class);
        alertService(recs, false).scanAndAlert();

        verify(recs, never()).findBySourceOrderByIssuedDateDesc(Source.QUANT_DISCOVERY.name());
    }

    @Test
    void targetHitAlertScansDiscoveryPicksWhenTheyAreShown() {
        RecommendationRepository recs = mock(RecommendationRepository.class);
        alertService(recs, true).scanAndAlert();

        verify(recs, times(1)).findBySourceOrderByIssuedDateDesc(Source.QUANT_DISCOVERY.name());
    }

    @Test
    void aDeletedEngineIsNeverAlertedWhateverTheSwitchSays() {
        // SECTOR_REVERSAL was removed on 2026-09-03 (SPEC 39.2). Its rows stay for accuracy
        // tracking; announcing one as a "recommended pick" that hit its target would present a
        // deleted engine's output as advice until its picks aged past the 365-day lookback (B-202).
        for (boolean actionable : new boolean[]{false, true}) {
            RecommendationRepository recs = mock(RecommendationRepository.class);
            alertService(recs, actionable).scanAndAlert();
            verify(recs, never()).findBySourceOrderByIssuedDateDesc(Source.SECTOR_REVERSAL.name());
        }
    }

    // ------------------------------------------------- the stock page's pick history (B-201)

    private static com.example.trading.persistence.RecommendationEntity rec(Source source) {
        return com.example.trading.persistence.RecommendationEntity.builder()
                .source(source.name()).symbol("NSE:TESTCO").issuedDate(LocalDate.of(2026, 12, 21))
                .targetPrice(150.0).build();
    }

    private static List<com.example.trading.api.RecommendationAccuracyController.PickHistoryRow> history(boolean actionable,
                                                                                                         boolean includeMacro) {
        return com.example.trading.api.RecommendationAccuracyController.pickHistory(
                List.of(rec(Source.MULTIBAGGER), rec(Source.QUANT_DISCOVERY), rec(Source.SECTOR_REVERSAL),
                        rec(Source.MACRO_EVENT)),
                actionable, includeMacro);
    }

    @Test
    void stockPageMarksDiscoveryPicksAsMeasuredNotShownWhileOff() {
        var rows = history(false, false);
        assertThat(rows).extracting(r -> r.recommendation().getSource())
                .containsExactly("MULTIBAGGER", "QUANT_DISCOVERY", "SECTOR_REVERSAL"); // kept, not dropped
        assertThat(rows.get(0).shownToInvestor()).isTrue();
        assertThat(rows.get(0).status()).isNull();
        assertThat(rows.get(1).shownToInvestor()).isFalse();
        assertThat(rows.get(1).status()).isEqualTo("MEASURED_NOT_SHOWN");
        // Some of the deleted engine's picks were emailed and some were not: unknown, never "no".
        assertThat(rows.get(2).shownToInvestor()).isNull();
        assertThat(rows.get(2).status()).isEqualTo("ENGINE_REMOVED");
        assertThat(rows.get(2).note()).contains("2026-09-03");
    }

    @Test
    void aDiscoveryPickMadeWhileItWasStillEmailedIsNeverCalledUnshown() {
        // The switch went live at 17:05 on 2026-12-18, after that day's 10:00 email had gone out.
        var before = com.example.trading.persistence.RecommendationEntity.builder()
                .source(Source.QUANT_DISCOVERY.name()).symbol("NSE:TESTCO")
                .issuedDate(LocalDate.of(2026, 12, 18)).targetPrice(150.0).build();
        var after = com.example.trading.persistence.RecommendationEntity.builder()
                .source(Source.QUANT_DISCOVERY.name()).symbol("NSE:TESTCO")
                .issuedDate(LocalDate.of(2026, 12, 19)).targetPrice(150.0).build();
        var rows = com.example.trading.api.RecommendationAccuracyController.pickHistory(
                List.of(before, after), false, false);
        assertThat(rows.get(0).shownToInvestor()).isTrue();
        assertThat(rows.get(0).status()).isEqualTo("SWITCHED_OFF_SINCE");
        assertThat(rows.get(0).note()).doesNotContainIgnoringCase("not shown");
        assertThat(rows.get(1).shownToInvestor()).isFalse();
        assertThat(rows.get(1).status()).isEqualTo("MEASURED_NOT_SHOWN");
    }

    @Test
    void stockPageShowsDiscoveryPicksWhenTheSwitchIsOnButNeverTheDeletedEngine() {
        var rows = history(true, false);
        assertThat(rows.get(1).shownToInvestor()).isTrue();
        assertThat(rows.get(1).status()).isNull();
        assertThat(rows.get(2).status()).isEqualTo("ENGINE_REMOVED");
    }

    @Test
    void macroReadingsAppearOnlyWhenAskedForAndAreNeverPicks() {
        assertThat(history(false, true)).hasSize(4);
        assertThat(history(false, true).get(3).shownToInvestor()).isFalse();
    }

    @Test
    void pickHistoryKeepsTheEntityFieldsAtTheTopLevelOfTheJson() throws Exception {
        // page-stock.js reads r.issuedDate, r.source, r.targetPrice: the marker must sit beside
        // them, not wrap them, or every column on the stock page would read "not measured".
        String json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules()
                .writeValueAsString(history(false, false).get(1));
        com.fasterxml.jackson.databind.JsonNode node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
        assertThat(node.has("source")).isTrue();
        assertThat(node.has("issuedDate")).isTrue();
        assertThat(node.has("targetPrice")).isTrue();
        assertThat(node.has("recommendation")).isFalse();
        assertThat(node.get("shownToInvestor").asBoolean()).isFalse();
        assertThat(node.get("status").asText()).isEqualTo("MEASURED_NOT_SHOWN");
    }

    @Test
    void schedulerLogDoesNotClaimAReportWasSent() throws Exception {
        String src = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/com/example/trading/scanner/QuantitativeDiscoveryScheduler.java"));
        assertThat(src).doesNotContain("report sent");
    }

    // ---------------------------------------------------------------------------------------------

    private static TargetHitAlertService alertService(RecommendationRepository recs, boolean actionable) {
        DiscoveryConfig config = new DiscoveryConfig();
        config.setActionable(actionable);
        HoldingsRepository holdings = mock(HoldingsRepository.class);
        when(holdings.findActive()).thenReturn(List.of());
        return new TargetHitAlertService(recs, holdings, mock(TargetHitEventRepository.class),
                mock(MarketDataService.class), mock(EmailNotificationService.class),
                mock(EmailTemplateService.class), mock(MarketHoursService.class), config,
                mock(com.example.trading.broker.kite.TokenManagementService.class));
    }

    private static final class Fixture {
        final QuantitativeDiscoveryService discovery = mock(QuantitativeDiscoveryService.class);
        final EmailNotificationService email = mock(EmailNotificationService.class);
        final EmailTemplateService template = mock(EmailTemplateService.class);
        final QuantitativeDiscoveryReportService service;

        Fixture(boolean actionable) {
            DiscoveryConfig config = new DiscoveryConfig();
            config.setActionable(actionable);

            DiscoveredOpportunity opp = new DiscoveredOpportunity();
            opp.setSymbol("NSE:TESTCO");
            opp.setCurrentPrice(100.0);
            opp.setDiscoveryScore(72);

            DiscoveryReport report = new DiscoveryReport();
            report.setScanDate(LocalDate.of(2026, 12, 18));
            report.setTotalScanned(300);
            report.setTotalPassed(1);
            report.setOpportunities(List.of(opp));

            when(discovery.runDiscoveryScan()).thenReturn(report);
            when(template.buildEmailTemplate(anyString(), anyString(), anyString())).thenReturn("<html/>");
            service = new QuantitativeDiscoveryReportService(discovery, email, template, config);
        }
    }
}
