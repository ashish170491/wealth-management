package com.example.trading.multibagger;

import com.example.trading.persistence.MultibaggerScoreRepository;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * "The latest screening run", decided once (B-180).
 *
 * <p>{@code multibagger_scores} is keyed by date, and a single-stock screen
 * ({@code GET /api/multibagger/screen/{symbol}}) or a {@code screen-unscored} pass writes its rows
 * under today's date. Before the 14:00 run fills that date in - or for ever, on a weekend or a
 * holiday - the newest date with any rows holds one or two stocks. Every reader that took "the
 * first date with rows" then treated that handful as the whole run: the screener, the under-the-
 * radar list, the sector standing, the theme coverage, the analyst overlap, the weekly report
 * preview, the insider capture list and the freshness strip. The live table holds three such
 * dates: 2026-04-19 (1 row), 2026-05-24 (2) and 2026-08-22 (86).
 *
 * <p><b>The rule</b>: the latest date carrying at least {@link #COMPLETE_SHARE} of the rows of the
 * largest run in the {@link #WINDOW_DAYS}-day window ending at the newest screening date. The same
 * share and window SPEC §57 uses, but the window is anchored on the newest screening date rather
 * than on today, so a run three weeks old after a long holiday is still found rather than
 * answering "nothing" - and a universe that genuinely shrank is not hidden behind an older,
 * larger run (the 82-row runs of March-April 2026 were the full universe then). The window also
 * always includes the date before the newest one, so a single-stock screen that lands first after
 * a gap longer than the fortnight is still measured against the run before it.
 *
 * <p>{@code ValuationGapService} keeps its own copy of this rule on purpose: its constants feed the
 * §57 rule-set fingerprint, which is part of every snapshot's inputs hash (Gotcha 163).
 *
 * <p>Static helpers over the repository the reader already holds, so no reader gains a constructor
 * dependency. The picker itself is pure.
 */
@Slf4j
public final class ScreeningRuns {

    /** A date is a complete run when it carries at least this share of the window's largest run. */
    public static final double COMPLETE_SHARE = 0.90;

    /** The window, in days, ending at the newest screening date. */
    public static final int WINDOW_DAYS = 14;

    /** One screening date and how many rows it holds. */
    public record DateCount(LocalDate date, long rows) {
    }

    private ScreeningRuns() {
    }

    /** Pure: the latest complete run among these dates, or empty when no date has a row. */
    public static Optional<LocalDate> latestComplete(Collection<DateCount> counts) {
        if (counts == null || counts.isEmpty()) return Optional.empty();
        Optional<LocalDate> newest = counts.stream()
                .filter(c -> c.date() != null && c.rows() > 0)
                .map(DateCount::date)
                .max(Comparator.naturalOrder());
        if (newest.isEmpty()) return Optional.empty();
        // The window always reaches back to the date before the newest one, however old: after a
        // gap longer than the fortnight (the live table has one of 33 days) a single-stock screen
        // would otherwise sit alone in its own window and read as 100% of the largest run.
        List<LocalDate> dated = counts.stream()
                .filter(c -> c.date() != null && c.rows() > 0)
                .map(DateCount::date).distinct()
                .sorted(Comparator.reverseOrder()).toList();
        LocalDate fortnight = newest.get().minusDays(WINDOW_DAYS);
        LocalDate previous = dated.size() > 1 ? dated.get(1) : newest.get();
        LocalDate windowStart = previous.isBefore(fortnight) ? previous : fortnight;
        List<DateCount> window = counts.stream()
                .filter(c -> c.date() != null && c.rows() > 0 && !c.date().isBefore(windowStart))
                .toList();
        long max = window.stream().mapToLong(DateCount::rows).max().orElse(0);
        return window.stream()
                .filter(c -> c.rows() >= COMPLETE_SHARE * max)
                .map(DateCount::date)
                .max(Comparator.naturalOrder());
    }

    /**
     * Every screening date with its row count, newest first. Empty when the query fails, logged
     * at WARN, because every caller degrades to "not screened yet" rather than to an error page.
     */
    public static List<DateCount> counts(MultibaggerScoreRepository repo) {
        List<DateCount> out = new ArrayList<>();
        try {
            List<Object[]> rows = repo.findScreeningDateRowCounts();
            if (rows == null) return out;
            for (Object[] r : rows) {
                if (r == null || r.length < 2 || !(r[0] instanceof LocalDate d)) continue;
                long n = r[1] instanceof Number num ? num.longValue() : 0;
                out.add(new DateCount(d, n));
            }
        } catch (Exception e) {
            log.warn("Could not read screening dates ({}). Every screen that shows the latest "
                    + "screening run will read 'not screened yet' until this recovers.", e.getMessage());
            return new ArrayList<>();
        }
        out.sort(Comparator.comparing(DateCount::date).reversed());
        return out;
    }

    /** The latest complete screening run, or empty when nothing has been screened. */
    public static Optional<LocalDate> latestCompleteDate(MultibaggerScoreRepository repo) {
        return latestComplete(counts(repo));
    }

    /**
     * Screening dates newest first, starting at the latest complete run - the newer partial dates
     * are dropped. For readers that walk back from the latest run. Empty when nothing has been
     * screened.
     */
    public static List<LocalDate> datesFromLatestComplete(MultibaggerScoreRepository repo) {
        List<DateCount> all = counts(repo);
        Optional<LocalDate> complete = latestComplete(all);
        if (complete.isEmpty()) return List.of();
        return all.stream().map(DateCount::date)
                .filter(d -> !d.isAfter(complete.get()))
                .toList();
    }
}
