package com.example.trading.fundamentals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Write-time checks on one year's share count and face value (B-189, B-176). Pure: no
 * repository, no clock, no I/O.
 *
 * <p><b>Why at write time.</b> Every per-share figure downstream reads {@code share_count}:
 * the dilution flags, the capital-allocation record, and the valuation-gap lens. Two classes
 * of bad row were reaching the table from NSE's own filings:
 * <ul>
 *   <li><b>A row that cannot be a share count on its own</b> (B-189). The filing put the
 *       paid-up capital where the face value belongs, so paid-up / face value came out as
 *       1.000 crore (MTNL, six years at face value 630) or 0.000333 crore (SUNPHARMA at
 *       719,780.9). A face value above Rs 100, or zero, does not occur in this universe; a count
 *       of 0.01 crore (100,000 shares) is too small for any listed company.</li>
 *   <li><b>A one-year spike</b> (B-176). SRF FY2023 reads 0.29642 between two years of 29.642.
 *       Shares in issue do not jump 100x and come back the next year.</li>
 * </ul>
 *
 * <p><b>A refusal stores nothing and guesses nothing</b> (Gotcha 65). The refused figure is
 * returned as null, and the caller's non-null merge (B-046) then leaves whatever the row
 * already held. That also means these checks stop <em>new</em> bad rows only: a malformed row
 * already stored stays until a separate, approved cleanup removes it.
 *
 * <p><b>Known limits.</b> A plausible but wrong face value (PERSISTENT FY2019 reads 20 against
 * 10 everywhere else) passes every check here. The newest year has no following neighbour, so
 * a spike there is accepted until the next year arrives; the valuation-gap lens refuses it in
 * the meantime. A run of identical wrong years (MTNL) is caught only by the self-checks,
 * because nothing changes from one year to the next.
 */
public final class AnnualShareCountCheck {

    private AnnualShareCountCheck() {
    }

    /**
     * Above this many crore, a share count is an absolute number of shares (no listed Indian
     * company has 10^12 shares). On the import path this is a unit to convert; on the XBRL path,
     * which has already divided by 1e7, it is a malformed filing (Gotcha 65).
     */
    public static final double ABSOLUTE_SHARE_COUNT_THRESHOLD = 1_00_000;

    /** Highest face value accepted. Rs 100 is the largest in practical use on NSE. */
    static final double MAX_FACE_VALUE = 100.0;

    /** A count at or below this (100,000 shares) is too small for a listed company. */
    static final double MIN_SHARE_COUNT_CRORE = 0.01;

    /** Neighbours that differ by at most this much agree with each other. */
    static final double NEIGHBOURS_AGREE = 1.10;

    /** A year differing from two agreeing neighbours by at least this factor is a spike. */
    static final double SPIKE_FACTOR = 5.0;

    /** How far either side to look for a usable neighbour, in financial years. */
    static final int NEIGHBOUR_REACH_YEARS = 3;

    /** Where the figure came from; decides what an implausibly large count means. */
    public enum Path { XBRL, IMPORT }

    /** One stored year, as evidence for the year being written. */
    public record Neighbour(int fiscalYear, Double shareCount, Double faceValue) {
    }

    /**
     * What may be stored. A null field means "store nothing for it"; {@code refusals} names
     * every refusal with the figures it was reached on, for the caller's WARN line.
     */
    public record Result(Double shareCount, Double faceValue, List<String> refusals) {
        public boolean refusedAny() {
            return !refusals.isEmpty();
        }
    }

    /**
     * Normalise an imported count to crore (B-046): above the threshold it is an absolute count.
     * Import path only; the XBRL parser writes crore already.
     */
    public static Double normaliseImported(Double value) {
        if (value == null) return null;
        return value > ABSOLUTE_SHARE_COUNT_THRESHOLD ? value / 1_00_00_000.0 : value;
    }

