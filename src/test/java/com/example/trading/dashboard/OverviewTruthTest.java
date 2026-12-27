package com.example.trading.dashboard;

import com.example.trading.persistence.HoldingsEntity;
import com.example.trading.portfolio.AllocationDto;
import com.example.trading.portfolio.AllocationService;
import com.example.trading.portfolio.PortfolioProfileEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.example.trading.holdings.HoldingsDecayService;
import com.example.trading.persistence.MultibaggerScoreEntity;
import com.example.trading.portfolio.risk.DiversificationDto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * The landing page's two measured claims: what today's move is worth, and what needs attention.
 *
 * <p>Both were wrong on the live book on 2026-09-18, and both failed in the direction that
 * flatters or distracts rather than the one that alarms - which is why they survived months of
 * daily reading. Every figure quoted below was measured from the running app, not invented; the
 * SME review that found B-120 notes that its own invented cases all passed while the real ones
 * did not (the Gotcha 126a lesson), so these cases are taken from the real book.
 */
class OverviewTruthTest {

    // ------------------------------------------------------------------ B-120

    private static HoldingsEntity holding(String symbol, int qty, double currentPrice, double closePrice) {
        HoldingsEntity h = new HoldingsEntity();
        h.setSymbol(symbol);
        h.setQuantity(qty);
        h.setCurrentPrice(currentPrice);
        h.setClosePrice(closePrice);
        return h;
    }

    @Test
    @DisplayName("B-120: the day's move is worth quantity times the per-share change, not the per-share change")
    void dayChangeValueIsThePosition() {
        // Live row: 102 shares, listed at 146, trading at 172.75. The tile used to report Rs 26.75.
        assertThat(holding("BSE:LCCPROJECT", 102, 172.75, 146.0).getDayChangeValue())
                .isCloseTo(2728.5, within(0.01));
    }

    @Test
    @DisplayName("B-120: a one-share position at a high price must not outweigh a large position at a low one")
    void perShareDeltasDoNotDecideThePortfolioTotal() {
        // The exact shape that produced the wrong sign: CPPLUS is one share of an expensive stock,
        // LCCPROJECT is a hundred shares of a cheap one. Per share the first dominates; in money
        // the second does, by a factor of fifteen.
        HoldingsEntity expensiveSingleShare = holding("NSE:CPPLUS", 1, 3375.5, 3547.7);
        HoldingsEntity cheapLargePosition = holding("BSE:LCCPROJECT", 102, 172.75, 146.0);

        double perShareSum = (3375.5 - 3547.7) + (172.75 - 146.0);
        double moneySum = expensiveSingleShare.getDayChangeValue() + cheapLargePosition.getDayChangeValue();

        assertThat(perShareSum).isNegative();          // what the tile used to say
        assertThat(moneySum).isPositive();             // what actually happened
        assertThat(moneySum).isCloseTo(2556.3, within(0.01));
    }

    @Test
    @DisplayName("B-120: no previous close is an UNKNOWN move, never a zero one")
    void missingCloseIsNotZero() {
        // A zero here would be counted into a portfolio total and drag it toward nothing while
        // looking measured - SPEC 21 rule 7, and the reason this returns a wrapper type.
        assertThat(holding("NSE:JUSTLISTED", 50, 210.0, 0.0).getDayChangeValue()).isNull();
        assertThat(holding("NSE:NOPRICE", 50, 0.0, 200.0).getDayChangeValue()).isNull();
    }

    @Test
    @DisplayName("B-120: a fall is reported as a fall, scaled by the size of the position")
    void aFallScalesWithThePosition() {
        assertThat(holding("NSE:DOWN", 200, 95.0, 100.0).getDayChangeValue())
                .isCloseTo(-1000.0, within(0.01));
    }

    // ------------------------------------------------------------------ B-122

    private static AllocationDto.DriftBucket bucket(String key, double target, double actual, String alert) {
        return new AllocationDto.DriftBucket(
                AllocationService.BUCKET_SECTOR, key, target, actual, actual - target,
                target > 0 ? Math.abs(actual - target) / target : 0.0, alert);
    }

    /** The live shape: every bucket breaching, against targets nobody chose. */
    private static List<AllocationDto.DriftBucket> everyBucketBreaching() {
        return List.of(
                bucket("IT", 20.0, 0.43, AllocationService.ALERT_OVER_TOLERANCE),
                bucket("BANKING", 25.0, 3.77, AllocationService.ALERT_OVER_TOLERANCE),
                bucket("METALS", 10.0, 15.15, AllocationService.ALERT_OVER_TOLERANCE),
                bucket("PHARMA", 10.0, 16.60, AllocationService.ALERT_OVER_TOLERANCE));
    }

