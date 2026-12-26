package com.example.trading.broker.kite;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pins the retry of Kite gateway failures on reads (B-205).
 *
 * <p>Every read handler turned an HTTP error into a plain RuntimeException, so the retry filter -
 * written to retry 401 and 429 - never matched anything but a network error, and a single 504 was
 * final. On 22, 23 and 24 December the 15:00 watchlist run lost STARHEALTH to one 504 each day;
 * on 24 December the holdings analysis lost TCS, HINDALCO, CPPLUS and MARKSANS the same way.
 */
class KiteGatewayRetryTest {

    private static final String QUOTE_OK =
            "{\"status\":\"success\",\"data\":{\"NSE:TCS\":{\"instrument_token\":2953217,\"last_price\":3200.0}}}";
    private static final String CANDLES_OK =
            "{\"status\":\"success\",\"data\":{\"candles\":[[\"2026-12-24T00:00:00+0530\",1,2,0.5,1.5,100]]}}";
    private static final String GATEWAY_BODY =
            "{\"status\":\"error\",\"message\":\"Request failed (kt-common).\",\"data\":null,\"error_type\":\"NetworkException\"}";

    /** A Kite that answers each request path from its own queue of (status, body), recording the order. */
    private static KiteBrokerClient kite(Map<String, Deque<Object[]>> script, List<String> calls) {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request -> {
            String path = request.url().getPath();
            String key = path.startsWith("/instruments/historical") ? "historical" : path.substring(1);
            calls.add(key);
            Deque<Object[]> q = script.get(key);
            Object[] next = q.size() > 1 ? q.poll() : q.peek();
            return Mono.just(ClientResponse.create((HttpStatus) next[0])
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .body((String) next[1]).build());
        });
        return new KiteBrokerClient(new KiteConfig(), builder);
    }

    private static Deque<Object[]> answers(Object[]... a) {
        return new ArrayDeque<>(List.of(a));
    }

    @Test
    @DisplayName("A 504 on a read is retried, and the retry's answer is returned")
    void gatewayTimeoutIsRetried() {
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        KiteBrokerClient k = kite(Map.of(
                "quote", answers(new Object[]{HttpStatus.OK, QUOTE_OK}),
                "historical", answers(new Object[]{HttpStatus.GATEWAY_TIMEOUT, GATEWAY_BODY},
                        new Object[]{HttpStatus.OK, CANDLES_OK})), calls);
        assertThat(k.getHistoricalData("NSE:TCS", "day", "2026-12-01", "2026-12-24")).hasSize(1);
        assertThat(calls).containsExactly("quote", "historical", "historical");
    }

    @Test
    @DisplayName("A gateway failure that persists is given up after two retries, with the original message")
    void persistentGatewayFailureGivesUp() {
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        KiteBrokerClient k = kite(Map.of(
                "quote", answers(new Object[]{HttpStatus.OK, QUOTE_OK}),
                "historical", answers(new Object[]{HttpStatus.SERVICE_UNAVAILABLE, GATEWAY_BODY})), calls);
        // Callers log e.getMessage(); "Retries exhausted: 2/2" would name no cause at all.
        assertThatThrownBy(() -> k.getHistoricalData("NSE:TCS", "day", "2026-12-01", "2026-12-24"))
                .hasMessageStartingWith("Historical fetch failed");
        assertThat(calls.stream().filter("historical"::equals).count())
                .isEqualTo(1 + KiteBrokerClient.GATEWAY_RETRIES);
    }

    @Test
    @DisplayName("A 400 is final: asking again cannot change the answer")
    void clientErrorIsNotRetried() {
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        KiteBrokerClient k = kite(Map.of(
                "quote", answers(new Object[]{HttpStatus.OK, QUOTE_OK}),
                "historical", answers(new Object[]{HttpStatus.BAD_REQUEST,
                        "{\"status\":\"error\",\"message\":\"invalid from date\",\"error_type\":\"InputException\"}"})), calls);
        assertThatThrownBy(() -> k.getHistoricalData("NSE:TCS", "day", "x", "y"));
        assertThat(calls).containsExactly("quote", "historical");
    }

    @Test
    @DisplayName("A rate-limit refusal (429) on a read is retried - before B-205 that branch could never match")
    void rateLimitIsRetried() {
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        KiteBrokerClient k = kite(Map.of(
                "quote", answers(new Object[]{HttpStatus.TOO_MANY_REQUESTS, "{\"status\":\"error\"}"},
                        new Object[]{HttpStatus.OK, QUOTE_OK})), calls);
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) k.getQuote("NSE:TCS").get("data");
        assertThat(data).containsKey("NSE:TCS");
        assertThat(calls).containsExactly("quote", "quote");
    }

    @Test
    @DisplayName("A write that times out at the gateway is never retried: it may already have been carried out")
    void writeIsNeverRetriedOnGatewayFailure() {
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        KiteBrokerClient k = kite(Map.of(
                "orders/regular", answers(new Object[]{HttpStatus.GATEWAY_TIMEOUT, GATEWAY_BODY})), calls);
        assertThatThrownBy(() -> k.placeOrder(Map.of("tradingsymbol", "TCS", "quantity", 1)));
        assertThat(calls).containsExactly("orders/regular");
    }

    @Test
    @DisplayName("The rule itself: gateway statuses only on reads, 401/429 always, other statuses never")
    void retryRule() {
        assertThat(KiteBrokerClient.isRetryable(new KiteBrokerClient.KiteHttpException(504, "x"))).isTrue();
        assertThat(KiteBrokerClient.isRetryable(new KiteBrokerClient.KiteHttpException(502, "x"))).isTrue();
        assertThat(KiteBrokerClient.isRetryable(new KiteBrokerClient.KiteHttpException(429, "x"))).isTrue();
        assertThat(KiteBrokerClient.isRetryable(new KiteBrokerClient.KiteHttpException(500, "x"))).isFalse();
        assertThat(KiteBrokerClient.isRetryable(new KiteBrokerClient.KiteHttpException(403, "TokenException"))).isFalse();
        assertThat(KiteBrokerClient.isRetryable(new RuntimeException("Order placement failed: 504"))).isFalse();
        assertThat(KiteBrokerClient.isGatewayRetry(new KiteBrokerClient.KiteHttpException(429, "x"))).isFalse();
    }
}
