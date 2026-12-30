package com.example.trading.broker.kite;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B-218: from 28 to 30 Dec 2026 Kite refused the app's API key. The 09:45 login job recorded a
 * success each day, because it started the login in the background and returned, and every job
 * that needed the broker ran anyway and logged one error per stock. These pin the replacement:
 * a job asks {@code sessionProblem()}, which logs in if it may, waits, and names Kite's reason.
 */
class KiteSessionGuardTest {

    /** Kite's real answer on 30 Dec 2026, as the auth service now carries it. */
    private static final String KITE_REFUSAL = "Auth flow failed with status 400 BAD_REQUEST: Invalid `api_key`.";

    private static TokenManagementService service(KiteAuthService auth, KiteConfig config) {
        TokenManagementService tokens = new TokenManagementService(auth, config);
        tokens.loginRetryBackoff = Duration.ofMillis(1);   // keep the three retries instant
        return tokens;
    }

    @Test
    @DisplayName("A live token answers at once, with no login")
    void liveTokenNeedsNoLogin() {
        KiteAuthService auth = mock(KiteAuthService.class);
        KiteConfig config = new KiteConfig();
        config.setAccessToken("live-token");
        config.setAccessTokenIssuedAt(Instant.now());

        assertThat(service(auth, config).sessionProblem()).isNull();
        verify(auth, never()).automateLogin();
    }

    @Test
    @DisplayName("28-30 Dec: no session and Kite refusing the API key - the job is told why, in Kite's words")
    void refusedLoginIsNamed() {
        KiteAuthService auth = mock(KiteAuthService.class);
        when(auth.automateLogin()).thenReturn(Mono.error(new RuntimeException(KITE_REFUSAL)));
        TokenManagementService tokens = service(auth, new KiteConfig());

        String problem = tokens.sessionProblem(Instant.now(), Duration.ofSeconds(10));

        assertThat(problem).isNotNull()
                .contains("No Kite session")
                .contains("Invalid `api_key`")      // the reason, not "Retries exhausted: 3/3"
                .contains("no restart");
        assertThat(tokens.lastLoginFailureLine()).contains("Invalid `api_key`");
    }

    @Test
    @DisplayName("After the investor fixes the cause, the next job logs in itself and runs - no restart")
    void jobLogsInOnceTheCauseIsFixed() {
        KiteAuthService auth = mock(KiteAuthService.class);
        KiteConfig config = new KiteConfig();
        when(auth.automateLogin()).thenAnswer(inv -> {
            config.setAccessToken("fresh-token");          // what the real auth service does
            config.setAccessTokenIssuedAt(Instant.now());
            return Mono.just("fresh-token");
        });
        TokenManagementService tokens = service(auth, config);

        assertThat(tokens.sessionProblem(Instant.now(), Duration.ofSeconds(10))).isNull();
        assertThat(tokens.lastLoginFailureLine()).isNull();
        verify(auth, times(1)).automateLogin();
    }

    @Test
    @DisplayName("Jobs on the same minute do not each log in: within five minutes of a failed login, no new one starts")
    void failingLoginIsNotRepeatedByEveryJob() {
        KiteAuthService auth = mock(KiteAuthService.class);
        when(auth.automateLogin()).thenReturn(Mono.error(new RuntimeException(KITE_REFUSAL)));
        TokenManagementService tokens = service(auth, new KiteConfig());
        Instant t0 = Instant.now();

        assertThat(tokens.sessionProblem(t0, Duration.ofSeconds(10))).isNotNull();
        assertThat(tokens.sessionProblem(t0.plusSeconds(60), Duration.ofSeconds(10))).isNotNull();
        assertThat(tokens.sessionProblem(t0.plusSeconds(120), Duration.ofSeconds(10))).isNotNull();
        verify(auth, times(1)).automateLogin();

        tokens.sessionProblem(t0.plus(TokenManagementService.RELOGIN_COOLDOWN), Duration.ofSeconds(10));
        verify(auth, times(2)).automateLogin();
    }

    @Test
    @DisplayName("A successful login clears the recorded failure, so the data-health check goes back to OK")
    void successClearsTheFailure() {
        KiteAuthService auth = mock(KiteAuthService.class);
        KiteConfig config = new KiteConfig();
        when(auth.automateLogin())
                .thenReturn(Mono.error(new RuntimeException(KITE_REFUSAL)))
                .thenAnswer(inv -> {
                    config.setAccessToken("fresh-token");
                    config.setAccessTokenIssuedAt(Instant.now());
                    return Mono.just("fresh-token");
                });
        TokenManagementService tokens = service(auth, config);
        Instant t0 = Instant.now();

        tokens.sessionProblem(t0, Duration.ofSeconds(10));
        assertThat(tokens.lastLoginFailureLine()).isNotNull();

        assertThat(tokens.sessionProblem(t0.plus(TokenManagementService.RELOGIN_COOLDOWN),
                Duration.ofSeconds(10))).isNull();
        assertThat(tokens.lastLoginFailureLine()).isNull();
    }

    @Test
    @DisplayName("The 09:45 login job waits for the answer instead of returning before the login has run")
    void loginJobWaitsForTheResult() {
        KiteAuthService auth = mock(KiteAuthService.class);
        KiteConfig config = new KiteConfig();
        when(auth.automateLogin()).thenReturn(Mono.error(new RuntimeException(KITE_REFUSAL))
                .delaySubscription(Duration.ofMillis(300)).cast(String.class));
        TokenManagementService tokens = service(auth, config);

        tokens.runLoginNow();

        // Returned only once the failure was known; before B-218 this read null here.
        assertThat(tokens.lastLoginFailureLine()).contains("Invalid `api_key`");
    }

    @Test
    @DisplayName("Kite's message is read from its error body; a body without one adds nothing")
    void kiteMessageIsExtracted() {
        assertThat(KiteAuthService.kiteMessage(
                "{\"status\":\"error\",\"message\":\"Invalid `api_key`.\",\"data\":null,\"error_type\":\"InputException\"}"))
                .isEqualTo("Invalid `api_key`.");
        assertThat(KiteAuthService.kiteMessage("<html>Bad gateway</html>")).isNull();
        assertThat(KiteAuthService.kiteMessage(null)).isNull();
    }
}
