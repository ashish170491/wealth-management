package com.example.trading.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The one place that says where NSE lives, and the guard that shouts if it moves again (B-191).
 *
 * <p>In November 2026 NSE moved from {@code nseindia.com} to {@code nseindia.in}. The old API host
 * answered every call with a 301 and an <b>empty body</b>. WebClient does not follow redirects and
 * does not treat a 3xx as an error, so each call returned "nothing", which every reader took for
 * "this company has no filings". Seventeen screenings ran on price data alone before anyone looked.
 *
 * <p>{@link #redirectGuard()} turns a redirect to a <i>different host</i> into an exception and one
 * ERROR naming the new address. It deliberately does not follow the redirect: a new address is a
 * change to check once and write here, not something to accept silently. A redirect within the same
 * host is left alone.
 */
@Slf4j
public final class NseHosts {

    /** NSE's website and JSON API. */
    public static final String WEB = "https://www.nseindia.in";

    /** NSE's file archive: XBRL filings, daily delivery file, deal CSVs, the equity list. */
    public static final String ARCHIVE = "https://nsearchives.nseindia.in";

    /** A screening makes thousands of calls; one ERROR per host per hour says it as well. */
    private static final long LOG_EVERY_MS = 60 * 60 * 1000L;

    private static final Map<String, Long> LAST_LOGGED = new ConcurrentHashMap<>();

    private NseHosts() {
    }

    /** Thrown when NSE answers with a redirect to another host. */
    public static class NseMovedException extends RuntimeException {
        public NseMovedException(String message) {
            super(message);
        }
    }

    /** Fails an NSE request that is redirected to another host. Requests to other sites pass through. */
    public static ExchangeFilterFunction redirectGuard() {
        return (request, next) -> next.exchange(request).flatMap(response -> {
            String location = response.headers().asHttpHeaders().getFirst("Location");
            if (!movedElsewhere(request.url(), response.statusCode(), location)) {
                return Mono.just(response);
            }
            String message = "NSE has moved: " + request.url().getHost() + " answered "
                    + response.statusCode().value() + " and points to " + location
                    + ". Nothing can be read from the old address, so every figure from it will be "
                    + "missing. Check the new address is NSE's, then update NseHosts (B-191).";
            logOncePerHour(request.url().getHost(), message);
            return response.releaseBody().then(Mono.error(new NseMovedException(message)));
        });
    }

    /** True when an NSE host redirects to a different host. Pure. */
    static boolean movedElsewhere(URI requested, HttpStatusCode status, String location) {
        if (!status.is3xxRedirection() || location == null || location.isBlank()) return false;
        if (!isNse(requested.getHost())) return false;
        try {
            String target = requested.resolve(location.trim()).getHost();
            return target != null && !target.equalsIgnoreCase(requested.getHost());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static boolean isNse(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        for (String domain : new String[]{"nseindia.com", "nseindia.in", "nse.in"}) {
            if (h.equals(domain) || h.endsWith("." + domain)) return true;
        }
        return false;
    }

    private static void logOncePerHour(String host, String message) {
        long now = System.currentTimeMillis();
        Long previous = LAST_LOGGED.get(host);
        if (previous != null && now - previous < LOG_EVERY_MS) return;
        LAST_LOGGED.put(host, now);
        log.error(message);
    }
}
