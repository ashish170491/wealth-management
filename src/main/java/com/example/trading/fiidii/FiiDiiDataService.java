package com.example.trading.fiidii;

import com.example.trading.fiidii.FiiDiiDTO.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service to fetch FII/DII data from NSE APIs.
 * 
 * Data Sources:
 * - Daily FII/DII activity: /api/fiidiiTradeReact
 * - Large deals (bulk + block + short): /api/snapshot-capital-market-largedeal
 *   (NSE retired the standalone /api/bulk-deal and /api/block-deal endpoints; both
 *    were 404'ing before the switchover. This consolidated endpoint returns
 *    BULK_DEALS_DATA / BLOCK_DEALS_DATA / SHORT_DEALS_DATA arrays in one payload.)
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FiiDiiDataService {

    private final FiiDiiConfig config;
    private final ObjectMapper objectMapper;

    private WebClient webClient;
    private String cachedCookies;
    private long cookieExpiry = 0;

    // Cache for daily data
    private final Map<LocalDate, DailyActivity> dailyCache = new ConcurrentHashMap<>();
    private final Map<LocalDate, List<InstitutionalDeal>> dealsCache = new ConcurrentHashMap<>();

    /** Figures the investor entered by hand ({@link #updateRealData}). Nothing is pre-loaded (B-192). */
    private final Map<LocalDate, DailyActivity> enteredByHand = new ConcurrentHashMap<>();

    private static final DateTimeFormatter NSE_DATE_FORMAT = DateTimeFormatter.ofPattern("dd-MMM-yyyy");
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.isEmpty()) return v;
        }
        return "";
    }

    /**
     * Manually update real FII/DII data (can be called via API).
     */
    public void updateRealData(LocalDate date, double fiiBuy, double fiiSell, double diiBuy, double diiSell) {
        DailyActivity activity = DailyActivity.builder()
                .date(date)
                .fiiBuyValue(fiiBuy)
                .fiiSellValue(fiiSell)
                .fiiNetValue(fiiBuy - fiiSell)
                .diiBuyValue(diiBuy)
                .diiSellValue(diiSell)
                .diiNetValue(diiBuy - diiSell)
                .build();
        enteredByHand.put(date, activity);
        dailyCache.put(date, activity);
        log.info("Updated real FII/DII data for {}: FII Net={}, DII Net={}", 
                date, activity.getFiiNetValue(), activity.getDiiNetValue());
    }

    /**
     * Initialize WebClient with NSE-compatible headers.
     * Note: WebClient automatically handles gzip/deflate decompression.
     */
    private WebClient getWebClient() {
        if (webClient == null) {
            webClient = com.example.trading.config.JvmDns.webClientBuilder()
                    .baseUrl(config.getNseBaseUrl())
                    .defaultHeader(HttpHeaders.USER_AGENT,
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .defaultHeader(HttpHeaders.ACCEPT, "application/json, text/plain, */*")
                    .defaultHeader(HttpHeaders.ACCEPT_LANGUAGE, "en-US,en;q=0.9")
                    .defaultHeader("Referer", config.getNseBaseUrl() + "/")
                    // WebClient auto-decompresses gzip/deflate - don't set Accept-Encoding manually
                    .build();
        }
        return webClient;
    }

    /**
     * Refresh NSE cookies by visiting the main page.
     * NSE requires proper session cookies to access API endpoints.
     */
    private void refreshCookies() {
        if (System.currentTimeMillis() < cookieExpiry && cachedCookies != null) {
            return;
        }

        try {
            log.info("Refreshing NSE session cookies...");
            
            // First, visit the main page to get initial cookies
            getWebClient()
                    .get()
                    .uri("/")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
                    .exchangeToMono(clientResponse -> {
                        List<String> cookies = clientResponse.headers().header(HttpHeaders.SET_COOKIE);
                        if (!cookies.isEmpty()) {
                            // Extract just the cookie name=value pairs
                            StringBuilder cookieBuilder = new StringBuilder();
                            for (String cookie : cookies) {
                                String[] parts = cookie.split(";")[0].split("=", 2);
                                if (parts.length == 2) {
                                    if (cookieBuilder.length() > 0) cookieBuilder.append("; ");
                                    cookieBuilder.append(parts[0]).append("=").append(parts[1]);
                                }
                            }
                            cachedCookies = cookieBuilder.toString();
                            log.debug("Got cookies: {}", cachedCookies);
                        }
                        return clientResponse.bodyToMono(String.class);
                    })
                    .timeout(TIMEOUT)
                    .block();

            // Now visit the FII/DII page to get proper session
            if (cachedCookies != null) {
                getWebClient()
                        .get()
                        .uri("/market-data/foreign-portfolio-investors-fii-participation")
                        .header(HttpHeaders.COOKIE, cachedCookies)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
                        .exchangeToMono(clientResponse -> {
                            List<String> newCookies = clientResponse.headers().header(HttpHeaders.SET_COOKIE);
                            if (!newCookies.isEmpty()) {
                                for (String cookie : newCookies) {
                                    String[] parts = cookie.split(";")[0].split("=", 2);
                                    if (parts.length == 2 && !cachedCookies.contains(parts[0])) {
                                        cachedCookies += "; " + parts[0] + "=" + parts[1];
                                    }
                                }
                            }
                            return clientResponse.bodyToMono(String.class);
                        })
                        .timeout(TIMEOUT)
                        .block();
            }
            
            cookieExpiry = System.currentTimeMillis() + 180_000; // 3 minutes (NSE sessions are short)
            log.info("NSE session cookies refreshed successfully");
        } catch (Exception e) {
            log.warn("Failed to refresh NSE cookies: {}", e.getMessage());
            cachedCookies = null;
        }
    }

    /**
     * One day's FII/DII activity, or <b>null when NSE has not told us</b> (B-192).
     *
     * <p>Null means "not available" and every caller must say so. This method used to fill the gap
     * with random numbers, which were then emailed as "Data Source: NSE India".
     *
     * <p>NSE's feed carries only its <i>latest</i> published day, whatever date is asked for. The
     * answer is therefore returned only when its own date is the date asked for: filing it under
     * another date is how one day's flow became a "5-day trend" of itself five times.
     */
    public DailyActivity fetchDailyActivity(LocalDate date) {
        DailyActivity onRecord = onRecord(date);
        if (onRecord != null) {
            return onRecord;
        }

        DailyActivity latest = fetchLatestPublished();
        if (latest == null) {
            return null; // already logged at ERROR with its cause
        }
        dailyCache.put(latest.getDate(), latest);
        if (!latest.getDate().equals(date)) {
            log.warn("FII/DII for {} is not available: NSE's latest published day is {}. "
                    + "Reported as not available, not filled in.", date, latest.getDate());
            return null;
        }
        log.info("Fetched FII/DII for {}: FII Net={}, DII Net={}",
                date, latest.getFiiNetValue(), latest.getDiiNetValue());
        return latest;
    }

    /** What is already held for a date (entered by hand, or fetched this session), or null. No network. */
    private DailyActivity onRecord(LocalDate date) {
        DailyActivity entered = enteredByHand.get(date);
        return entered != null ? entered : dailyCache.get(date);
    }

    /** NSE's latest published day, carrying its own date, or null when it could not be read. */
    DailyActivity fetchLatestPublished() {
        try {
            // Force refresh cookies for each request
            cachedCookies = null;
            cookieExpiry = 0;
            refreshCookies();
            if (cachedCookies == null || cachedCookies.isEmpty()) {
                log.error("FII/DII not available: NSE gave no session cookies, so the figures could not be requested.");
                return null;
            }

            // IMPORTANT: Don't specify Accept-Encoding manually - let WebClient handle decompression
            String response = getWebClient()
                    .get()
                    .uri("/api/fiidiiTradeReact")
                    .header(HttpHeaders.COOKIE, cachedCookies)
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .header("Connection", "keep-alive")
                    .header("Referer", config.getNseBaseUrl() + "/market-data/foreign-portfolio-investors-fii-participation")
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(TIMEOUT)
                    .block();

            if (response == null || response.isBlank()) {
                log.error("FII/DII not available: NSE returned an empty response.");
                return null;
            }
            if (response.contains("<!DOCTYPE") || response.contains("<html")) {
                log.error("FII/DII not available: NSE returned a web page instead of data.");
                return null;
            }
            DailyActivity activity = parseDailyActivity(response);
            if (activity == null) {
                log.error("FII/DII not available: NSE's response did not carry dated figures for both FII and DII.");
            }
            return activity;
        } catch (Exception e) {
            log.error("FII/DII not available: the request to NSE failed: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Parse NSE FII/DII response.
     * NSE API returns data in format: [{"category":"FII/FPI","date":"28-Jan-2025","buyValue":"12345.67",...}]
     *
     * <p>Null unless both FII and DII are present and the response states one date for them: a
     * missing leg read as 0, and an undated figure filed under the date asked for, are both numbers
     * NSE never published (B-192).
     */
    DailyActivity parseDailyActivity(String response) {
        try {
            log.info("=== RAW NSE FII/DII RESPONSE ===");
            log.info("Full response: {}", response);
            log.info("================================");

            JsonNode root = objectMapper.readTree(response);
            log.info("Parsed JSON root: isArray={}, size={}", root.isArray(), root.isArray() ? root.size() : "N/A");

            double fiiBuy = 0, fiiSell = 0, diiBuy = 0, diiSell = 0;
            Set<LocalDate> dates = new HashSet<>();

            // NSE returns array with separate entries for FII and DII
            if (root.isArray()) {
                for (int i = 0; i < root.size(); i++) {
                    JsonNode node = root.get(i);
                    log.info("Array element [{}]: {}", i, node.toString());

                    String category = node.path("category").asText().toUpperCase();
                    String dateStr = node.path("date").asText();

                    log.info("  Category: '{}', Date: '{}'", category, dateStr);
                    log.info("  Available fields: {}", node.fieldNames());

                    if (dateStr != null && !dateStr.isEmpty()) {
                        LocalDate parsed = parseNseDate(dateStr);
                        if (parsed != null) dates.add(parsed);
                    }

                    if (category.contains("FII") || category.contains("FPI")) {
                        fiiBuy = parseValue(node.path("buyValue").asText());
                        fiiSell = parseValue(node.path("sellValue").asText());
                        log.info("  FII Data - buyValue field: '{}' -> {}, sellValue field: '{}' -> {}",
                                node.path("buyValue").asText(), fiiBuy,
                                node.path("sellValue").asText(), fiiSell);
                    } else if (category.contains("DII")) {
                        diiBuy = parseValue(node.path("buyValue").asText());
                        diiSell = parseValue(node.path("sellValue").asText());
                        log.info("  DII Data - buyValue field: '{}' -> {}, sellValue field: '{}' -> {}",
                                node.path("buyValue").asText(), diiBuy,
                                node.path("sellValue").asText(), diiSell);
                    }
                }
            }
            
            // Also try alternative field names
            if (fiiBuy == 0 && fiiSell == 0 && root.isArray() && root.size() > 0) {
                for (JsonNode node : root) {
                    String category = node.path("category").asText().toUpperCase();
                    log.info("Trying alternative field names for category: {}", category);

                    // Try different field name patterns
                    if (node.has("fii_buy_value")) {
                        fiiBuy = parseValue(node.path("fii_buy_value").asText());
                        fiiSell = parseValue(node.path("fii_sell_value").asText());
                        diiBuy = parseValue(node.path("dii_buy_value").asText());
                        diiSell = parseValue(node.path("dii_sell_value").asText());
                        log.info("Found data with underscore format: FII Buy={}, Sell={}", fiiBuy, fiiSell);
                        break;
                    }
                    if (node.has("fiiBuyValue")) {
                        fiiBuy = parseValue(node.path("fiiBuyValue").asText());
                        fiiSell = parseValue(node.path("fiiSellValue").asText());
                        diiBuy = parseValue(node.path("diiBuyValue").asText());
                        diiSell = parseValue(node.path("diiSellValue").asText());
                        log.info("Found data with camelCase format: FII Buy={}, Sell={}", fiiBuy, fiiSell);
                        break;
                    }

                    // Try checking for gross purchases/sales (NSE common format)
                    if (node.has("grossPurchases") || node.has("gross_purchases")) {
                        String buyField = node.has("grossPurchases") ? "grossPurchases" : "gross_purchases";
                        String sellField = node.has("grossSales") ? "grossSales" : "gross_sales";

                        if (category.contains("FII") || category.contains("FPI")) {
                            fiiBuy = parseValue(node.path(buyField).asText());
                            fiiSell = parseValue(node.path(sellField).asText());
                            log.info("Found FII data with gross format: Buy={}, Sell={}", fiiBuy, fiiSell);
                        } else if (category.contains("DII")) {
                            diiBuy = parseValue(node.path(buyField).asText());
                            diiSell = parseValue(node.path(sellField).asText());
                            log.info("Found DII data with gross format: Buy={}, Sell={}", diiBuy, diiSell);
                        }
                    }
                }
            }

            // CRITICAL: Check if values are suspiciously large (might be in Lakhs instead of Crores)
            // NSE API sometimes returns values in Lakhs, but we need Crores (1 Crore = 100 Lakhs)
            // Typical daily FII/DII activity is 10,000-30,000 Crores = 1,000,000-3,000,000 Lakhs
            // If values > 100,000, they're likely in Lakhs
            boolean valuesInLakhs = (fiiBuy > 100000 || fiiSell > 100000 || diiBuy > 100000 || diiSell > 100000);

            if (valuesInLakhs) {
                log.warn("UNIT CONVERSION: Detected values in LAKHS (FII Buy={}). Converting to CRORES (÷100)", fiiBuy);
                fiiBuy /= 100;
                fiiSell /= 100;
                diiBuy /= 100;
                diiSell /= 100;
                log.info("After conversion - FII Buy={} Cr, Sell={} Cr, DII Buy={} Cr, Sell={} Cr",
                        fiiBuy, fiiSell, diiBuy, diiSell);
            }

            if (dates.size() != 1) {
                log.warn("FII/DII response does not state one date for its figures (found {}); not used", dates);
                return null;
            }
            LocalDate dataDate = dates.iterator().next();

            if ((fiiBuy > 0 || fiiSell > 0) && (diiBuy > 0 || diiSell > 0)) {
                log.info("Successfully parsed FII/DII data: FII Net={} Cr, DII Net={} Cr",
                        (fiiBuy - fiiSell), (diiBuy - diiSell));

                return DailyActivity.builder()
                        .date(dataDate)
                        .fiiBuyValue(fiiBuy)
                        .fiiSellValue(fiiSell)
                        .fiiNetValue(fiiBuy - fiiSell)
                        .diiBuyValue(diiBuy)
                        .diiSellValue(diiSell)
                        .diiNetValue(diiBuy - diiSell)
                        .build();
            }

            log.warn("Could not extract FII/DII values from response");
            return null;

        } catch (Exception e) {
            log.error("Error parsing FII/DII response: {}", e.getMessage(), e);
            return null;
        }
    }

    /**
     * Fetch the NSE consolidated large-deals snapshot once and parse out bulk + block deals.
     * Replaces the legacy /api/bulk-deal and /api/block-deal endpoints (both retired and 404).
     */
    private String fetchLargeDealsSnapshot() {
        refreshCookies();
        try {
            return getWebClient()
                    .get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/snapshot-capital-market-largedeal")
                            .build())
                    .header(HttpHeaders.COOKIE, cachedCookies)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(TIMEOUT)
                    .block();
        } catch (Exception e) {
            log.warn("Failed to fetch large-deals snapshot from NSE: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Fetch bulk deals from NSE.
     */
    public List<InstitutionalDeal> fetchBulkDeals(LocalDate date) {
        log.info("Fetching bulk deals for {}", date);
        String response = fetchLargeDealsSnapshot();
        if (response == null || response.isEmpty()) {
            return new ArrayList<>();
        }
        return parseDeals(response, "BULK", date);
    }

    /**
     * Fetch block deals from NSE.
     */
    public List<InstitutionalDeal> fetchBlockDeals(LocalDate date) {
        log.info("Fetching block deals for {}", date);
        String response = fetchLargeDealsSnapshot();
        if (response == null || response.isEmpty()) {
            return new ArrayList<>();
        }
        return parseDeals(response, "BLOCK", date);
    }

    /**
     * Parse bulk/block deals response. Tolerates both shapes:
     *   legacy:  {"data": [...]}                                                  (old /api/bulk-deal, /api/block-deal)
     *   current: {"BULK_DEALS_DATA": [...], "BLOCK_DEALS_DATA": [...], ...}        (/api/snapshot-capital-market-largedeal)
     * Field names also drifted: clientName→name, quantity→qty, tradedPrice→tradePrice/wghtAvgPrice.
     */
    private List<InstitutionalDeal> parseDeals(String response, String dealType, LocalDate targetDate) {
        List<InstitutionalDeal> deals = new ArrayList<>();
        Map<String, String> sectorMap = config.getSectorMapping().isEmpty()
                ? config.getDefaultSectorMapping()
                : config.getSectorMapping();

        try {
            JsonNode root = objectMapper.readTree(response);

            // New endpoint partitions deals by type; legacy endpoint puts everything under "data".
            JsonNode data;
            String typedKey = "BULK".equalsIgnoreCase(dealType) ? "BULK_DEALS_DATA" : "BLOCK_DEALS_DATA";
            if (root.hasNonNull(typedKey)) {
                data = root.path(typedKey);
            } else {
                data = root.path("data");
            }

            if (data.isArray()) {
                for (JsonNode deal : data) {
                    String symbol = deal.path("symbol").asText();
                    // clientName (legacy) | name (new snapshot)
                    String clientName = firstNonEmpty(deal.path("clientName").asText(), deal.path("name").asText())
                            .toUpperCase();
                    String txnType = deal.path("buySell").asText();
                    // quantity (legacy) | qty (new)
                    long quantity = deal.hasNonNull("quantity") ? deal.path("quantity").asLong()
                            : deal.path("qty").asLong();
                    // Price field has drifted across NSE schema revisions:
                    //   tradedPrice  — original /api/bulk-deal, /api/block-deal (retired)
                    //   tradePrice / wghtAvgPrice — intermediate snapshot shape
                    //   watp — current /api/snapshot-capital-market-largedeal (verified 2026-05-11)
                    // Try them all so a future flip doesn't break us again.
                    double price = deal.hasNonNull("tradedPrice") ? deal.path("tradedPrice").asDouble()
                            : deal.hasNonNull("tradePrice") ? deal.path("tradePrice").asDouble()
                            : deal.hasNonNull("wghtAvgPrice") ? deal.path("wghtAvgPrice").asDouble()
                            : deal.path("watp").asDouble();
                    double value = (quantity * price) / 10_000_000; // Convert to Crores

                    // Skip small deals
                    if (value < 10) continue;

                    // Determine if FII or DII
                    boolean isFII = config.getFiiPatterns().stream()
                            .anyMatch(pattern -> clientName.contains(pattern));
                    boolean isDII = config.getDiiPatterns().stream()
                            .anyMatch(pattern -> clientName.contains(pattern));

                    // Only include institutional deals
                    if (!isFII && !isDII) continue;

                    InstitutionalDeal institutionalDeal = InstitutionalDeal.builder()
                            .date(targetDate)
                            .symbol(symbol)
                            .clientName(clientName)
                            .dealType(dealType)
                            .transactionType(txnType.equalsIgnoreCase("BUY") ? "BUY" : "SELL")
                            .quantity(quantity)
                            .price(price)
                            .value(value)
                            .sector(sectorMap.getOrDefault(symbol, "Others"))
                            .isFII(isFII)
                            .isDII(isDII)
                            .build();

                    deals.add(institutionalDeal);
                }
            }

        } catch (Exception e) {
            log.error("Error parsing {} deals: {}", dealType, e.getMessage());
        }

        log.info("Parsed {} institutional {} deals", deals.size(), dealType);
        return deals;
    }

    /**
     * Fetch all institutional deals (bulk + block) for a date.
     */
    public List<InstitutionalDeal> fetchAllDeals(LocalDate date) {
        // Check cache
        List<InstitutionalDeal> cached = dealsCache.get(date);
        if (cached != null) {
            return cached;
        }

        List<InstitutionalDeal> allDeals = new ArrayList<>();
        allDeals.addAll(fetchBulkDeals(date));
        allDeals.addAll(fetchBlockDeals(date));

        // Sort by value descending
        allDeals.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));

        if (!allDeals.isEmpty()) {
            dealsCache.put(date, allDeals);
        }

        return allDeals;
    }

    /**
     * The last {@code days} trading days that are actually on record, newest first. Usually fewer
     * than asked for: NSE publishes only its latest day and nothing here is stored across restarts,
     * so a caller must compare the size with what it asked for before calling it a trend (B-192).
     */
    public List<DailyActivity> fetchHistoricalData(int days) {
        List<DailyActivity> history = new ArrayList<>();
        LocalDate date = getPreviousTradingDay(LocalDate.now().minusDays(1));

        for (int i = 0; i < days; i++) {
            // Only the newest day can be fetched; asking NSE for an older one returns the newest again.
            DailyActivity activity = i == 0 ? fetchDailyActivity(date) : onRecord(date);
            if (activity != null) {
                history.add(activity);
            }
            date = getPreviousTradingDay(date.minusDays(1));
        }

        return history;
    }

    /**
     * Get the previous trading day (skip weekends).
     */
    public LocalDate getPreviousTradingDay(LocalDate date) {
        LocalDate result = date;
        while (result.getDayOfWeek() == DayOfWeek.SATURDAY || 
               result.getDayOfWeek() == DayOfWeek.SUNDAY) {
            result = result.minusDays(1);
        }
        return result;
    }

    /**
     * Parse NSE date format.
     */
    private LocalDate parseNseDate(String dateStr) {
        if (dateStr == null || dateStr.isEmpty()) return null;
        try {
            return LocalDate.parse(dateStr, NSE_DATE_FORMAT);
        } catch (Exception e) {
            // Try alternative formats
            try {
                return LocalDate.parse(dateStr, DateTimeFormatter.ofPattern("dd-MM-yyyy"));
            } catch (Exception e2) {
                try {
                    return LocalDate.parse(dateStr, DateTimeFormatter.ofPattern("yyyy-MM-dd"));
                } catch (Exception e3) {
                    return null;
                }
            }
        }
    }

    /**
     * Parse value string (handle commas, negative, etc.).
     */
    private double parseValue(String value) {
        if (value == null || value.isEmpty() || value.equals("-")) return 0.0;
        try {
            return Double.parseDouble(value.replaceAll("[,₹]", "").trim());
        } catch (Exception e) {
            return 0.0;
        }
    }

    /**
     * Clear caches (for testing or refresh).
     */
    public void clearCaches() {
        dailyCache.clear();
        dealsCache.clear();
        cachedCookies = null;
        cookieExpiry = 0;
        log.info("FII/DII caches cleared");
    }
}