    private static AllocationDto.DriftResponse drift(boolean targetsStated) {
        return new AllocationDto.DriftResponse("Default Portfolio", 247047.1, 30,
                everyBucketBreaching(), 0.0, List.of(), targetsStated,
                // Combined wealth: the equity book plus a fund position, nothing unclassified.
                // The attention list reads the equity-denominated buckets only, so these are
                // carried but never consulted here - which is itself worth pinning.
                330000.0, 82952.9, true, 0.0, List.of());
    }

    @Test
    @DisplayName("A seeded allocation profile raises ONE row asking to be set, never one per bucket")
    void unstatedTargetsRaiseASingleInfoRow() {
        List<DashboardDto.AttentionItem> items =
                DashboardService.attention(List.of(), List.of(), drift(false), null);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).kind()).isEqualTo("ALLOCATION_TARGETS_UNSET");
        // INFO, not WARNING: nothing is wrong with the portfolio - something is unknown about the
        // question being asked of it. A default is not a statement (Gotcha 68).
        assertThat(items.get(0).severity()).isEqualTo("INFO");
        assertThat(items).noneMatch(i -> "ALLOCATION_DRIFT".equals(i.kind()));
        // It must carry the figure it is withholding, so the reader can disagree with it.
        assertThat(items.get(0).detail()).contains("4 of your 4");
    }

    @Test
    @DisplayName("Targets the investor actually set are reported bucket by bucket, as before")
    void statedTargetsStillRaiseEveryBreach() {
        List<DashboardDto.AttentionItem> items =
                DashboardService.attention(List.of(), List.of(), drift(true), null);

        assertThat(items).hasSize(4);
        assertThat(items).allMatch(i -> "ALLOCATION_DRIFT".equals(i.kind()));
        assertThat(items).noneMatch(i -> "ALLOCATION_TARGETS_UNSET".equals(i.kind()));
    }

    @Test
    @DisplayName("An unset profile whose buckets all sit inside tolerance says nothing at all")
    void unstatedButInToleranceIsSilent() {
        AllocationDto.DriftResponse quiet = new AllocationDto.DriftResponse(
                "Default Portfolio", 247047.1, 30,
                List.of(bucket("PHARMA", 10.0, 10.2, AllocationService.ALERT_IN_TOLERANCE)),
                0.0, List.of(), false,
                330000.0, 82952.9, true, 0.0, List.of());

        assertThat(DashboardService.attention(List.of(), List.of(), quiet, null)).isEmpty();
    }

    @Test
    @DisplayName("targetsStated: null means unknown and is never read as a statement")
    void nullTargetsStatedIsNotAStatement() {
        PortfolioProfileEntity legacy = new PortfolioProfileEntity();
        legacy.setName("Default Portfolio");
        assertThat(legacy.getTargetsStated()).isNull();
        assertThat(AllocationService.targetsStated(legacy)).isFalse();

        legacy.setTargetsStated(true);
        assertThat(AllocationService.targetsStated(legacy)).isTrue();
    }

    @Test
    @DisplayName("A sell-rated holding is still raised, whatever the allocation profile says")
    void exitSignalsAreUnaffected() {
        HoldingsEntity selling = holding("BSE:NMDC", 10, 70.0, 71.0);
        selling.setRecommendation("SELL");
        selling.setPnlPercent(-4.2);

        List<DashboardDto.AttentionItem> items =
                DashboardService.attention(List.of(selling), List.of(), drift(false), null);

        assertThat(items).extracting(DashboardDto.AttentionItem::kind)
                .containsExactlyInAnyOrder("EXIT_SIGNAL", "ALLOCATION_TARGETS_UNSET");
        // Severity ordering must still put the real finding first.
        assertThat(items.get(0).kind()).isEqualTo("EXIT_SIGNAL");
    }

    @Test
    @DisplayName("Only HIGH forensic flags reach the triage list; MEDIUM and INFO never do (B-124)")
    void onlyHighForensicFlagsAreRaised() {
        assertThat(DashboardService.highForensicFlags("CASH_CONVERSION:HIGH;RECEIVABLES:MEDIUM;CORPORATE_ACTION:INFO"))
                .containsExactly("CASH_CONVERSION");
        assertThat(DashboardService.highForensicFlags(null)).isEmpty();
        assertThat(DashboardService.highForensicFlags("DILUTION:MEDIUM")).isEmpty();
    }

    @Test
    @DisplayName("Business items join the attention list and sort with the other warnings (B-124)")
    void businessItemsAreMerged() {
        var business = List.of(new DashboardDto.AttentionItem("FORENSIC_FLAG", "WARNING", "NSE:X",
                "Accounting red flag: cash conversion", "re-read", null));
        var items = DashboardService.attention(List.of(), List.of(), drift(true), null, business);
        assertThat(items).anySatisfy(i -> assertThat(i.kind()).isEqualTo("FORENSIC_FLAG"));
    }

    // ------------------------------------------------------------------ B-121

    private static DiversificationDto.RiskResponse risk(DiversificationDto.Alert... alerts) {
        return new DiversificationDto.RiskResponse(247047.1, 30, null, null, null, Map.of(),
                List.of(alerts), null);
    }

    @Test
    @DisplayName("B-121: a RED concentration alert sorts ahead of every warning, never beside the INFO row")
    void redConcentrationIsUrgent() {
        HoldingsEntity selling = holding("BSE:NMDC", 10, 70.0, 71.0);
        selling.setRecommendation("SELL");
        List<DashboardDto.AttentionItem> items = DashboardService.attention(List.of(selling), List.of(),
                drift(false), risk(new DiversificationDto.Alert("RED", "STOCK", "One stock is 31% of the book")));

        assertThat(items.get(0).kind()).isEqualTo("CONCENTRATION_RISK");
        // Translated into the list's own vocabulary, so the page colours and sorts it as urgent.
        assertThat(items.get(0).severity()).isEqualTo("URGENT");
        assertThat(items.get(items.size() - 1).kind()).isEqualTo("ALLOCATION_TARGETS_UNSET");
    }

    @Test
    @DisplayName("B-121: a YELLOW concentration alert sorts with the warnings, ahead of the INFO row")
    void yellowConcentrationIsAWarning() {
        List<DashboardDto.AttentionItem> items = DashboardService.attention(List.of(), List.of(),
                drift(false), risk(new DiversificationDto.Alert("YELLOW", "HHI", "Moderately concentrated")));

        assertThat(items).extracting(DashboardDto.AttentionItem::kind)
                .containsExactly("CONCENTRATION_RISK", "ALLOCATION_TARGETS_UNSET");
        assertThat(items.get(0).severity()).isEqualTo("WARNING");
    }

    @Test
    @DisplayName("B-121: the targets-unset row names no on-screen control that does not exist")
    void unsetTargetsRowNamesNoControl() {
        DashboardDto.AttentionItem row = DashboardService.attention(List.of(), List.of(), drift(false), null).get(0);
        assertThat(row.detail()).doesNotContainIgnoringCase("My Portfolio");
        assertThat(row.detail()).doesNotContainIgnoringCase("Set them on");
    }

    // ------------------------------------------------------------------ B-123

    private static HoldingsEntity held(String symbol, String recommendation) {
        HoldingsEntity h = holding(symbol, 10, 100.0, 99.0);
        h.setQuantity(10);
        h.setRecommendation(recommendation);
        return h;
    }

    private static HoldingsDecayService.DecayAlert decay(String symbol, HoldingsDecayService.Verdict v, Integer delta30) {
        HoldingsDecayService.DecayAlert d = new HoldingsDecayService.DecayAlert();
        d.setSymbol(symbol);
        d.setVerdict(v);
        d.setDelta30d(delta30);
        d.setReason("reason");
        return d;
    }

    private static MultibaggerScoreEntity row(String symbol) {
        MultibaggerScoreEntity r = new MultibaggerScoreEntity();
        r.setSymbol(symbol);
        r.setScreeningDate(LocalDate.of(2026, 12, 24));
        return r;
    }

    @Test
    @DisplayName("B-123: every source's checked + partly + not-checked equals the active count, and gaps are named")
    void coverageAddsUpAndNamesTheGaps() {
        HoldingsEntity a = held("NSE:AAA", "HOLD");
        HoldingsEntity b = held("NSE:BBB", "BUY");
        HoldingsEntity c = held("NSE:CCC", null);           // never analysed
        HoldingsEntity bse = held("BSE:NSE", "HOLD");
        bse.setNseListed(false);                              // listed only on BSE (B-195)

        var decay = List.of(
                decay("NSE:AAA", HoldingsDecayService.Verdict.INTACT, 2),     // really checked
                decay("NSE:BBB", HoldingsDecayService.Verdict.INTACT, null),  // no score 30 days ago
                decay("NSE:CCC", HoldingsDecayService.Verdict.NO_DATA, null),
                decay("BSE:NSE", HoldingsDecayService.Verdict.STALE, null));
        Map<String, MultibaggerScoreEntity> rows = Map.of("NSE:AAA", row("NSE:AAA"), "NSE:BBB", row("NSE:BBB"));

        DashboardDto.AttentionCoverage cov = DashboardService.attentionCoverage(
                List.of(a, b, c, bse), decay, drift(false), null, rows);

        assertThat(cov.activeHoldings()).isEqualTo(4);
        for (DashboardDto.SourceCoverage s : List.of(cov.priceTrend(), cov.thesisDrift(), cov.business())) {
            assertThat(s.checked() + s.partlyChecked() + s.notChecked()).isEqualTo(4);
            assertThat(s.partly()).hasSize(s.partlyChecked());
            assertThat(s.unchecked()).hasSize(s.notChecked());
        }
        // Price trend: CCC has no reading.
        assertThat(cov.priceTrend().checked()).isEqualTo(3);
        assertThat(cov.priceTrend().unchecked()).extracting(DashboardDto.UncheckedHolding::symbol).containsExactly("NSE:CCC");
        // Thesis drift: an INTACT with no 30-day anchor is only partly checked, NO_DATA/STALE are not checked.
        assertThat(cov.thesisDrift().checked()).isEqualTo(1);
        assertThat(cov.thesisDrift().partly()).extracting(DashboardDto.UncheckedHolding::symbol).containsExactly("NSE:BBB");
        assertThat(cov.thesisDrift().partly().get(0).reason()).containsIgnoringCase("30 days ago");
        assertThat(cov.thesisDrift().unchecked()).extracting(DashboardDto.UncheckedHolding::symbol)
                .containsExactlyInAnyOrder("NSE:CCC", "BSE:NSE");
        // Business checks: no screening row inside the window, and the BSE-only holding says why.
        assertThat(cov.business().checked()).isEqualTo(2);
        assertThat(cov.business().unchecked()).extracting(DashboardDto.UncheckedHolding::symbol)
                .containsExactlyInAnyOrder("NSE:CCC", "BSE:NSE");
        assertThat(cov.business().unchecked()).filteredOn(u -> u.symbol().equals("BSE:NSE"))
                .allSatisfy(u -> assertThat(u.reason()).containsIgnoringCase("only on BSE"));
        assertThat(cov.businessWindowDays()).isEqualTo(DashboardService.BUSINESS_WINDOW_DAYS);
        // Unset targets are carried as unset, never as "within tolerance".
        assertThat(cov.targetsStated()).isFalse();
        assertThat(cov.concentrationChecked()).isFalse();
    }

    @Test
    @DisplayName("B-123: a holding missing from the decay list is not checked, never intact")
    void missingDecayRowIsNotChecked() {
        DashboardDto.AttentionCoverage cov = DashboardService.attentionCoverage(
                List.of(held("NSE:AAA", "HOLD")), List.of(), null, null, Map.of());
        assertThat(cov.thesisDrift().notChecked()).isEqualTo(1);
        assertThat(cov.targetsStated()).isNull();   // drift unavailable: unknown, not false
    }

    @Test
    @DisplayName("B-123: a drift finding the list shows is never named as unchecked beneath it")
    void aDriftFindingIsCheckedWhateverTheListing() {
        HoldingsEntity bse = held("BSE:XYZ", "HOLD");
        bse.setNseListed(false);
        var decay = List.of(decay("BSE:XYZ", HoldingsDecayService.Verdict.DECAYING, -12));
        DashboardDto.AttentionCoverage cov = DashboardService.attentionCoverage(
                List.of(bse), decay, drift(true), null, Map.of());
        assertThat(DashboardService.attention(List.of(bse), decay, drift(true), null))
                .anySatisfy(i -> assertThat(i.kind()).isEqualTo("THESIS_DECAY"));
        assertThat(cov.thesisDrift().checked()).isEqualTo(1);
        assertThat(cov.thesisDrift().unchecked()).isEmpty();
    }
}
