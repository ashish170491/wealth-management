package com.example.trading.analyst;

import com.example.trading.analyst.AnalystTargetRefileService.Outcome;
import com.example.trading.analyst.AnalystTargetRefileService.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins how a target filed under the wrong company is moved (B-200): everything measured against the
 * wrong stock is cleared, the genuine calls it wrongly marked revised are reopened, and a move that
 * would duplicate a call is refused.
 */
class AnalystTargetRefileTest {

    private AnalystTargetRepository repository;
    private AnalystTargetRefileService service;

    @BeforeEach
    void setUp() {
        repository = mock(AnalystTargetRepository.class);
        service = new AnalystTargetRefileService(repository);
        when(repository.findByDedupKey(any())).thenReturn(Optional.empty());
        when(repository.findBySupersededByTargetId(any())).thenReturn(List.of());
    }

    /** Row 743 as it stood: ICICI Securities' Thyrocare note, scored REACHED on Sandhar's price. */
    private static AnalystTargetEntity row743() {
        AnalystTargetEntity t = AnalystTargetEntity.builder()
                .symbol("NSE:SANDHAR").brokerage("ICICI Securities").status("REACHED")
                .targetPrice(650.0).issuedOn(LocalDate.of(2026, 7, 24)).horizonDays(365)
                .resolvesOn(LocalDate.of(2027, 7, 24)).matchedOn("scid:STL05")
                .brokerStatedPrice(594.15).priceAtCall(593.95).niftyAtCall(24000.0).upsidePctAtCall(9.4)
                .direction("UP").reachedOn(LocalDate.of(2026, 8, 3)).daysToReach(10)
                .lastMeasuredAt(LocalDateTime.of(2026, 12, 1, 13, 21)).lastPrice(700.0)
                .returnPct(17.8).niftyReturnPct(2.0).excessReturnPct(15.8).maxFavourablePct(18.0)
                .dedupKey("NSE:SANDHAR|ICICI Securities|650|2026-07-24").build();
        t.setId(743L);
        return t;
    }

    @Test
    @DisplayName("#743 moves to Thyrocare with every measured figure cleared, so the next pass measures it afresh")
    void movesAndClears() {
        AnalystTargetEntity t = row743();
        when(repository.findById(743L)).thenReturn(Optional.of(t));

        Result r = service.refile(743L, " nse:thyrocare ");

        assertThat(r.outcome()).isEqualTo(Outcome.REFILED);
        assertThat(r.from()).isEqualTo("NSE:SANDHAR");
        assertThat(t.getSymbol()).isEqualTo("NSE:THYROCARE");
        assertThat(t.getDedupKey()).isEqualTo("NSE:THYROCARE|ICICI Securities|650|2026-07-24");
        assertThat(t.getStatus()).isEqualTo("UNPRICED");
        assertThat(t.getMatchedOn()).isEqualTo("scid:STL05 refiled from NSE:SANDHAR (B-200)");
        // The quoted price was the id's company's, not the note's.
        assertThat(t.getBrokerStatedPrice()).isNull();
        assertThat(t.getPriceAtCall()).isNull();
        assertThat(t.getNiftyAtCall()).isNull();
        assertThat(t.getUpsidePctAtCall()).isNull();
        assertThat(t.getDirection()).isNull();
        assertThat(t.getReachedOn()).isNull();
        assertThat(t.getDaysToReach()).isNull();
        assertThat(t.getLastMeasuredAt()).isNull();
        assertThat(t.getLastPrice()).isNull();
        assertThat(t.getReturnPct()).isNull();
        assertThat(t.getNiftyReturnPct()).isNull();
        assertThat(t.getExcessReturnPct()).isNull();
        assertThat(t.getMaxFavourablePct()).isNull();
        // What the note said is untouched.
        assertThat(t.getTargetPrice()).isEqualTo(650.0);
        assertThat(t.getIssuedOn()).isEqualTo(LocalDate.of(2026, 7, 24));
        assertThat(t.getBrokerage()).isEqualTo("ICICI Securities");
        verify(repository).save(t);
    }

