package com.example.trading.fundamentals;

import com.example.trading.ai.NseDataService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The checks on the screening-time annual write, {@code recordFromXbrl} -> {@code recordYear}
 * (B-189, B-176, B-177).
 *
 * <p>Every share-count and face-value figure here is the stored value from
 * {@code annual_fundamentals}, read on 2026-12-27. A refused figure is stored as null and
 * never erases a figure already on the row (the B-046 non-null merge), so these guards stop
 * new bad rows; they do not repair the ones already stored.
 */
class AnnualWriteGuardTest {

    private final AnnualFundamentalsRepository repo = mock(AnnualFundamentalsRepository.class);
    private final AnnualFundamentalsRevisionRepository revisions =
            mock(AnnualFundamentalsRevisionRepository.class);
    private final NseDataService nse = mock(NseDataService.class);

    private FundamentalsHistoryService service() {
        return new FundamentalsHistoryService(repo, revisions, nse);
    }

    private static NseDataService.BalanceSheetData filing(int fy, Double shares, Double face,
                                                          boolean consolidated) {
        NseDataService.BalanceSheetData bs = new NseDataService.BalanceSheetData();
        bs.setFinancialYear("01-Apr-" + (fy - 1) + " To 31-Mar-" + fy);
        bs.setRevenue(1000.0);
        bs.setSharesOutstandingCr(shares);
        bs.setFaceValue(face);
        bs.setConsolidated(consolidated);
        return bs;
    }

    private static AnnualFundamentalsEntity stored(String symbol, int fy, Double shares, Double face) {
        return AnnualFundamentalsEntity.builder().symbol(symbol).fiscalYear(fy).source("XBRL")
                .consolidated(true).shareCount(shares).faceValue(face).sales(900.0).build();
    }

    /** Record one filing against a stored history; returns the row that was saved (or null). */
    private AnnualFundamentalsEntity record(String symbol, NseDataService.BalanceSheetData bs,
                                            List<AnnualFundamentalsEntity> history,
                                            AnnualFundamentalsEntity existingRow) {
        when(repo.findHistory(symbol)).thenReturn(history);
        when(repo.findBySymbolAndFiscalYear(anyString(), anyInt()))
                .thenReturn(Optional.ofNullable(existingRow));
        List<AnnualFundamentalsEntity> saved = new ArrayList<>();
        when(repo.save(any())).thenAnswer(i -> {
            saved.add(i.getArgument(0));
            return i.getArgument(0);
        });
        when(nse.fetchAnnualFinancials(anyString())).thenReturn(bs);
        service().recordFromXbrl(symbol);
        return saved.isEmpty() ? null : saved.get(0);
    }

    @Nested
    @DisplayName("B-189: a row that cannot be a share count is refused on its own")
    class SelfChecks {

        @Test
        @DisplayName("MTNL: paid-up capital (630) entered as the face value -> both refused")
        void mtnlPaidUpAsFaceValue() {
            AnnualFundamentalsEntity row = record("NSE:MTNL", filing(2021, 1.0, 630.0, true),
                    List.of(stored("NSE:MTNL", 2018, 63.0, 10.0)), null);
            assertThat(row).isNotNull();
            assertThat(row.getShareCount()).isNull();
            assertThat(row.getFaceValue()).isNull();
            assertThat(row.getSales()).as("the rest of the filing is still stored").isEqualTo(1000.0);
        }

        @Test
        @DisplayName("CEATLTD FY2026: 0.01 crore at face value 4,045 (paid-up in lakh) -> refused")
        void ceatPaidUpInLakh() {
            AnnualFundamentalsEntity row = record("NSE:CEATLTD", filing(2026, 0.01, 4045.0, true),
                    List.of(), null);
            assertThat(row.getShareCount()).isNull();
            assertThat(row.getFaceValue()).isNull();
        }

        @Test
        @DisplayName("SUNPHARMA FY2025: 0.000333 crore at face value 719,780.9 -> refused")
        void sunPharmaUnitSlip() {
            AnnualFundamentalsEntity row = record("NSE:SUNPHARMA",
                    filing(2025, 0.0003333375475787146, 719780.9, true), List.of(), null);
            assertThat(row.getShareCount()).isNull();
            assertThat(row.getFaceValue()).isNull();
        }

