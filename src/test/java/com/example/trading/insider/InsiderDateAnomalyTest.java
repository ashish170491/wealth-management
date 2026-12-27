package com.example.trading.insider;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.trading.ai.NseDataService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B-042. A filing whose trade date is after its own filing date (both in the past) is bad source
 * data from NSE. The row is kept under its trade date - that date is still the best evidence of when
 * the insider traded, and the future-date guard (B-031) does not apply - but the anomaly is counted
 * and named in one WARN per run, so it stops being invisible.
 */
class InsiderDateAnomalyTest {

    private final Logger logger = (Logger) LoggerFactory.getLogger(InsiderDisclosureService.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void attach() { appender.start(); logger.addAppender(appender); }

    @AfterEach
    void detach() { logger.detachAppender(appender); }

    private static Map<String, String> fact(String person, LocalDate traded, LocalDate filed) {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("DateOfFiling", filed.toString());
        f.put("CategoryOfPerson", "Promoter");
        f.put("NameOfThePerson", person);
        f.put("ModeOfAcquisitionOrDisposal", "Market Purchase");
        f.put("SecuritiesAcquiredOrDisposedTransactionType", "Buy");
        f.put("SecuritiesAcquiredOrDisposedNumberOfSecurity", "100");
        f.put("DateOfAllotmentAdviceOrAcquisitionOfSharesOrSaleOfSharesSpecifyFromDate", traded.toString());
        return f;
    }

    @Test
    @DisplayName("trade dated after its own filing: kept under the trade date, counted, one WARN per run")
    void tradeAfterFilingIsKeptAndCounted() {
        LocalDate today = LocalDate.now();
        LocalDate filed = today.minusDays(10);
        LocalDate traded = today.minusDays(3);   // after the filing, before today

        NseDataService nse = mock(NseDataService.class);
        when(nse.fetchPitFilingIndex()).thenReturn(List.of(Map.of(
                "symbol", "ACME", "appId", "1", "xmlFileName", "x.xml",
                "broadcastDateTime", filed + " 10:00:00")));
        when(nse.fetchPitFilingDisclosures(anyString())).thenReturn(List.of(
                fact("A Person", traded, filed), fact("B Person", traded, filed),
                fact("C Person", filed.minusDays(1), filed)));   // ordinary: traded before filing
        InsiderDisclosureRepository repo = mock(InsiderDisclosureRepository.class);
        when(repo.findIngestedFilingAppIds()).thenReturn(List.of());
        when(repo.findExistingHashes(any())).thenReturn(List.of());

        InsiderDisclosureService service = new InsiderDisclosureService(nse, repo);
        service.capturePitFromIndex(Set.of("ACME"), 10, System.currentTimeMillis() + 60_000);

        List<ILoggingEvent> warns = appender.list.stream()
                .filter(e -> e.getLevel() == Level.WARN
                        && e.getFormattedMessage().contains("dated after their own filing date"))
                .toList();
        assertThat(warns).hasSize(1);
        assertThat(warns.get(0).getFormattedMessage()).contains("2 disclosed trade");

        // The row itself keeps the trade date: the guard for a FUTURE trade date is untouched.
        InsiderDisclosureEntity kept = service.xbrlToEntity("NSE:ACME", "ACME", "1",
                fact("A Person", traded, filed), filed);
        assertThat(kept.getTransactionDate()).isEqualTo(traded);
    }
}