    @Test
    @DisplayName("#1976 case: the genuine call it marked revised is reopened, priced or not as it was")
    void reopensWhatItSuperseded() {
        AnalystTargetEntity stray = row743();
        stray.setId(1976L);
        AnalystTargetEntity pricedGenuine = AnalystTargetEntity.builder().symbol("NSE:SANDHAR").brokerage("ICICI Securities")
                .status("SUPERSEDED").supersededByTargetId(1976L).supersededOn(LocalDate.of(2026, 7, 24))
                .priceAtCall(500.0).targetPrice(600.0).issuedOn(LocalDate.of(2026, 3, 1)).dedupKey("a").build();
        pricedGenuine.setId(3128L);
        AnalystTargetEntity unpricedGenuine = AnalystTargetEntity.builder().symbol("NSE:SANDHAR").brokerage("ICICI Securities")
                .status("SUPERSEDED").supersededByTargetId(1976L).supersededOn(LocalDate.of(2026, 7, 24))
                .targetPrice(610.0).issuedOn(LocalDate.of(2026, 2, 1)).dedupKey("b").build();
        unpricedGenuine.setId(3000L);
        when(repository.findById(1976L)).thenReturn(Optional.of(stray));
        when(repository.findBySupersededByTargetId(1976L)).thenReturn(List.of(pricedGenuine, unpricedGenuine));

        Result r = service.refile(1976L, "NSE:THYROCARE");

        assertThat(r.restored()).containsExactly(3128L, 3000L);
        assertThat(pricedGenuine.getStatus()).isEqualTo("PENDING");
        assertThat(unpricedGenuine.getStatus()).isEqualTo("UNPRICED");
        assertThat(pricedGenuine.getSupersededByTargetId()).isNull();
        assertThat(pricedGenuine.getSupersededOn()).isNull();
        verify(repository).save(pricedGenuine);
        verify(repository).save(unpricedGenuine);
    }

