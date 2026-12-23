package com.example.trading.analyst;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Does a research note's feed id point at the company the note is about? (B-200, SPEC §49.11)
 *
 * <p>The feed files every note under a stock id, and capture trusted it. Some ids are wrong: a
 * one-off note tagged with another company's id ("Buy Thyrocare Technologies" filed under
 * Sandhar's), a row carrying two companies' ids where the first one won, and a note on the company
 * filed under its short-lived rights-entitlement or partly-paid line. Each such row gives one
 * company's target to another company's price, and the scoreboard counts the result. Row 743 was
 * a REACHED for ICICI Securities measured on the wrong stock, and two wrong rows marked genuine
 * calls from the same house as revised.
 *
 * <p>Every note names its company twice, in its heading and in its PDF file name, so the id can be
 * checked against the note itself. The feed's own label for the id ("Sandhar Technol", truncated
 * to about fifteen characters) is the other side of the comparison.
 *
 * <p><b>It refuses; it never re-files.</b> Measured on the 7,894 feed rows on file, re-filing to
 * the company whose label best matches the heading moved Tata Motors' notes to the demerged
 * commercial-vehicle company, Kalpataru Projects to Kalpataru Ltd and L&amp;T Finance to L&amp;T:
 * an old company name now belongs to someone else. A refused note is one lost call; a wrongly
 * re-filed one is a wrong record. The one choice it does make is among a row's <em>own</em> ids,
 * because that picks between the feed's own answers rather than guessing one.
 *
 * <p><b>It refuses only on evidence.</b> A heading that matches no label proves nothing on its
 * own: renames (Zomato under Eternal, Ami Organics under Acutaas) and abbreviations (HPCL, IGL, MCX)
 * all read that way. A refusal needs the heading to name a <em>different</em> company the feed
 * itself knows. On the rows on file that refuses 9 notes, all on the wrong company, plus the 4 on
 * temporary lines, and refuses no genuine note. It is not exhaustive: a label that is just the
 * ticker ("KIOCL") carries no name to compare, so the Indian Oil notes filed under KIOCL pass.
 *
 * <p>Pure: no repository, no clock, no I/O.
 */
public final class FeedSubjectCheck {

    private FeedSubjectCheck() {}

    /** One feed id as the id map knows it. {@code symbol} is the bare NSE tradingsymbol. */
    public record Entry(String scid, String symbol, String label) {}

    public enum Kind {
        /** File under {@link Decision#symbol()}. */
        USE,
        /** The note names another company the feed knows; not filed. */
        REFUSE_OTHER_COMPANY,
        /** The only id is a rights-entitlement or partly-paid line; not filed. */
        REFUSE_TEMPORARY_LINE,
        /** No id resolved; the caller falls back to reading the heading. */
        NO_ID
    }

    /**
     * @param kind    what to do
     * @param entry   the id to file under, when {@code USE}
     * @param subject the company the note names, as read from it; null when it names none
     * @param others  for a refusal, the other listings the note's company matches
     * @param reason  one sentence, for the log
     */
    public record Decision(Kind kind, Entry entry, String subject, List<String> others, String reason) {
        public String symbol() { return entry == null ? null : entry.symbol(); }
    }

    /** Words that name an industry rather than a company, so two companies sharing one prove nothing. */
    private static final Set<String> GENERIC = Set.of(
            "ltd", "limited", "india", "indian", "the", "and", "of", "co", "company", "corp", "corporation",
            "industries", "industry", "ind", "inds", "technologies", "technology", "tech", "pharma", "pharm",
            "pharmaceuticals", "labs", "laboratories", "lab", "bank", "financial", "finance", "fin", "services",
            "capital", "enterprises", "enterprise", "holdings", "international", "intl", "global", "group",
            "products", "systems", "solutions", "infra", "infrastructure", "energy", "power", "motors", "auto",
            "chemicals", "chem", "cements", "cement", "steel", "consumer", "foods", "food", "life", "healthcare",
            "health", "hospitals", "engineering", "eng", "electricals", "electric", "electronics", "housing",
            "investments", "investment", "agro", "textiles", "paper", "sugar", "realty", "properties", "logistics",
            "communications", "media", "entertainment", "insurance", "general", "securities", "exchange",
            "amp", "st", "re", "rs", "bio", "biotech");

