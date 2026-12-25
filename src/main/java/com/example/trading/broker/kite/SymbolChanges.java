package com.example.trading.broker.kite;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ticker changes that Kite cannot see, kept by hand in {@code kite-symbol-changes.csv} (B-206).
 *
 * <p>The app keeps every pick, analyst target and screening row under the ticker it had at the
 * time. When NSE renames or retires a ticker, Kite simply stops knowing the old one, so every job
 * that still prices an old row - the 13:20 analyst pass, the Friday accuracy email - logged an
 * ERROR for it on every run. ICICIPRULI did this daily from October although the company still
 * trades, as ICICILIFE.
 *
 * <p>This is not the guess Gotcha 14 forbids. A row exists only after the change was checked
 * against NSE's own equity list, and a rename is honoured only when the ISIN is unchanged and no
 * demerger came with it - otherwise the new ticker carries only part of the old share and a return
 * measured on it would be wrong. Anything else is RETIRED: "no price", said once, instead of an
 * ERROR every run.
 *
 * <p>Pure and static, loaded once. A malformed line stops the load with its line number.
 */
public final class SymbolChanges {

    static final String RESOURCE = "kite-symbol-changes.csv";

    public enum Kind { RENAMED, RETIRED }

    /** One checked ticker change. {@code newSymbol} is null for a retired ticker. */
    public record Change(String oldSymbol, String newSymbol, Kind kind, String isin, String evidence) {
        public boolean retired() {
            return kind == Kind.RETIRED;
        }
    }

    private static final Map<String, Change> CHANGES = load(RESOURCE);

    private SymbolChanges() {
    }

    /** The checked change for {@code symbol}, or null when there is none. */
    public static Change lookup(String symbol) {
        return symbol == null ? null : CHANGES.get(symbol);
    }

    static Map<String, Change> all() {
        return CHANGES;
    }

    static Map<String, Change> load(String resource) {
        InputStream in = SymbolChanges.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new IllegalStateException(resource + " is missing from the classpath (B-206)");
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return parse(reader.lines().toList(), resource);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + resource, e);
        }
    }

    static Map<String, Change> parse(List<String> lines, String source) {
        Map<String, Change> out = new LinkedHashMap<>();
        boolean header = false;
        int lineNo = 0;
        for (String raw : lines) {
            lineNo++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (!header) {
                if (!line.equals("old,new,kind,isin,evidence")) {
                    throw new IllegalStateException(source + " line " + lineNo
                            + ": expected the header 'old,new,kind,isin,evidence', found '" + line + "'");
                }
                header = true;
                continue;
            }
            String[] f = line.split(",", 5);
            if (f.length < 5 || f[4].isBlank()) {
                throw new IllegalStateException(source + " line " + lineNo + ": five fields needed, the last "
                        + "being the evidence - a change nobody can trace back is a guess");
            }
            String oldSymbol = f[0].strip();
            String newSymbol = f[1].strip().isEmpty() ? null : f[1].strip();
            Kind kind;
            try {
                kind = Kind.valueOf(f[2].strip());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(source + " line " + lineNo + ": kind must be RENAMED or RETIRED");
            }
            String isin = f[3].strip().isEmpty() ? null : f[3].strip();
            if (!oldSymbol.contains(":")) {
                throw new IllegalStateException(source + " line " + lineNo + ": '" + oldSymbol
                        + "' needs its exchange prefix, e.g. NSE:" + oldSymbol);
            }
            if (kind == Kind.RENAMED && (newSymbol == null || isin == null)) {
                throw new IllegalStateException(source + " line " + lineNo
                        + ": a RENAMED row needs the new ticker and the ISIN both share");
            }
            if (kind == Kind.RETIRED && newSymbol != null) {
                throw new IllegalStateException(source + " line " + lineNo
                        + ": a RETIRED row names no new ticker - if one carries the whole share, it is RENAMED");
            }
            if (out.put(oldSymbol, new Change(oldSymbol, newSymbol, kind, isin, f[4].strip())) != null) {
                throw new IllegalStateException(source + " line " + lineNo + ": " + oldSymbol + " is listed twice");
            }
        }
        return Collections.unmodifiableMap(out);
    }
}
