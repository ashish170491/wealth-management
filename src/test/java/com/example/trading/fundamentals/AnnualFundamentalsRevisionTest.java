package com.example.trading.fundamentals;

import com.example.trading.ai.NseDataService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The append-only revision record behind the live annual write (B-177): a restatement or a
 * basis skip must leave a trace, and an unchanged re-write must not.
 */
class AnnualFundamentalsRevisionTest {

    private final AnnualFundamentalsRepository repo = mock(AnnualFundamentalsRepository.class);
    private final AnnualFundamentalsRevisionRepository revisions =
            mock(AnnualFundamentalsRevisionRepository.class);
    private final NseDataService nse = mock(NseDataService.class);

    private static NseDataService.BalanceSheetData filing(double sales, boolean consolidated) {
        NseDataService.BalanceSheetData bs = new NseDataService.BalanceSheetData();
        bs.setFinancialYear("01-Apr-2025 To 31-Mar-2026");
        bs.setRevenue(sales);
        bs.setNetProfit(100.0);
        bs.setConsolidated(consolidated);
        return bs;
    }

    private AnnualFundamentalsEntity storedRow() {
        return AnnualFundamentalsEntity.builder().symbol("NSE:ACME").fiscalYear(2026)
                .source("XBRL").consolidated(true).sales(1000.0).netProfit(100.0).build();
    }

    private void run(AnnualFundamentalsEntity row, List<AnnualFundamentalsEntity> history,
                     NseDataService.BalanceSheetData bs) {
        when(repo.findHistory("NSE:ACME")).thenReturn(history);
        when(repo.findBySymbolAndFiscalYear(anyString(), anyInt())).thenReturn(Optional.of(row));
        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(nse.fetchAnnualFinancials(anyString())).thenReturn(bs);
        new FundamentalsHistoryService(repo, revisions, nse).recordFromXbrl("NSE:ACME");
    }

    @Test
    @DisplayName("A changed figure writes exactly one revision row with the old and new values")
    void changedFigureIsRecorded() {
        AnnualFundamentalsEntity row = storedRow();
        run(row, List.of(row), filing(1100.0, true));

        ArgumentCaptor<AnnualFundamentalsRevisionEntity> cap =
                ArgumentCaptor.forClass(AnnualFundamentalsRevisionEntity.class);
        verify(revisions, times(1)).save(cap.capture());
        AnnualFundamentalsRevisionEntity rev = cap.getValue();
        assertThat(rev.getField()).isEqualTo("sales");
        assertThat(rev.getOldValue()).isEqualTo(1000.0);
        assertThat(rev.getNewValue()).isEqualTo(1100.0);
        assertThat(rev.getSymbol()).isEqualTo("NSE:ACME");
        assertThat(rev.getFiscalYear()).isEqualTo(2026);
        assertThat(row.getSales()).as("the write itself still happens").isEqualTo(1100.0);
    }

    @Test
    @DisplayName("An unchanged re-write writes no revision row")
    void unchangedRewriteIsSilent() {
        AnnualFundamentalsEntity row = storedRow();
        run(row, List.of(row), filing(1000.0, true));
        verify(revisions, never()).save(any());
    }

    @Test
    @DisplayName("A figure appearing where there was none is a fill, not a revision")
    void fillIsNotARevision() {
        AnnualFundamentalsEntity row = storedRow();
        NseDataService.BalanceSheetData bs = filing(1000.0, true);
        bs.setTotalBorrowings(250.0);
        run(row, List.of(row), bs);
        verify(revisions, never()).save(any());
        assertThat(row.getBorrowings()).isEqualTo(250.0);
    }