    /** Words skipped when reading initials ("Mahindra and Mahindra" is MM, not MAM). */
    private static final Set<String> FILLER = Set.of("and", "of", "the", "ltd", "limited");

    /** Spellings folded together before a prefix comparison: "Dr Reddys Labs" vs "Laboratories". */
    private static final Map<String, String> FOLD = Map.of(
            "laboratories", "labs", "laboratory", "labs",
            "pharmaceuticals", "pharma", "pharmaceutical", "pharma");

    private static final Pattern RATING = Pattern.compile(
            "^\\W*(buy|sell|hold|neutral|accumulat\\w*|reduc\\w*|add|outperform|underperform)\\b\\s*",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HEADING_END = Pattern.compile(";|:|\\btarget\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SLUG = Pattern.compile("(.+?)-\\d{6,9}(-|\\.|$)");
    private static final Pattern SERIES_SUFFIX = Pattern.compile("-(re|be|bz|sm|st|rr|iv)$");

    /**
     * Decide which of a row's ids, if any, the note is filed under.
     *
     * @param heading    the note's published heading
     * @param pdfUrl     the link to the note, whose file name repeats the company
     * @param candidates the row's own ids that resolve to an NSE listing, in feed order
     * @param directory  every id the map has resolved, for the "is it another company?" test
     */
    public static Decision decide(String heading, String pdfUrl, List<Entry> candidates, List<Entry> directory) {
        String subject = headingCompany(heading);
        if (subject == null) subject = slugCompany(pdfUrl);
        if (candidates == null || candidates.isEmpty()) {
            return new Decision(Kind.NO_ID, null, subject, List.of(), "no feed id resolved");
        }

        List<Entry> usable = new ArrayList<>();
        for (Entry c : candidates) if (!temporary(c)) usable.add(c);

        if (subject == null) {
            return usable.isEmpty()
                    ? new Decision(Kind.REFUSE_TEMPORARY_LINE, null, null, List.of(),
                            "the only id is a rights-entitlement or partly-paid line")
                    : new Decision(Kind.USE, usable.get(0), null, List.of(), "the note names no company to check");
        }
        for (Entry c : usable) {
            if (agrees(subject, c.symbol(), c.label())) {
                return new Decision(Kind.USE, c, subject, List.of(), "the id's company matches the note");
            }
        }
        if (usable.isEmpty()) {
            return new Decision(Kind.REFUSE_TEMPORARY_LINE, null, subject, List.of(),
                    "the note is about " + subject + " but its only id is a rights-entitlement or "
                            + "partly-paid line, which a research note is never about");
        }
        boolean anyInformative = false;
        for (Entry c : usable) if (!uninformative(c)) anyInformative = true;
        if (!anyInformative) {
            return new Decision(Kind.USE, usable.get(0), subject, List.of(),
                    "the id's label is only its ticker, so there is no name to compare");
        }

        Set<String> own = new TreeSet<>();
        for (Entry c : candidates) own.add(c.symbol());
        Set<String> others = new TreeSet<>();
        if (directory != null) {
            for (Entry d : directory) {
                if (d.symbol() == null || own.contains(d.symbol()) || temporary(d)) continue;
                if (strongMatch(subject, d.label())) others.add(d.symbol());
            }
        }
        if (!others.isEmpty()) {
            return new Decision(Kind.REFUSE_OTHER_COMPANY, null, subject, List.copyOf(others),
                    "the note is about " + subject + ", which the feed lists as " + String.join(", ", others)
                            + ", not " + usable.get(0).label() + " (" + usable.get(0).symbol() + ")");
        }
        return new Decision(Kind.USE, usable.get(0), subject, List.of(),
                "the names differ but the note names no other company the feed knows (a rename or an abbreviation)");
    }

    // ---- reading the note ------------------------------------------------------------------

    /** "Buy Thyrocare Technologies; target of Rs 650: ICICI Securities" -> "Thyrocare Technologies". */
    static String headingCompany(String heading) {
        if (heading == null || heading.isBlank()) return null;
        String s = RATING.matcher(unescape(heading).trim()).replaceFirst("");
        Matcher end = HEADING_END.matcher(s);
        if (end.find()) s = s.substring(0, end.start());
        s = strip(s, " -,.");
        return s.isEmpty() ? null : s;
    }

    /** ".../20260724075319_Thyrocare-Technologies-2407026-icici.pdf" -> "Thyrocare Technologies". */
    static String slugCompany(String url) {
        if (url == null || url.isBlank()) return null;
        String file = url.substring(url.lastIndexOf('/') + 1).replaceFirst("^\\d{8,14}_", "");
        Matcher m = SLUG.matcher(file);
        if (!m.lookingAt()) return null;
        String s = m.group(1).replace('-', ' ').trim();
        return s.isEmpty() ? null : s;
    }

    /** The feed writes "L&amp;T" and "J B Chemicals &amp; Pharmaceuticals" in its headings. */
    static String unescape(String s) {
        return s.replaceAll("&amp;?", "&").replace("&#39;", "'").replace("&apos;", "'").replace("&quot;", "\"");
    }

    // ---- comparing names -------------------------------------------------------------------

    /** Does the note's company plausibly name this id's company? Generous on purpose: only a disagreement can refuse. */
    static boolean agrees(String subject, String symbol, String label) {
        return looseAgree(subject, label) || symbolAgrees(subject, symbol)
                || abbreviates(label, subject) || abbreviates(subject, label);
    }

    /** One distinctive word in common (by prefix, so a truncated label still matches), or one name is the other's initials. */
    static boolean looseAgree(String a, String b) {
        if (a == null || b == null) return false;
        List<String> wa = words(a), wb = words(b);
        List<String> sa = distinctive(wa), sb = distinctive(wb);
        if (sa.isEmpty() || sb.isEmpty()) { sa = wa; sb = wb; }
        for (String x : sa) {
            for (String y : sb) {
                if (x.equals(y)) return true;
                if (Math.min(x.length(), y.length()) >= 3 && (x.startsWith(y) || y.startsWith(x))) return true;
            }
        }
        String qa = String.join("", wa), qb = String.join("", wb);
        if (qa.length() >= 3 && qb.length() >= 3 && (qa.startsWith(qb) || qb.startsWith(qa))) return true;
        String ia = initials(wa), ib = initials(wb);
        return (qa.length() <= 5 && qa.equals(ib)) || (qb.length() <= 5 && qb.equals(ia));
    }

    /** "ACC" against the ticker ACC, "Indraprastha Gas" against IGL's initials. */
    static boolean symbolAgrees(String subject, String symbol) {
        if (subject == null || symbol == null) return false;
        String s = bare(symbol).toLowerCase(Locale.ROOT);
        s = SERIES_SUFFIX.matcher(s).replaceFirst("");
        if (s.isEmpty()) return false;
        List<String> w = words(subject);
        String sq = String.join("", w);
        if (s.length() >= 3 && (sq.startsWith(first(s, 4)) || (sq.length() >= 3 && s.startsWith(first(sq, 4))))) {
            return true;
        }
        return s.length() <= 5 && initials(w).startsWith(first(s, 3));
    }

    /** Every word of {@code a} is a word of {@code b} (by prefix) or the initials of a run of b's words: "AB Capital" / "Aditya Birla Capital". */
    static boolean abbreviates(String a, String b) {
        if (a == null || b == null) return false;
        List<String> ta = new ArrayList<>(), tb = new ArrayList<>();
        for (String w : foldedWords(a)) if (!FILLER.contains(w)) ta.add(w);
        for (String w : foldedWords(b)) if (!FILLER.contains(w)) tb.add(w);
        if (ta.isEmpty() || tb.isEmpty()) return false;
        for (String x : ta) {
            boolean ok = false;
            for (String y : tb) {
                if (x.equals(y)
                        || (x.length() >= 3 && (y.startsWith(x) || (x.startsWith(y) && y.length() >= 3)))) {
                    ok = true;
                    break;
                }
            }
            if (!ok && x.length() >= 2) {
                for (int i = 0; i < tb.size() && !ok; i++) {
                    StringBuilder run = new StringBuilder();
                    for (int j = i; j < Math.min(tb.size(), i + x.length()); j++) run.append(tb.get(j).charAt(0));
                    if (run.toString().equals(x)) ok = true;
                }
            }
            if (!ok) return false;
        }
        return true;
    }

    /**
     * The feed's label for another id is this company: one squeezed name is a prefix of the other,
     * which is how a label truncated to fifteen characters relates to the full name. Below four
     * characters only an exact match counts, or "ACC" would match every label starting "Acc".
     */
    static boolean strongMatch(String subject, String label) {
        String a = squeeze(subject), b = squeeze(label);
        if (a.isEmpty() || b.isEmpty()) return false;
        String shorter = a.length() <= b.length() ? a : b;
        String longer = shorter == a ? b : a;
        if (shorter.length() < 4) return a.equals(b);
        return longer.startsWith(shorter);
    }

    /**
     * A rights entitlement ({@code -RE}) or a partly-paid line, which a research note is never
     * about. Judged on the symbol: the label "Aditya Birla Re" is Aditya Birla Real Estate.
     */
    static boolean temporary(Entry e) {
        String s = bare(e.symbol());
        if (s.endsWith("-RE")) return true;
        String label = e.label() == null ? "" : e.label().trim().toUpperCase(Locale.ROOT);
        return s.endsWith("PP") && label.endsWith(" PP");
    }

    /** A label that is only the ticker in capitals ("TMPV", "KPIL") names nothing to compare. "Atmastco" does. */
    static boolean uninformative(Entry e) {
        String t = e.label() == null ? "" : e.label().trim();
        if (squeeze(t).isEmpty()) return true;
        return !t.contains(" ") && t.equals(t.toUpperCase(Locale.ROOT)) && squeeze(t).equals(squeeze(e.symbol()));
    }

    // ---- helpers ---------------------------------------------------------------------------

    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        String t = s.toLowerCase(Locale.ROOT).replace("&", " and ").replaceAll("[.'`\u2019]", "");
        for (String w : t.split("[^a-z0-9]+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    private static List<String> foldedWords(String s) {
        List<String> out = new ArrayList<>();
        for (String w : words(s)) {
            if (w.equals("amp")) continue;
            out.add(FOLD.getOrDefault(w, w));
        }
        return out;
    }

    private static String squeeze(String s) {
        return String.join("", foldedWords(s));
    }

    private static List<String> distinctive(List<String> words) {
        List<String> out = new ArrayList<>();
        for (String w : words) if (w.length() >= 2 && !GENERIC.contains(w)) out.add(w);
        return out;
    }

    private static String initials(List<String> words) {
        StringBuilder sb = new StringBuilder();
        for (String w : words) if (!FILLER.contains(w)) sb.append(w.charAt(0));
        return sb.toString();
    }

    private static String bare(String symbol) {
        if (symbol == null) return "";
        int colon = symbol.indexOf(':');
        return (colon >= 0 ? symbol.substring(colon + 1) : symbol).trim().toUpperCase(Locale.ROOT);
    }

    private static String first(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n);
    }

    private static String strip(String s, String chars) {
        int a = 0, b = s.length();
        while (a < b && chars.indexOf(s.charAt(a)) >= 0) a++;
        while (b > a && chars.indexOf(s.charAt(b - 1)) >= 0) b--;
        return s.substring(a, b);
    }
}