        @Test
        @DisplayName("CANFINHOME FY2025: 0.01 crore at a plausible face value 2 -> count refused, face kept")
        void tinyCountWithSaneFace() {
            AnnualFundamentalsEntity row = record("NSE:CANFINHOME", filing(2025, 0.01, 2.0, true),
                    List.of(), null);
            assertThat(row.getShareCount()).isNull();
            assertThat(row.getFaceValue()).isEqualTo(2.0);
        }

        @Test
        @DisplayName("KAYNES FY2024: an absolute count on the XBRL path is refused, NOT divided by 1e7")
        void kaynesAbsoluteCountRefusedNotConverted() {
            // The XBRL parser already divides by 1e7, so 6,391,807 crore is a malformed filing,
            // not a unit to convert. Dividing would store 0.639 crore - a 10x error (true ~6.4).
            AnnualFundamentalsEntity row = record("NSE:KAYNES", filing(2024, 6391807.3, 10.0, true),
                    List.of(), null);
            assertThat(row.getShareCount()).isNull();
            assertThat(row.getFaceValue()).isEqualTo(10.0);
        }

        @Test
        @DisplayName("A refused count never erases the figure already on the row")
        void refusalDoesNotEraseStoredFigure() {
            AnnualFundamentalsEntity existing = stored("NSE:MTNL", 2026, 63.0, 10.0);
            record("NSE:MTNL", filing(2026, 1.0, 630.0, true), List.of(existing), existing);
            assertThat(existing.getShareCount()).isEqualTo(63.0);
            assertThat(existing.getFaceValue()).isEqualTo(10.0);
        }

        @Test
        @DisplayName("PERSISTENT FY2019 face value 20 with no earlier year is accepted - a known limit")
        void persistentFaceTwentyIsAKnownLimit() {
            AnnualFundamentalsEntity row = record("NSE:PERSISTENT", filing(2019, 3.95595, 20.0, true),
                    List.of(stored("NSE:PERSISTENT", 2020, 7.6425, 10.0)), null);
            assertThat(row.getShareCount()).isEqualTo(3.95595);
            assertThat(row.getFaceValue()).isEqualTo(20.0);
        }
    }

    @Nested
    @DisplayName("B-176: a one-year spike between two agreeing neighbours is refused")
    class Neighbours {

        @Test
        @DisplayName("SRF FY2023: 0.29642 between two years of 29.642 -> refused")
        void srfSpike() {
            AnnualFundamentalsEntity row = record("NSE:SRF", filing(2023, 0.29642, 10.0, true),
                    List.of(stored("NSE:SRF", 2022, 29.642, 10.0), stored("NSE:SRF", 2024, 29.642, 10.0)),
                    null);
            assertThat(row.getShareCount()).isNull();
            assertThat(row.getFaceValue()).as("the face value agrees with both neighbours").isEqualTo(10.0);
        }

        @Test
        @DisplayName("JUBLFOOD FY2024: 659.845 between two years of 65.9845 -> refused")
        void jublfoodSpike() {
            AnnualFundamentalsEntity row = record("NSE:JUBLFOOD", filing(2024, 659.845, 2.0, true),
                    List.of(stored("NSE:JUBLFOOD", 2023, 65.9845, 2.0),
                            stored("NSE:JUBLFOOD", 2025, 65.9845, 2.0)), null);
            assertThat(row.getShareCount()).isNull();
        }

        @Test
        @DisplayName("SUPREMEIND FY2022: 2.541 at face 10 between 12.705 at face 2 -> both refused")
        void supremeFaceValueSpikeIsRefusedEvenThoughFaceMoved() {
            // The face value moved by exactly the count ratio, which is what a real split looks
            // like - but a real split persists into the next year, and FY2023 went back.
            AnnualFundamentalsEntity row = record("NSE:SUPREMEIND", filing(2022, 2.541, 10.0, true),
                    List.of(stored("NSE:SUPREMEIND", 2021, 12.705, 2.0),
                            stored("NSE:SUPREMEIND", 2023, 12.705, 2.0)), null);
            assertThat(row.getShareCount()).isNull();
            assertThat(row.getFaceValue()).isNull();
        }

