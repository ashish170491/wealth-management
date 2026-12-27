package com.example.trading.concall;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-051. The guidance ledger: one promise under one key, dated when it was said, and no database
 * connection held while a PDF downloads and an AI call runs.
 */
class ConcallLedgerRulesTest {

    @Test @DisplayName("spellings of one metric normalise to one key")
    void metricNormalisation() {
        assertThat(ConcallAnalysisService.normaliseMetric("Revenue Growth (FY26)")).isEqualTo("revenue growth");
        assertThat(ConcallAnalysisService.normaliseMetric("revenue growth")).isEqualTo("revenue growth");
        assertThat(ConcallAnalysisService.normaliseMetric("  EBITDA margin, Q3FY26 ")).isEqualTo("ebitda margin");
        assertThat(ConcallAnalysisService.normaliseMetric("Capex - FY'27")).isEqualTo("capex");
        assertThat(ConcallAnalysisService.normaliseMetric("FY26")).isEmpty();
    }

    @Test @DisplayName("a promise is dated from the transcript, not from the day the analysis ran")
    void sourceDateIsTheTranscriptDate() {
        LocalDate filed = LocalDate.of(2026, 8, 12);
        LocalDate today = LocalDate.of(2026, 12, 27);
        List<GuidanceItemEntity> items = ConcallAnalysisService.guidanceItems("NSE:ACME", "Q1FY27",
                List.of("Revenue Growth (FY27) | 15-17% | FY27", "revenue growth | about 16% | FY27",
                        "Capex | Rs 500 crore | FY27"),
                filed, "https://x/t.pdf", today);
        assertThat(items).extracting(GuidanceItemEntity::getMetric).containsExactly("revenue growth", "capex");
        assertThat(items).allSatisfy(g -> {
            assertThat(g.getSourceDate()).isEqualTo(filed);
            assertThat(g.getDueDate()).isEqualTo(filed.plusYears(1));
        });
    }

    @Test @DisplayName("an unreadable filing date stays unknown and is never stamped as today")
    void unknownDateIsNotToday() {
        assertThat(ConcallAnalysisService.parseFilingDate("26-Aug-2026 18:30:00")).isEqualTo(LocalDate.of(2026, 8, 26));
        assertThat(ConcallAnalysisService.parseFilingDate("2026-08-26")).isEqualTo(LocalDate.of(2026, 8, 26));
        assertThat(ConcallAnalysisService.parseFilingDate("-")).isNull();
        List<GuidanceItemEntity> items = ConcallAnalysisService.guidanceItems("NSE:ACME", "Q1FY27",
                List.of("Capex | Rs 500 crore | FY27"), null, null, LocalDate.of(2026, 12, 27));
        assertThat(items.get(0).getSourceDate()).isNull();
        assertThat(items.get(0).getDueDate()).isEqualTo(LocalDate.of(2027, 12, 27));
    }

    @Test @DisplayName("the default quarter is the last one that ended before the call")
    void defaultQuarter() {
        assertThat(ConcallAnalysisService.quarterLabelFor(LocalDate.of(2026, 8, 12))).isEqualTo("Q1FY27");
        assertThat(ConcallAnalysisService.quarterLabelFor(LocalDate.of(2026, 5, 2))).isEqualTo("Q4FY26");
        assertThat(ConcallAnalysisService.quarterLabelFor(LocalDate.of(2027, 1, 20))).isEqualTo("Q3FY27");
        assertThat(ConcallAnalysisService.quarterLabelFor(null)).isNull();
    }

    @Test @DisplayName("the analysis is not transactional; only the save on another bean is")
    void transactionBoundary() throws Exception {
        Method analyse = ConcallAnalysisService.class.getMethod("analyzeAndRecord", String.class, String.class);
        assertThat(analyse.isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class)).isFalse();
        Method save = GuidanceLedgerWriter.class.getMethod("recordNew", List.class);
        assertThat(save.isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class)).isTrue();
    }
}
