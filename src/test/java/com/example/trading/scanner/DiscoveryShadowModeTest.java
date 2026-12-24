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

    // ---------------------------------------------------------------------------------------------

    private static TargetHitAlertService alertService(RecommendationRepository recs, boolean actionable) {
        DiscoveryConfig config = new DiscoveryConfig();
        config.setActionable(actionable);
        HoldingsRepository holdings = mock(HoldingsRepository.class);
        when(holdings.findActive()).thenReturn(List.of());
        return new TargetHitAlertService(recs, holdings, mock(TargetHitEventRepository.class),
                mock(MarketDataService.class), mock(EmailNotificationService.class),
                mock(EmailTemplateService.class), mock(MarketHoursService.class), config);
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