        @Test
        @DisplayName("APOLLOHOSP FY2025: face value 10 between two years of 5, count halved -> both refused")
        void apolloFaceValueGoesBack() {
            AnnualFundamentalsEntity row = record("NSE:APOLLOHOSP", filing(2025, 7.19, 10.0, true),
                    List.of(stored("NSE:APOLLOHOSP", 2024, 14.38, 5.0),
                            stored("NSE:APOLLOHOSP", 2026, 14.38, 5.0)), null);
            assertThat(row.getShareCount()).isNull();
            assertThat(row.getFaceValue()).isNull();
        }

        @Test
        @DisplayName("JUBLFOOD FY2023: a genuine 1:5 split (face 10 -> 2, count x5) is accepted")
        void jublfoodGenuineSplitAccepted() {
            // Against the neighbours as stored today (FY2024 is itself the spike) ...
            AnnualFundamentalsEntity row = record("NSE:JUBLFOOD", filing(2023, 65.9845, 2.0, true),
                    List.of(stored("NSE:JUBLFOOD", 2022, 13.1969, 10.0),
                            stored("NSE:JUBLFOOD", 2024, 659.845, 2.0)), null);
            assertThat(row.getShareCount()).isEqualTo(65.9845);
            assertThat(row.getFaceValue()).isEqualTo(2.0);
            // ... and against a corrected FY2024: the neighbours disagree, so it is not a spike.
            AnnualFundamentalsEntity row2 = record("NSE:JUBLFOOD", filing(2023, 65.9845, 2.0, true),
                    List.of(stored("NSE:JUBLFOOD", 2022, 13.1969, 10.0),
                            stored("NSE:JUBLFOOD", 2024, 65.9845, 2.0)), null);
            assertThat(row2.getShareCount()).isEqualTo(65.9845);
        }

        @Test
        @DisplayName("A bonus issue sustained into the next year is accepted")
        void sustainedBonusAccepted() {
            AnnualFundamentalsEntity row = record("NSE:ACME", filing(2023, 60.0, 10.0, true),
                    List.of(stored("NSE:ACME", 2022, 10.0, 10.0), stored("NSE:ACME", 2024, 60.0, 10.0)),
                    null);
            assertThat(row.getShareCount()).isEqualTo(60.0);
        }

        @Test
        @DisplayName("The newest year has no following neighbour, so a spike there is accepted - a known limit")
        void newestYearCannotBeChecked() {
            AnnualFundamentalsEntity row = record("NSE:MARKSANS", filing(2025, 4.5316, 1.0, true),
                    List.of(stored("NSE:MARKSANS", 2024, 45.316, 1.0)), null);
            assertThat(row.getShareCount()).isEqualTo(4.5316);
        }

        @Test
        @DisplayName("A malformed neighbour is not used as evidence (MTNL's 1.0 at face 630)")
        void malformedNeighbourIgnored() {
            AnnualFundamentalsEntity row = record("NSE:MTNL", filing(2019, 63.0, 10.0, true),
                    List.of(stored("NSE:MTNL", 2018, 63.0, 10.0), stored("NSE:MTNL", 2020, 1.0, 630.0),
                            stored("NSE:MTNL", 2021, 1.0, 630.0)), null);
            assertThat(row.getShareCount()).isEqualTo(63.0);
        }
    }

    @Nested
    @DisplayName("B-177: the live write keeps the symbol's reporting basis")
    class Basis {