    @Test
    @DisplayName("A move that would put the same call on file twice is refused and nothing changes")
    void refusesDuplicate() {
        AnalystTargetEntity t = row743();
        AnalystTargetEntity twin = row743();
        twin.setId(9000L);
        when(repository.findById(743L)).thenReturn(Optional.of(t));
        when(repository.findByDedupKey("NSE:THYROCARE|ICICI Securities|650|2026-07-24")).thenReturn(Optional.of(twin));

        Result r = service.refile(743L, "NSE:THYROCARE");

        assertThat(r.outcome()).isEqualTo(Outcome.ALREADY_ON_FILE);
        assertThat(r.message()).contains("#9000");
        assertThat(t.getSymbol()).isEqualTo("NSE:SANDHAR");
        assertThat(t.getStatus()).isEqualTo("REACHED");
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("Never onto a rights-entitlement or partly-paid line, never a no-op, never an unknown row")
    void refusals() {
        when(repository.findById(743L)).thenReturn(Optional.of(row743()));
        when(repository.findById(1L)).thenReturn(Optional.empty());

        assertThat(service.refile(743L, "NSE:SHOPER-RE").outcome()).isEqualTo(Outcome.NOT_A_LISTING);
        assertThat(service.refile(743L, " ").outcome()).isEqualTo(Outcome.NOT_A_LISTING);
        assertThat(service.refile(743L, "sandhar").outcome()).isEqualTo(Outcome.SAME_SYMBOL);
        assertThat(service.refile(1L, "NSE:ACC").outcome()).isEqualTo(Outcome.NOT_FOUND);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("A closed UNPRICEABLE row from B-199 reopens when moved to the company that still trades")
    void unpriceableReopens() {
        AnalystTargetEntity t = AnalystTargetEntity.builder().symbol("NSE:AIRTELPP").brokerage("Motilal Oswal")
                .status("UNPRICEABLE").targetPrice(2355.0).issuedOn(LocalDate.of(2026, 3, 2)).horizonDays(365)
                .brokerStatedPrice(1584.2).matchedOn("scid:BAP03").dedupKey("x").build();
        t.setId(1711L);
        when(repository.findById(1711L)).thenReturn(Optional.of(t));

        assertThat(service.refile(1711L, "NSE:BHARTIARTL").outcome()).isEqualTo(Outcome.REFILED);
        assertThat(t.getStatus()).isEqualTo("UNPRICED");
        assertThat(t.getBrokerStatedPrice()).isNull();
    }

    /** #7072 and #7143 as they stand: one Emkay note, filed under both companies (B-207). */
    private static AnalystTargetEntity emkayAmc(long id, String symbol, String scid, double priceAtCall) {
        AnalystTargetEntity t = AnalystTargetEntity.builder()
                .symbol(symbol).brokerage("Emkay").status("PENDING").rating("BUY")
                .targetPrice(3800.0).issuedOn(LocalDate.of(2026, 10, 13)).horizonDays(365)
                .resolvesOn(LocalDate.of(2027, 10, 13)).matchedOn("scid:" + scid).headlineId(14050738L)
                .headline("Buy ICICI Pru AMC; target of Rs 3800: Emkay Global Financial")
                .sourceUrl("https://images.moneycontrol.com/static-mcnews/2026/10/20261013052412_ICICI-Pru-AMC-1310026-emkay.pdf")
                .priceAtCall(priceAtCall).brokerStatedPrice(458.35).upsidePctAtCall(726.1).direction("UP")
                .dedupKey(symbol + "|Emkay|3800|2026-10-13").build();
        t.setId(id);
        return t;
    }

    @Test
    @DisplayName("B-207: #7072 is the same note as #7143 on ICICIAMC, so it is closed as a duplicate - not a 409")
    void sameNoteIsClosedAsDuplicate() {
        AnalystTargetEntity wrong = emkayAmc(7072L, "NSE:ICICIPRULI", "IPL01", 460.0);
        AnalystTargetEntity right = emkayAmc(7143L, "NSE:ICICIAMC", "IPA02", 2938.5);
        when(repository.findById(7072L)).thenReturn(Optional.of(wrong));
        when(repository.findByDedupKey("NSE:ICICIAMC|Emkay|3800|2026-10-13")).thenReturn(Optional.of(right));

        Result r = service.refile(7072L, "NSE:ICICIAMC");

        assertThat(r.outcome().name()).isEqualTo("CLOSED_AS_DUPLICATE");
        assertThat(r.message()).contains("#7143");
        assertThat(wrong.getStatus()).isEqualTo("DUPLICATE");
        // Kept as filed, with nothing measured against the wrong company left on it.
        assertThat(wrong.getSymbol()).isEqualTo("NSE:ICICIPRULI");
        assertThat(wrong.getDedupKey()).isEqualTo("NSE:ICICIPRULI|Emkay|3800|2026-10-13");
        assertThat(wrong.getPriceAtCall()).isNull();
        assertThat(wrong.getUpsidePctAtCall()).isNull();
        assertThat(wrong.getBrokerStatedPrice()).isNull();
        assertThat(wrong.getMatchedOn()).isEqualTo("scid:IPL01 duplicate of #7143 on NSE:ICICIAMC (B-207)");
        // The right row is not touched.
        assertThat(right.getStatus()).isEqualTo("PENDING");
        assertThat(right.getPriceAtCall()).isEqualTo(2938.5);
        verify(repository).save(wrong);
        verify(repository, never()).save(right);
    }

    @Test
    @DisplayName("B-207: a twin from a different note (another headline, another PDF) is still refused")
    void differentNoteIsStillRefused() {
        AnalystTargetEntity wrong = emkayAmc(7072L, "NSE:ICICIPRULI", "IPL01", 460.0);
        AnalystTargetEntity other = emkayAmc(7143L, "NSE:ICICIAMC", "IPA02", 2938.5);
        other.setHeadlineId(99L);
        other.setSourceUrl("https://images.moneycontrol.com/static-mcnews/2026/10/another-note.pdf");
        when(repository.findById(7072L)).thenReturn(Optional.of(wrong));
        when(repository.findByDedupKey("NSE:ICICIAMC|Emkay|3800|2026-10-13")).thenReturn(Optional.of(other));

        Result r = service.refile(7072L, "NSE:ICICIAMC");

        assertThat(r.outcome()).isEqualTo(Outcome.ALREADY_ON_FILE);
        assertThat(wrong.getStatus()).isEqualTo("PENDING");
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("B-207: same note means same house, target and date as well as the same headline or PDF")
    void sameNoteNeedsEveryField() {
        AnalystTargetEntity a = emkayAmc(1L, "NSE:ICICIPRULI", "IPL01", 460.0);
        AnalystTargetEntity b = emkayAmc(2L, "NSE:ICICIAMC", "IPA02", 2938.5);
        assertThat(AnalystTargetRefileService.sameNote(a, b)).isTrue();
        b.setHeadlineId(null);
        assertThat(AnalystTargetRefileService.sameNote(a, b)).isTrue();   // the PDF still matches
        b.setSourceUrl(null);
        assertThat(AnalystTargetRefileService.sameNote(a, b)).isFalse();
        AnalystTargetEntity c = emkayAmc(3L, "NSE:ICICIAMC", "IPA02", 2938.5);
        c.setBrokerage("Motilal Oswal");
        assertThat(AnalystTargetRefileService.sameNote(a, c)).isFalse();
        AnalystTargetEntity d = emkayAmc(4L, "NSE:ICICIAMC", "IPA02", 2938.5);
        d.setStatus("DUPLICATE");
        assertThat(AnalystTargetRefileService.sameNote(a, d)).isFalse();
    }
}