    /**
     * Check one year's figures.
     *
     * @param path       XBRL (screening and backfill) or IMPORT (the user's CSV)
     * @param shareCount the year's count in crore, as the source gave it (already normalised on
     *                   the import path)
     * @param faceValue  the year's face value in rupees, or null when not reported
     * @param previous   the nearest usable stored year before, or null
     * @param next       the nearest usable stored year after, or null
     */
    public static Result check(Path path, Double shareCount, Double faceValue,
                               Neighbour previous, Neighbour next) {
        List<String> refusals = new ArrayList<>();
        Double count = shareCount;
        Double face = faceValue;

        // ---- B-189: on its own.
        if (face != null && !faceValuePlausible(face)) {
            refusals.add("face value " + face + " is not a face value (0 or above Rs "
                    + (int) MAX_FACE_VALUE + "); the filing likely put paid-up capital there,"
                    + " so the share count derived from it (" + count + ") is refused too");
            face = null;
            count = null;
        }
        if (count != null && count <= MIN_SHARE_COUNT_CRORE) {
            refusals.add("share count " + count + " crore is at or below " + MIN_SHARE_COUNT_CRORE
                    + " crore, too small for a listed company");
            count = null;
        }
        if (count != null && count > ABSOLUTE_SHARE_COUNT_THRESHOLD) {
            // The XBRL path has already divided by 1e7. Dividing again would store a figure
            // that looks plausible and is wrong (KAYNES: 0.639 crore against a true ~6.4).
            refusals.add("share count " + count + " crore is above " + (long) ABSOLUTE_SHARE_COUNT_THRESHOLD
                    + " crore" + (path == Path.XBRL ? " on a filing already converted to crore" : ""));
            count = null;
        }

        // ---- B-176: against two agreeing neighbours.
        if (previous != null && next != null) {
            Double prevFace = previous.faceValue();
            Double nextFace = next.faceValue();
            if (face != null && prevFace != null && nextFace != null
                    && same(prevFace, nextFace) && !same(face, prevFace)) {
                // A face value cannot change and change back. A real split persists into the
                // next year, so a middle year out of line with both sides is the defect,
                // whether or not the count moved with it (SUPREMEIND FY2022, APOLLOHOSP FY2025).
                refusals.add("face value " + face + " differs from both FY" + previous.fiscalYear()
                        + " and FY" + next.fiscalYear() + " (" + prevFace + ")");
                face = null;
                if (count != null && !agrees(count, previous.shareCount(), next.shareCount())) {
                    refusals.add("share count " + count + " was derived from that face value and"
                            + " does not match the neighbours (" + previous.shareCount() + ", "
                            + next.shareCount() + ")");
                    count = null;
                }
            }
            Double a = previous.shareCount();
            Double b = next.shareCount();
            if (count != null && a != null && b != null && ratio(a, b) <= NEIGHBOURS_AGREE) {
                double mid = (a + b) / 2.0;
                if (ratio(count, mid) >= SPIKE_FACTOR) {
                    refusals.add("share count " + count + " is a one-year spike between FY"
                            + previous.fiscalYear() + " (" + a + ") and FY" + next.fiscalYear()
                            + " (" + b + ")");
                    count = null;
                }
            }
        }
        return new Result(count, face, Collections.unmodifiableList(refusals));
    }

    /**
     * The nearest stored year on one side of {@code fiscalYear} that can serve as evidence: its
     * own figures must pass the self-checks, or MTNL's run of 1.0-at-630 would be read as a
     * neighbour and make the true year look like a spike.
     *
     * @param after true for the following year, false for the preceding one
     */
    public static Neighbour neighbour(List<AnnualFundamentalsEntity> history, int fiscalYear,
                                      boolean after) {
        Neighbour best = null;
        if (history == null) return null;
        for (AnnualFundamentalsEntity r : history) {
            Integer fy = r.getFiscalYear();
            if (fy == null || fy == fiscalYear) continue;
            int gap = after ? fy - fiscalYear : fiscalYear - fy;
            if (gap <= 0 || gap > NEIGHBOUR_REACH_YEARS) continue;
            if (!usableAsEvidence(r.getShareCount(), r.getFaceValue())) continue;
            if (best == null || gap < Math.abs(best.fiscalYear() - fiscalYear)) {
                best = new Neighbour(fy, r.getShareCount(), r.getFaceValue());
            }
        }
        return best;
    }

    private static boolean usableAsEvidence(Double count, Double face) {
        if (count == null) return false;
        if (face != null && !faceValuePlausible(face)) return false;
        return count > MIN_SHARE_COUNT_CRORE && count <= ABSOLUTE_SHARE_COUNT_THRESHOLD;
    }

    private static boolean faceValuePlausible(double face) {
        return face > 0 && face <= MAX_FACE_VALUE;
    }

    private static boolean agrees(double count, Double a, Double b) {
        return a != null && b != null && ratio(count, a) <= NEIGHBOURS_AGREE
                && ratio(count, b) <= NEIGHBOURS_AGREE;
    }

    private static boolean same(double x, double y) {
        return Math.abs(x - y) < 1e-6;
    }

    /** max/min of two positive figures; infinity when either is not positive. */
    private static double ratio(double x, double y) {
        if (x <= 0 || y <= 0) return Double.POSITIVE_INFINITY;
        return Math.max(x, y) / Math.min(x, y);
    }
}
