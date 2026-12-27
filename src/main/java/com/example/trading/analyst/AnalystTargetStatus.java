package com.example.trading.analyst;

/**
 * What has become of one recorded target (SPEC §49.5).
 *
 * <p><b>The vocabulary contains no instruction to transact</b>, and {@code AnalystSurfaceContractTest}
 * fails if one is added. This is SPEC §20 rule 10: "is it a good time to buy" has exactly one
 * rule table in this app ({@code BuyTimingVerdict}, Gotcha 85), and a ledger of other people's
 * opinions is not allowed to become a second one. Every value below describes what happened to a
 * claim; none of them tells the investor to do anything.
 */
public enum AnalystTargetStatus {

    /**
     * Recorded, priced, and still running. Never counted as met or missed — marking a call missed
     * before its date manufactures a bad record (Gotcha 47).
     */
    PENDING,

    /** The share price touched the target at some point after the call. Records the first day it did. */
    REACHED,

    /** The horizon ran out without the price ever touching the target. */
    MISSED,

    /**
     * The same house published a new target on the same stock before this one resolved.
     *
     * <p>Excluded from the hit rate, because the house withdrew the claim — but counted and
     * published as a revision rate, because a house that revises the week before a deadline would
     * otherwise escape every miss it has ever made.
     */
    SUPERSEDED,

    /**
     * Recorded but not yet measurable: the closing price on the day of the call has not been
     * recovered, so there is no reference point for upside, direction or return.
     *
     * <p>An absence, not a zero. It is never counted in a hit rate, and the screens say
     * "not measured" rather than showing a 0% that would read as a call that went nowhere.
     */
    UNPRICED,

    /**
     * Final: the ticker the call was filed under no longer trades, so it can never be measured.
     * A rename or merger (PEL, GSPL), or a temporary line that has ended (a partly-paid share or a
     * rights entitlement). B-199.
     *
     * <p>Set only by hand, through {@code POST /api/analyst/unpriceable}, and only after the broker
     * has been asked and cannot price the symbol in any series form. Never set automatically,
     * because a feed that is down for a day would otherwise close calls for good (B-054).
     *
     * <p>Not moved to the successor's ticker: a target on Piramal Enterprises is not a target on
     * Piramal Finance (Gotcha 14). Like UNPRICED it is never counted in a hit rate; unlike UNPRICED
     * it is never retried, and it is counted separately so "not yet" and "never" do not read alike.
     */
    UNPRICEABLE,

    /**
     * Final: a second copy of a note already on file under the right company, which the research
     * feed had also filed under the wrong one (B-207). Emkay's "Buy ICICI Pru AMC" sits correctly
     * under ICICIAMC and was also filed under ICICI Prudential Life, where it read as a 730%
     * "upside" on a Rs 460 stock.
     *
     * <p>It cannot be moved, because the right company already holds the same call and moving it
     * would count it twice; it is not UNPRICEABLE, because the ticker trades. So it is closed: kept
     * on the record as filed (SPEC §25.1), never measured, never in a hit rate, never in a coverage
     * count or median, and never shown as a target on the company it was wrongly filed under. Set
     * only by hand, through {@code POST /api/analyst/refile}, and only when the twin is the same
     * note: the same house, target and date, and the same feed headline or PDF.
     *
     * <p>Sixteen characters at most: {@code analyst_targets.status} is {@code varchar(16)}.
     */
    DUPLICATE;

    /** Does a row with this status describe a call on the company it is filed under? Only a duplicate does not. */
    public static boolean counts(String status) {
        return !DUPLICATE.name().equals(status);
    }
}
