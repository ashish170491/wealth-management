package com.example.trading.integrity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decides whether the morning briefing must open with a data warning (SPEC 44.6, B-194). Pure.
 *
 * <p>In November 2026 every NSE feed died and the Data health screen showed it the same day. Nobody
 * opened that screen for a month, and the daily emails looked normal throughout. This carries the
 * finding to a place that is read.
 *
 * <p><b>It is narrower than the screen on purpose</b>, because an alarm that fires every day is
 * skipped on the day it matters (Gotcha 132). Only two things qualify: a part of the stock score that
 * was not measured across the universe, and a scheduled source that has stopped. A thin shadow signal
 * or a single missed session (which looks the same as a market holiday) stays on the screen.
 *
 * <p><b>Checks that did not run are reported too.</b> Silence has to mean "checked, nothing found".
 */
public final class OutageNotice {

    /** The seven weighted parts of the composite (SPEC 12.5), by coverage signal name. */
    static final Map<String, String> SCORED = scored();

    private static Map<String, String> scored() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("TechnicalMomentum", "Price momentum");
        m.put("VolumeAccumulation", "Trading volume");
        m.put("RelativeStrength", "Strength against the Nifty");
        m.put("PriceStructure", "Price structure");
        m.put("Valuation", "Valuation");
        m.put("InstitutionalInterest", "Institutional holding (FII and DII)");
        m.put("FinancialQuality", "Financial quality");
        return m;
    }

    /**
     * @param scoreParts plain-English lines, one per affected part of the stock score
     * @param sources    one per source that has stopped updating
     * @param unchecked  one per check that could not run
     */
    public record Notice(List<String> scoreParts, List<String> sources, List<String> unchecked) {

        public boolean isEmpty() {
            return scoreParts.isEmpty() && sources.isEmpty() && unchecked.isEmpty();
        }

        /** True when something is known to be broken, as opposed to merely unchecked. */
        public boolean isOutage() {
            return !scoreParts.isEmpty() || !sources.isEmpty();
        }
    }

    private OutageNotice() {
    }

    public static Notice from(List<DataHealth.Finding> findings) {
        if (findings == null || findings.isEmpty()) return checksFailed();

        Map<String, DataHealth.Finding> coverage = new LinkedHashMap<>();
        List<String> sources = new ArrayList<>();
        for (DataHealth.Finding f : findings) {
            if ("coverage".equals(f.check())) {
                coverage.put(f.subject(), f);
            } else if (("freshness".equals(f.check()) || "feed".equals(f.check()))
                    && f.severity() == DataHealth.Severity.PROBLEM) {
                // A failed Kite login is the cause of most of the other stale sources (B-218), so
                // it leads the list rather than sitting among its own symptoms.
                if ("Kite login".equals(f.subject())) {
                    sources.add(0, f.subject() + ": " + f.figure());
                } else {
                    sources.add(f.subject() + ": " + f.figure());
                }
            }
        }

        List<String> parts = new ArrayList<>();
        List<String> unchecked = new ArrayList<>();
        SCORED.forEach((signal, label) -> {
            DataHealth.Finding f = coverage.get(signal);
            if (f == null) {
                unchecked.add(label);
            } else if (f.severity() != DataHealth.Severity.OK) {
                // WATCH counts here: for a scored part it means under 80% of stocks, and no healthy
                // run has read below 94%.
                parts.add(label + ": " + lowerFirst(f.headline()) + " (" + f.figure() + ")");
            }
        });
        return new Notice(List.copyOf(parts), List.copyOf(sources), List.copyOf(unchecked));
    }

    /** The checks themselves failed, which is never the same as finding nothing. */
    public static Notice checksFailed() {
        return new Notice(List.of(), List.of(), List.of("None of the data checks could run"));
    }

    private static String lowerFirst(String s) {
        return s == null || s.isEmpty() ? "" : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }
}
