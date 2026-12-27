package com.example.trading.analyst;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Moves one target that was filed under the wrong company to the company its note is about
 * (B-200).
 *
 * <p>The research feed tagged some notes with another company's id, and capture trusted the id.
 * {@link FeedSubjectCheck} now refuses such a note on arrival; this repairs the ones already on
 * file. The row was measured against the wrong stock, so everything measured is cleared and the
 * next 13:20 pass measures it again against the right one, from the note's own date.
 *
 * <p>Four rules carry the safety:
 * <ul>
 *   <li><b>It is never called automatically, and only for a row a person has checked.</b> The
 *       check that finds these rows refuses rather than re-files, because measured over the whole
 *       ledger an automatic re-file sent Tata Motors' notes to the demerged commercial-vehicle
 *       company. The id and the ticker come from a reviewed list.</li>
 *   <li><b>What the wrong row superseded is restored.</b> Filed under the wrong ticker, the row
 *       marked that ticker's genuine earlier call from the same house as revised (3128 on
 *       Aurobindo, 5476 on Divi's), so the house lost a call it actually made. Those rows reopen and
 *       the caller re-runs supersession, which re-marks them only if a genuine later call exists.</li>
 *   <li><b>The price the feed quoted is dropped.</b> It was the quote for the id's company
 *       (13,447 on a Safari note is Solar Industries' price), not the note's.</li>
 *   <li><b>A second copy is refused.</b> If the right ticker already holds the same call, moving
 *       this one would count it twice.</li>
 *   <li><b>Unless it is the same note, which is closed instead</b> (B-207). When the call already on
 *       the right ticker is the same note - same house, target and date, and the same feed headline
 *       or PDF - the wrongly filed copy is closed as {@link AnalystTargetStatus#DUPLICATE}: kept as
 *       filed, never measured, never counted. A different note that merely looks the same (a house
 *       repeating a target on another day's report) is still refused.</li>
 * </ul>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AnalystTargetRefileService {

    private final AnalystTargetRepository repository;

    public enum Outcome { REFILED, CLOSED_AS_DUPLICATE, NOT_FOUND, SAME_SYMBOL, NOT_A_LISTING, ALREADY_ON_FILE }

    /**
     * @param restored the rows the wrongly filed one had superseded, now open again
     */
    public record Result(long id, Outcome outcome, String from, String to, List<Long> restored, String message) {
    }

    @Transactional
    public Result refile(long id, String rawSymbol) {
        String to = normalise(rawSymbol);
        Optional<AnalystTargetEntity> found = repository.findById(id);
        if (found.isEmpty()) {
            return new Result(id, Outcome.NOT_FOUND, null, to, List.of(), "No target #" + id + " is on file.");
        }
        AnalystTargetEntity row = found.get();
        String from = row.getSymbol();

        if (to == null || FeedSubjectCheck.temporary(new FeedSubjectCheck.Entry(null, to, null))) {
            return new Result(id, Outcome.NOT_A_LISTING, from, to, List.of(),
                    "'" + rawSymbol + "' is not an equity listing a research note can be about. Give the "
                            + "company's ticker, never a rights-entitlement or partly-paid line.");
        }
        if (AnalystTargetStatus.DUPLICATE.name().equals(row.getStatus())) {
            return new Result(id, Outcome.SAME_SYMBOL, from, to, List.of(),
                    "Target #" + id + " is already closed as a duplicate.");
        }
        if (to.equals(from)) {
            return new Result(id, Outcome.SAME_SYMBOL, from, to, List.of(),
                    "Target #" + id + " is already filed under " + to + ".");
        }
        String key = AnalystTargetCaptureService.dedupKey(to, row.getBrokerage(), row.getTargetPrice(), row.getIssuedOn());
        Optional<AnalystTargetEntity> twin = repository.findByDedupKey(key);
        if (twin.isPresent() && sameNote(row, twin.get())) {
            return closeAsDuplicate(row, twin.get(), from, to);
        }
        if (twin.isPresent()) {
            return new Result(id, Outcome.ALREADY_ON_FILE, from, to, List.of(),
                    "The same call is already filed under " + to + " as #" + twin.get().getId()
                            + "; moving #" + id + " there would count it twice.");
        }

        List<Long> restored = new ArrayList<>();
        for (AnalystTargetEntity revised : repository.findBySupersededByTargetId(id)) {
            revised.setStatus(reopenedStatus(revised));
            revised.setSupersededByTargetId(null);
            revised.setSupersededOn(null);
            repository.save(revised);
            restored.add(revised.getId());
        }

        row.setSymbol(to);
        row.setDedupKey(key);
        row.setMatchedOn(provenance(row.getMatchedOn(), from));
        row.setBrokerStatedPrice(null);
        clearMeasurement(row);
        repository.save(row);

        log.info("Analyst ledger: target #{} ({} {}) moved from {} to {}; reopened {} (B-200)",
                id, row.getBrokerage(), row.getTargetPrice(), from, to, restored);
        return new Result(id, Outcome.REFILED, from, to, restored,
                "Target #" + id + " moved from " + from + " to " + to + ". It is measured again at the next "
                        + "13:20 pass." + (restored.isEmpty() ? "" : " Reopened " + restored + ", which it had "
                        + "wrongly marked as revised."));
    }

    /**
     * The call already on the right ticker is this very note, not a similar one (B-207): the same
     * house, target and date, and the same feed headline or the same PDF. Pure.
     */
    static boolean sameNote(AnalystTargetEntity row, AnalystTargetEntity twin) {
        if (twin == null || row == twin) return false;
        if (AnalystTargetStatus.DUPLICATE.name().equals(twin.getStatus())) return false;
        if (row.getBrokerage() == null || !row.getBrokerage().equals(twin.getBrokerage())) return false;
        if (row.getIssuedOn() == null || !row.getIssuedOn().equals(twin.getIssuedOn())) return false;
        if (row.getTargetPrice() == null || twin.getTargetPrice() == null
                || Math.abs(row.getTargetPrice() - twin.getTargetPrice()) > 0.005) return false;
        boolean sameHeadline = row.getHeadlineId() != null && row.getHeadlineId().equals(twin.getHeadlineId());
        boolean samePdf = row.getSourceUrl() != null && !row.getSourceUrl().isBlank()
                && row.getSourceUrl().equals(twin.getSourceUrl());
        return sameHeadline || samePdf;
    }

    /**
     * Close the wrongly filed copy. It stays under the ticker it was filed under, as the record of
     * what the feed did (SPEC §25.1), with nothing measured against that ticker left on it; what it
     * had marked revised there is reopened, as for a move.
     */
    private Result closeAsDuplicate(AnalystTargetEntity row, AnalystTargetEntity twin, String from, String to) {
        List<Long> restored = new ArrayList<>();
        for (AnalystTargetEntity revised : repository.findBySupersededByTargetId(row.getId())) {
            revised.setStatus(reopenedStatus(revised));
            revised.setSupersededByTargetId(null);
            revised.setSupersededOn(null);
            repository.save(revised);
            restored.add(revised.getId());
        }
        clearMeasurement(row);
        row.setStatus(AnalystTargetStatus.DUPLICATE.name());
        row.setBrokerStatedPrice(null);
        String note = (row.getMatchedOn() == null ? "" : row.getMatchedOn() + " ")
                + "duplicate of #" + twin.getId() + " on " + to + " (B-207)";
        row.setMatchedOn(note.length() <= 200 ? note : note.substring(0, 200));
        repository.save(row);

        log.info("Analyst ledger: target #{} ({} {}) on {} closed as a duplicate of #{} on {}; reopened {} (B-207)",
                row.getId(), row.getBrokerage(), row.getTargetPrice(), from, twin.getId(), to, restored);
        return new Result(row.getId(), Outcome.CLOSED_AS_DUPLICATE, from, to, restored,
                "Target #" + row.getId() + " is the same note as #" + twin.getId() + ", already filed under " + to
                        + ". It is closed as a duplicate: kept on the record under " + from
                        + ", never measured and left out of every count." + (restored.isEmpty() ? ""
                        : " Reopened " + restored + ", which it had wrongly marked as revised."));
    }

    /**
     * Back to where it stood before it was wrongly marked revised: open, and priced if it had
     * been priced. A reopened call past its date is resolved by the next pass at its horizon.
     * Pure.
     */
    static String reopenedStatus(AnalystTargetEntity revised) {
        return revised.getPriceAtCall() != null
                ? AnalystTargetStatus.PENDING.name()
                : AnalystTargetStatus.UNPRICED.name();
    }

    /** Everything the outcome pass wrote, measured against the wrong stock. Pure. */
    static void clearMeasurement(AnalystTargetEntity row) {
        row.setStatus(AnalystTargetStatus.UNPRICED.name());
        row.setPriceAtCall(null);
        row.setNiftyAtCall(null);
        row.setUpsidePctAtCall(null);
        row.setDirection(null);
        row.setReachedOn(null);
        row.setDaysToReach(null);
        row.setSupersededByTargetId(null);
        row.setSupersededOn(null);
        // Null puts it first in the next pass's least-recently-measured order.
        row.setLastMeasuredAt(null);
        row.setLastPrice(null);
        row.setReturnPct(null);
        row.setNiftyReturnPct(null);
        row.setExcessReturnPct(null);
        row.setMaxFavourablePct(null);
    }

    /** Keep how it was matched, and say where it came from. Pure. */
    static String provenance(String matchedOn, String from) {
        String s = (matchedOn == null ? "" : matchedOn + " ") + "refiled from " + from + " (B-200)";
        return s.length() <= 200 ? s : s.substring(0, 200);
    }

    /** "nse:acc " -> "NSE:ACC"; null when blank. Pure. */
    static String normalise(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim().toUpperCase(Locale.ROOT);
        return s.contains(":") ? s : "NSE:" + s;
    }
}