        @Test
        @DisplayName("A standalone filing for a consolidated-majority symbol leaves the stored row unchanged")
        void standaloneFilingSkippedForConsolidatedSeries() {
            AnnualFundamentalsEntity existing = stored("NSE:TIMKEN", 2026, 7.5, 10.0);
            List<AnnualFundamentalsEntity> history = List.of(
                    stored("NSE:TIMKEN", 2024, 7.5, 10.0), stored("NSE:TIMKEN", 2025, 7.5, 10.0), existing);
            AnnualFundamentalsEntity saved = record("NSE:TIMKEN", filing(2026, 7.5, 10.0, false),
                    history, existing);
            assertThat(saved).as("nothing written").isNull();
            assertThat(existing.getConsolidated()).isTrue();
            assertThat(existing.getSales()).isEqualTo(900.0);
        }

        @Test
        @DisplayName("A tie in the stored basis prefers consolidated, matching seriesBasis")
        void tiePrefersConsolidated() {
            AnnualFundamentalsEntity cons = stored("NSE:ACME", 2024, 10.0, 10.0);
            AnnualFundamentalsEntity standalone = stored("NSE:ACME", 2025, 10.0, 10.0);
            standalone.setConsolidated(false);
            List<AnnualFundamentalsEntity> history = List.of(cons, standalone);

            assertThat(record("NSE:ACME", filing(2026, 10.0, 10.0, false), history, null))
                    .as("standalone loses the tie").isNull();
            assertThat(record("NSE:ACME", filing(2026, 10.0, 10.0, true), history, null))
                    .as("consolidated wins the tie").isNotNull();
        }

        @Test
        @DisplayName("A backfill year left out to match the stored basis counts as seen, so the symbol completes")
        void backfillSkipStillCompletes() {
            List<AnnualFundamentalsEntity> history = List.of(
                    stored("NSE:ACME", 2024, 10.0, 10.0), stored("NSE:ACME", 2025, 10.0, 10.0));
            when(repo.findHistory("NSE:ACME")).thenReturn(history);
            when(repo.findBySymbolAndFiscalYear(anyString(), anyInt())).thenReturn(Optional.empty());
            when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
            // The archive itself is all standalone, so its own series rule keeps every year ...
            when(nse.fetchAnnualArchiveDetailed("ACME", 10)).thenReturn(new NseDataService.ArchiveFetch(
                    List.of(filing(2020, 10.0, 10.0, false), filing(2021, 10.0, 10.0, false)), 2, 0, false));
            FundamentalsHistoryService.BackfillOutcome out = service().backfillDetailed("NSE:ACME", 10);
            // ... and the stored consolidated majority then keeps them out of the table.
            assertThat(out.yearsWritten()).isZero();
            assertThat(out.mixedBasisSkipped()).isEqualTo(2);
            assertThat(out.complete()).as("seen, not failed - never re-queued").isTrue();
            verify(repo, never()).save(any());
        }

        @Test
        @DisplayName("One stored screening year cannot out-vote a whole archive on the other basis")
        void archiveOutweighsOneStoredYear() {
            AnnualFundamentalsEntity screened = stored("NSE:ACME", 2026, 10.0, 10.0);
            screened.setConsolidated(false);
            when(repo.findHistory("NSE:ACME")).thenReturn(List.of(screened));
            when(repo.findBySymbolAndFiscalYear(anyString(), anyInt())).thenReturn(Optional.empty());
            when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
            when(nse.fetchAnnualArchiveDetailed("ACME", 10)).thenReturn(new NseDataService.ArchiveFetch(
                    List.of(filing(2021, 10.0, 10.0, true), filing(2022, 10.0, 10.0, true),
                            filing(2023, 10.0, 10.0, true), filing(2024, 10.0, 10.0, true)), 4, 0, false));
            FundamentalsHistoryService.BackfillOutcome out = service().backfillDetailed("NSE:ACME", 10);
            assertThat(out.yearsWritten()).as("four archive years against one stored year").isEqualTo(4);
            assertThat(out.mixedBasisSkipped()).isZero();
        }

        @Test
        @DisplayName("No stored basis at all: the filing is written")
        void noStoredBasisWrites() {
            AnnualFundamentalsEntity unknown = stored("NSE:ACME", 2025, 10.0, 10.0);
            unknown.setConsolidated(null);
            assertThat(record("NSE:ACME", filing(2026, 10.0, 10.0, false), List.of(unknown), null))
                    .isNotNull();
        }
    }
}
