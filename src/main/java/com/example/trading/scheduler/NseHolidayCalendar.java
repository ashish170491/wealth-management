package com.example.trading.scheduler;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * NSE's published trading holidays for the equity segment (B-204, SPEC §3.4).
 *
 * <p>Before this existed the app could not tell a market holiday from a trading day, so on
 * 25 December 2026 it would have run every job against a closed market: a screening dated the
 * holiday on the previous day's prices, every pick recorded a second time, and the usual emails.
 * Every scheduled method already calls {@link MarketHoursService#isMarketOpen()} first, so putting
 * the calendar inside that one rule makes all of them skip without touching any of them.
 *
 * <p>The list is a classpath file, {@code nse-trading-holidays.csv}, copied from NSE's own
 * holiday API. Two choices carry the safety:
 * <ul>
 *   <li><b>It never guesses.</b> A year the file does not cover is treated as having no
 *       holidays, which is exactly how the app behaved before. Marking a trading day closed would
 *       silently skip every job for a day; running on a holiday only adds duplicate rows. When the
 *       two failures differ that much, the list holds only what NSE published.</li>
 *   <li><b>It fails loudly on a bad line.</b> A malformed date stops the load with the line
 *       number, the same as {@code MacroExposureMap}. A line skipped quietly would be a holiday
 *       the app runs through, which is the bug this class exists to fix.</li>
 * </ul>
 *
 * <p>Pure and static: {@link MarketHoursService#isMarketOpenAt} is static so the jobs page can
 * ask the same question about past and future fires, and it needs the calendar too.
 */
public final class NseHolidayCalendar {

    static final String RESOURCE = "nse-trading-holidays.csv";

    private static final Calendar DEFAULT = load(RESOURCE);

    private NseHolidayCalendar() {
    }

    /** True when NSE has published {@code date} as a trading holiday for the equity segment. */
    public static boolean isHoliday(LocalDate date) {
        return DEFAULT.holidays().containsKey(date);
    }

    /** NSE's name for the holiday, or empty when {@code date} is not one. */
    public static Optional<String> holidayName(LocalDate date) {
        return Optional.ofNullable(DEFAULT.holidays().get(date));
    }

    /** Every listed holiday, weekends included because NSE lists them. Read-only. */
    public static Set<LocalDate> holidays() {
        return DEFAULT.holidays().keySet();
    }

    /** The years the file says it covers. A year missing here means "unknown", never "no holidays". */
    public static Set<Integer> coveredYears() {
        return DEFAULT.coveredYears();
    }

    /** When the list was copied from NSE, or null if the file does not say. */
    public static LocalDate fetchedOn() {
        return DEFAULT.fetchedOn();
    }

    /** What one load of the file produced. */
    record Calendar(Map<LocalDate, String> holidays, Set<Integer> coveredYears, LocalDate fetchedOn) {
    }

    static Calendar load(String resource) {
        InputStream in = NseHolidayCalendar.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new IllegalStateException(resource + " is missing from the classpath (B-204)");
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return parse(reader.lines().toList(), resource);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + resource, e);
        }
    }

    static Calendar parse(java.util.List<String> lines, String source) {
        Map<LocalDate, String> holidays = new TreeMap<>();
        Set<Integer> covered = new TreeSet<>();
        LocalDate fetched = null;
        boolean header = false;
        int lineNo = 0;
        for (String raw : lines) {
            lineNo++;
            String line = raw.strip();
            if (line.isEmpty()) continue;
            if (line.startsWith("#")) {
                String body = line.substring(1).strip();
                if (body.startsWith("COVERS:")) {
                    for (String y : body.substring("COVERS:".length()).split(",")) {
                        if (!y.isBlank()) covered.add(parseYear(y.strip(), source, lineNo));
                    }
                } else if (body.startsWith("FETCHED:")) {
                    fetched = parseDate(body.substring("FETCHED:".length()).strip(), source, lineNo);
                }
                continue;
            }
            if (!header) {
                if (!line.equals("date,description")) {
                    throw new IllegalStateException(source + " line " + lineNo
                            + ": expected the header 'date,description', found '" + line + "'");
                }
                header = true;
                continue;
            }
            int comma = line.indexOf(',');
            String datePart = comma < 0 ? line : line.substring(0, comma);
            String name = comma < 0 ? "" : line.substring(comma + 1).strip();
            LocalDate date = parseDate(datePart.strip(), source, lineNo);
            if (!covered.contains(date.getYear())) {
                throw new IllegalStateException(source + " line " + lineNo + ": " + date
                        + " is in a year the COVERS line does not list. Add the year to COVERS only "
                        + "once NSE's full list for it is in the file.");
            }
            holidays.put(date, name.isEmpty() ? "NSE holiday" : name);
        }
        return new Calendar(Collections.unmodifiableMap(holidays), Collections.unmodifiableSet(covered), fetched);
    }

    private static LocalDate parseDate(String s, String source, int lineNo) {
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw new IllegalStateException(source + " line " + lineNo + ": '" + s + "' is not a yyyy-MM-dd date");
        }
    }

    private static int parseYear(String s, String source, int lineNo) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(source + " line " + lineNo + ": '" + s + "' is not a year");
        }
    }
}