    @Test
    @DisplayName("A row whose own basis is off the majority is put back on it, and that is recorded")
    void basisCorrectionIsRecorded() {
        AnnualFundamentalsEntity row = storedRow();
        row.setConsolidated(false);
        AnnualFundamentalsEntity a = storedRow();
        a.setFiscalYear(2024);
        AnnualFundamentalsEntity b = storedRow();
        b.setFiscalYear(2025);
        run(row, List.of(a, b, row), filing(1000.0, true));

        ArgumentCaptor<AnnualFundamentalsRevisionEntity> cap =
                ArgumentCaptor.forClass(AnnualFundamentalsRevisionEntity.class);
        verify(revisions).save(cap.capture());
        assertThat(cap.getValue().getField()).isEqualTo("consolidated");
        assertThat(cap.getValue().getOldConsolidated()).isFalse();
        assertThat(cap.getValue().getNewConsolidated()).isTrue();
    }

    @Test
    @DisplayName("A skipped filing is recorded once, not once per run")
    void skippedFilingRecordedOnce() {
        AnnualFundamentalsEntity row = storedRow();
        AnnualFundamentalsEntity a = storedRow();
        a.setFiscalYear(2025);

        when(revisions.existsBySymbolAndFiscalYearAndFieldAndNewConsolidated(
                eq("NSE:ACME"), eq(2026), eq(AnnualFundamentalsRevisionEntity.SKIPPED_FILING_BASIS),
                eq(false))).thenReturn(false);
        run(row, List.of(a, row), filing(500.0, false));

        ArgumentCaptor<AnnualFundamentalsRevisionEntity> cap =
                ArgumentCaptor.forClass(AnnualFundamentalsRevisionEntity.class);
        verify(revisions, times(1)).save(cap.capture());
        assertThat(cap.getValue().getField())
                .isEqualTo(AnnualFundamentalsRevisionEntity.SKIPPED_FILING_BASIS);
        assertThat(cap.getValue().getNewConsolidated()).isFalse();
        assertThat(row.getSales()).as("the stored row is untouched").isEqualTo(1000.0);
        verify(repo, never()).save(any());

        // Second run: already on the record, so nothing more is written.
        when(revisions.existsBySymbolAndFiscalYearAndFieldAndNewConsolidated(
                eq("NSE:ACME"), eq(2026), eq(AnnualFundamentalsRevisionEntity.SKIPPED_FILING_BASIS),
                eq(false))).thenReturn(true);
        new FundamentalsHistoryService(repo, revisions, nse).recordFromXbrl("NSE:ACME");
        verify(revisions, times(1)).save(any());
    }

    @Test
    @DisplayName("A failed revision save does not lose the year's figures")
    void revisionFailureDoesNotLoseTheWrite() {
        AnnualFundamentalsEntity row = storedRow();
        when(revisions.save(any())).thenThrow(new RuntimeException("db down"));
        run(row, List.of(row), filing(1100.0, true));
        verify(repo).save(row);
        assertThat(row.getSales()).isEqualTo(1100.0);
    }

    @Test
    @DisplayName("Revision writes and lookups run in their own transaction, so a failure cannot roll back the year's write")
    void revisionRunsInItsOwnTransaction() throws Exception {
        for (String name : List.of("save", "existsBySymbolAndFiscalYearAndFieldAndNewConsolidated")) {
            var m = java.util.Arrays.stream(AnnualFundamentalsRevisionRepository.class.getMethods())
                    .filter(x -> x.getName().equals(name)).findFirst().orElseThrow();
            var tx = m.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
            assertThat(tx).as(name + " must declare its own transaction").isNotNull();
            assertThat(tx.propagation())
                    .isEqualTo(org.springframework.transaction.annotation.Propagation.REQUIRES_NEW);
        }
    }

    @Test
    @DisplayName("The revision repository can only append: no delete, no bulk save")
    void repositoryIsAppendOnly() {
        for (var m : AnnualFundamentalsRevisionRepository.class.getMethods()) {
            String n = m.getName().toLowerCase();
            assertThat(n).doesNotContain("delete").doesNotContain("saveall").doesNotContain("update");
        }
    }
}
