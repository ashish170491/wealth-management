package com.example.trading.marketdata;

import com.example.trading.broker.BrokerClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service for fetching and caching live market data.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class MarketDataService {

    private final BrokerClient brokerClient;

    // Thread-safe cache for last fetched prices
    private final Map<String, Double> priceCache = new ConcurrentHashMap<>();

    // NOTE: there is deliberately no candle cache here (B-049). One existed, was written on
    // every fetch and read by nothing — "update cache for reference", never referenced. That
    // made it a pure leak: Stage A of the universe scan fetches ~1,600 symbols x 400 daily
    // candles in one pass, and every one of those series was retained for the life of the
    // JVM. Callers that want candle reuse cache their own (see RecommendationAccuracyService,
    // which keys by symbol and bounds itself to a run).

    /** Why a price could not be found (B-095). Only {@link #EMPTY_ANSWER} is evidence about the symbol. */
    public enum PriceFailure {
        /** Kite answered {@code {status=success, data={}}}: it does not know this symbol (renamed, delisted, retired). */
        EMPTY_ANSWER,
        /** The request failed: network, DNS, gateway error, retries exhausted, or a dead session. The symbol was not checked. */
        UNREACHABLE,
        /** Kite answered, but not in a shape that carries a price: keyed differently, or no usable last_price. */
        MALFORMED
    }

    /**
     * A price, or the reason there is none. {@code price} is null (never 0) when {@code failure} is set;
     * {@code detail} names the cause in words (the exception message for {@link PriceFailure#UNREACHABLE},
     * which is how a dead Kite session is named rather than given a kind of its own).
     */
    public record PriceLookup(Double price, PriceFailure failure, String detail) {
        public boolean found() { return price != null && price > 0; }
        /** The {@link #getCurrentPrice} contract: 0.0 for "no price", never null (Gotcha 22). */
        public double priceOrZero() { return found() ? price : 0.0; }
        static PriceLookup of(double price) { return new PriceLookup(price, null, null); }
        static PriceLookup failed(PriceFailure failure, String detail) { return new PriceLookup(null, failure, detail); }
    }

    /**
     * Gets the current price for a symbol.
     * If not in cache, it fetches from the broker.
     *
     * <p>Returns 0.0, never null, when there is no price (Gotcha 22). Use {@link #priceLookup} when the
     * caller must tell the investor <i>why</i> there is no price (B-095).
     */
    public Double getCurrentPrice(String symbol) {
        return priceLookup(symbol).priceOrZero();
    }

    /**
     * The same lookup as {@link #getCurrentPrice}, with the same cache, but keeping the cause of a failure
     * (B-095): a broker outage must not be reported as a wrong symbol.
     */
    public PriceLookup priceLookup(String symbol) {
        Double cached = priceCache.get(symbol);
        if (cached != null && cached > 0) {
            return PriceLookup.of(cached);
        }

        log.info("Price cache miss for {}. Fetching from broker.", symbol);
        PriceLookup result = fetchPriceLookup(symbol);

        // Only cache a real price. This used to be computeIfAbsent, which cached the 0.0
        // that fetchLatestPrice returns on failure — permanently, for the JVM's lifetime
        // (B-022). One failed lookup early in the day meant every later caller got 0.0
        // back with no broker call and no log line, which is what made the SECTOR_REVERSAL
        // outcome failure invisible for four months.
        if (result.found()) {
            priceCache.put(symbol, result.price());
        }
        return result;
    }

    /**
     * Force refreshes the price for a symbol and updates the cache.
     */
    public Double refreshPrice(String symbol) {
        Double latestPrice = fetchLatestPrice(symbol);
        priceCache.put(symbol, latestPrice);
        return latestPrice;
    }

    /**
     * Gets recent candle data for a symbol.
     * Always fetches fresh data to ensure real-time candles for intraday strategies.
     */
    public List<Map<String, Object>> getRecentCandles(String symbol, String interval, String from, String to) {
        log.debug("Fetching fresh candle data for {} ({})", symbol, interval);
        return brokerClient.getHistoricalData(symbol, interval, from, to);
    }

    /**
     * Clears all caches.
     */
    public void clearCache() {
        log.info("Clearing price cache.");
        priceCache.clear();
    }

    /**
     * Fetches the last traded price, or {@code 0.0} when it cannot be determined.
     *
     * <p><b>Contract:</b> returns {@code 0.0} — never {@code null} — on every failure path.
     * Callers must treat {@code <= 0} as "no price", never as a real quote. The zero is kept
     * (rather than the more honest {@code null}) because 113 of the 125 {@code getCurrentPrice}
     * call sites dereference the result directly and would NPE; changing the contract is a
     * separate refactor, tracked in B-027.
     *
     * <p><b>Every failure is logged</b> (B-027). Previously the empty-payload branch fell
     * through to {@code return 0.0} in total silence, so a permanently delisted symbol was
     * indistinguishable from a transient blip. Six dead tickers burned 152 quote calls per
     * outcome run for months without a single log line. Per CLAUDE.md gotcha #15, a failure
     * path must never degrade quietly into a value downstream code can mistake for data.
     */
    private Double fetchLatestPrice(String symbol) {
        return fetchPriceLookup(symbol).priceOrZero();
    }

    /** One broker call, every failure logged and classified (B-027, B-095). Never caches. */
    private PriceLookup fetchPriceLookup(String symbol) {
        Map<String, Object> quote;
        try {
            quote = brokerClient.getQuote(symbol);
        } catch (Exception e) {
            log.error("Error fetching latest price for {}: {}", symbol, e.getMessage());
            return PriceLookup.failed(PriceFailure.UNREACHABLE,
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
        if (quote == null) {
            log.warn("No price for {}: broker returned no quote at all.", symbol);
            return PriceLookup.failed(PriceFailure.MALFORMED, "the broker returned no quote at all");
        }
        Object rawData = quote.get("data");
        if (rawData != null && !(rawData instanceof Map)) {
            log.warn("No price for {}: quote payload 'data' was not an object.", symbol);
            return PriceLookup.failed(PriceFailure.MALFORMED, "the quote payload was not in the expected shape");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) rawData;
        if (data == null || data.isEmpty()) {
            // Kite answers {status=success, data={}} for a symbol it cannot resolve —
            // delisted, renamed, or carrying an NSE trading-series suffix (gotcha #13/#14).
            log.warn("No price for {}: broker returned an empty quote payload. The symbol is "
                    + "likely delisted or renamed — verify it before leaving it in a pool.", symbol);
            return PriceLookup.failed(PriceFailure.EMPTY_ANSWER, "the broker has no instrument by this name");
        }
        if (!data.containsKey(symbol)) {
            log.warn("No price for {}: quote payload present but keyed differently (keys={}).",
                    symbol, data.keySet());
            return PriceLookup.failed(PriceFailure.MALFORMED,
                    "the quote came back under a different name (" + data.keySet() + ")");
        }
        Object symbolData = data.get(symbol);
        Object lastPrice = symbolData instanceof Map<?, ?> m ? m.get("last_price") : null;
        if (lastPrice == null) {
            log.warn("No price for {}: quote returned but last_price was absent.", symbol);
            return PriceLookup.failed(PriceFailure.MALFORMED, "the quote carried no last_price");
        }
        double price;
        try {
            price = Double.parseDouble(String.valueOf(lastPrice));
        } catch (NumberFormatException e) {
            log.warn("No price for {}: last_price '{}' is not a number.", symbol, lastPrice);
            return PriceLookup.failed(PriceFailure.MALFORMED, "the quote's last_price was not a number");
        }
        if (price <= 0) {
            log.warn("No price for {}: last_price was {}.", symbol, price);
            return PriceLookup.failed(PriceFailure.MALFORMED, "the quote's last_price was " + price);
        }
        return PriceLookup.of(price);
    }
}
