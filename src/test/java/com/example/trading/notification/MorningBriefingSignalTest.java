package com.example.trading.notification;

import com.example.trading.ai.AiService;
import com.example.trading.fiidii.FiiDiiDataService;
import com.example.trading.holdings.HoldingsBuyTimingService;
import com.example.trading.holdings.HoldingsBuyTimingService.HoldingBuyTiming;
import com.example.trading.holdings.SignalReconciliation;
import com.example.trading.integrity.DataHealthChecks;
import com.example.trading.macro.MacroExposureService;
import com.example.trading.macro.MacroReportRenderer;
import com.example.trading.multibagger.MultibaggerReportService;
import com.example.trading.persistence.HoldingsEntity;
import com.example.trading.persistence.HoldingsRepository;
import com.example.trading.scheduler.MarketHoursService;
import com.example.trading.watchlist.BuyTimingVerdict;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B-069. The 09:30 briefing's "Holdings Near Key Levels" table printed the raw momentum signal,
 * so a holding the rest of the app shows as HOLD (its books carry a serious red flag) read STRONG_BUY
 * in the email.
 */
class MorningBriefingSignalTest {

    @Test
    @DisplayName("a stored STRONG_BUY on a holding with a HIGH forensic flag reads HOLD in the near-levels row")
    void nearLevelsRowShowsTheReconciledSignal() {
        HoldingsEntity h = new HoldingsEntity();
        h.setSymbol("NSE:FLAGGED");
        h.setQuantity(10);
        h.setCurrentPrice(100.0);
        h.setSupport1(99.5);          // within 2% of support, so the row is drawn
        h.setRecommendation("STRONG_BUY");

        HoldingsRepository holdings = mock(HoldingsRepository.class);
        when(holdings.findActive()).thenReturn(List.of(h));

        // The real rules: a HIGH forensic flag makes the buy-timing verdict AVOID, and AVOID vetoes a buy.
        BuyTimingVerdict.Result verdict = BuyTimingVerdict.evaluate(new BuyTimingVerdict.Input(
                80, "STRONG_BUY", null, 55.0, 100.0, 98.0, "BULLISH", null, null,
                "CASH_CONVERSION:HIGH", "DECENT", null, null, 5.0), BuyTimingVerdict.Thresholds.defaults());
        assertThat(verdict.verdict().name()).isEqualTo("AVOID");
        SignalReconciliation.Result shown = SignalReconciliation.reconcile("STRONG_BUY", verdict.verdict().name(), verdict.reason());
        HoldingsBuyTimingService timing = mock(HoldingsBuyTimingService.class);
        when(timing.buildAll()).thenReturn(Map.of("NSE:FLAGGED", new HoldingBuyTiming("NSE:FLAGGED",
                verdict.verdict().name(), verdict.reason(), HoldingsBuyTimingService.Source.HOLDING, 80,
                "NSE:FLAGGED", null, List.of(), shown.displaySignal(), shown.note())));

        MorningBriefingService service = new MorningBriefingService(
                mock(FiiDiiDataService.class), holdings, mock(EmailNotificationService.class),
                new EmailTemplateService(), mock(MultibaggerReportService.class), mock(AiService.class),
                mock(MarketHoursService.class), mock(MacroExposureService.class), mock(MacroReportRenderer.class),
                mock(DataHealthChecks.class), timing);

        String html = service.buildBriefingHtml();
        int start = html.indexOf("Holdings Near Key Levels");
        assertThat(start).isPositive();
        String section = html.substring(start);
        assertThat(section).contains("NSE:FLAGGED").contains("HOLD").doesNotContain("STRONG_BUY");
        assertThat(h.getRecommendation()).isEqualTo("STRONG_BUY");   // Gotcha 69: the stored signal is untouched
    }

    @Test
    @DisplayName("with no reconciled signal on record the stored one is shown, and a missing one reads HOLD")
    void fallsBackToTheStoredSignal() {
        HoldingsEntity h = new HoldingsEntity();
        h.setSymbol("NSE:X");
        h.setRecommendation("BUY");
        assertThat(MorningBriefingService.displayedSignal(h, Map.of())).isEqualTo("BUY");
        h.setRecommendation(null);
        assertThat(MorningBriefingService.displayedSignal(h, null)).isEqualTo("HOLD");
    }
}
