package com.example.trading.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * B-191: NSE moved to nseindia.in and the old host answered every API call with an empty 301. The
 * app read that as "no filings" for 17 screenings. A move must now fail, and fail loudly.
 */
class NseHostsTest {

    /** A client whose server answers every request with this status and Location. */
    private static WebClient answering(HttpStatus status, String location) {
        return WebClient.builder()
                .exchangeFunction(request -> {
                    ClientResponse.Builder b = ClientResponse.create(status);
                    if (location != null) b.header("Location", location);
                    return Mono.just(b.build());
                })
                .filter(NseHosts.redirectGuard())
                .build();
    }

    private static String get(WebClient client, String url) {
        return client.get().uri(URI.create(url)).retrieve().bodyToMono(String.class).block();
    }

    @Test
    @DisplayName("The live case: a 301 to nseindia.in fails and names the new address")
    void aMoveFailsAndNamesTheNewAddress() {
        WebClient c = answering(HttpStatus.MOVED_PERMANENTLY, "https://www.nseindia.in/api/fiidiiTradeReact");
        assertThatThrownBy(() -> get(c, "https://www.nseindia.com/api/fiidiiTradeReact"))
                .isInstanceOf(NseHosts.NseMovedException.class)
                .hasMessageContaining("https://www.nseindia.in/api/fiidiiTradeReact")
                .hasMessageContaining("www.nseindia.com");
    }

    @Test
    @DisplayName("A redirect within the same host is not a move")
    void sameHostRedirectIsLeftAlone() {
        assertThat(get(answering(HttpStatus.FOUND, "/home"), "https://www.nseindia.in/")).isNull();
        assertThat(get(answering(HttpStatus.FOUND, "https://www.nseindia.in/home"), "https://www.nseindia.in/")).isNull();
    }

    @Test
    @DisplayName("Other sites may redirect wherever they like (Kite's login does)")
    void otherSitesAreNotGuarded() {
        assertThat(get(answering(HttpStatus.FOUND, "https://localhost/?request_token=x"),
                "https://kite.zerodha.com/connect/finish")).isNull();
        assertThat(NseHosts.isNse("notnseindia.com")).isFalse();
        assertThat(NseHosts.isNse("nsearchives.nseindia.in")).isTrue();
    }

    @Test
    @DisplayName("An ordinary answer passes through")
    void okPassesThrough() {
        assertThat(get(answering(HttpStatus.OK, null), "https://www.nseindia.in/api/x")).isNull();
    }

    @Test
    @DisplayName("Every shared client carries the guard")
    void theSharedBuilderCarriesTheGuard() {
        WebClient c = JvmDns.webClientBuilder()
                .exchangeFunction(r -> Mono.just(ClientResponse.create(HttpStatus.MOVED_PERMANENTLY)
                        .header("Location", "https://example.org/").build()))
                .build();
        assertThatThrownBy(() -> get(c, NseHosts.WEB + "/api/x")).isInstanceOf(NseHosts.NseMovedException.class);
    }

    /** A second copy of the address is how one client keeps calling the old host after the next move. */
    @Test
    @DisplayName("NSE's address is written in NseHosts and nowhere else")
    void theAddressIsWrittenOnce() throws IOException {
        List<String> offenders;
        try (Stream<Path> files = Files.walk(Path.of("src/main"))) {
            offenders = files
                    .filter(p -> p.toString().endsWith(".java") || p.toString().endsWith(".yml"))
                    .filter(p -> !p.endsWith("NseHosts.java"))
                    .filter(p -> {
                        try {
                            return Files.readString(p).lines().map(String::trim)
                                    .filter(l -> !l.startsWith("*") && !l.startsWith("//") && !l.startsWith("#"))
                                    .anyMatch(l -> l.matches(".*https?://[a-z.]*(nseindia\\.(com|in)|nse\\.in).*"));
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .map(Path::toString).toList();
        }
        assertThat(offenders).isEmpty();
    }
}
