package com.example.trading.holdings;

import com.example.trading.ai.NseDataService.EquityListing;

import java.util.List;

/**
 * Is this holding listed on NSE at all? (B-195)
 *
 * <p>The screening asks for every holding as {@code NSE:TICKER}, because its history and all its
 * accounts come from NSE. That is right for a BSE-held position in a company listed on both, and
 * wrong for a company listed on BSE alone: National Stock Exchange of India Ltd cannot list on
 * itself, so {@code NSE:NSE} never had a price.
 *
 * <p>Such a holding is left <b>unscored, with the reason shown</b>, not scored under its BSE
 * symbol. NSE publishes no filings for it, so a score would rest on share price alone - the fault
 * B-193 removed eighteen screening runs for.
 */
public final class NseListing {

    /** NSE lists about 2,650 equities. Anything far below that is a broken download, not an answer. */
    static final int MIN_PLAUSIBLE_LIST = 1_000;

    private NseListing() {}

    /**
     * @return true or false when NSE's own list settles it; null when it cannot be told, which
     *         callers must treat as "carry on as before", never as "not listed"
     */
    public static Boolean isListed(String symbol, String isin, List<EquityListing> equityList) {
        if (symbol == null || symbol.isBlank()) return null;
        String s = symbol.trim().toUpperCase(java.util.Locale.ROOT);
        if (s.startsWith("NSE:")) return true; // the broker holds it on NSE, SME board included
        if (!s.startsWith("BSE:")) return null;
        if (equityList == null || equityList.size() < MIN_PLAUSIBLE_LIST) return null;
        String base = SymbolVariants.base(s);
        for (EquityListing l : equityList) {
            // ISIN first: it is the company's identity, and tickers can differ between exchanges.
            if (isin != null && !isin.isBlank() && isin.trim().equalsIgnoreCase(l.isin())) return true;
            if (base.equalsIgnoreCase(l.symbol())) return true;
        }
        return false;
    }
}
