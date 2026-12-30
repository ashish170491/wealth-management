package com.example.trading.broker.kite;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
@Slf4j
@RequiredArgsConstructor
public class TokenManagementService {

    private final KiteAuthService authService;
    private final KiteConfig config;

    /**
     * Atomic since B-218: scheduled jobs can now start a login themselves, several on the same
     * cron minute, and a plain check-then-set flag would let two of them log in at once.
     */
    private final AtomicBoolean loginInProgress = new AtomicBoolean(false);

    /**
     * The shortest gap between two logins the broker client may trigger (B-171). A rejected token
     * re-logs in at once; a rejection that keeps coming back (wrong credentials, a Kite outage)
     * must not turn every paced request into a login attempt. Scheduled jobs that find no session
     * observe the same gap (B-218).
     */
    static final Duration RELOGIN_COOLDOWN = Duration.ofMinutes(5);

    /**
     * How long a job waits for a login to finish. The login retries three times with up to 30 s
     * backoff, so a failing one takes about a minute; this covers it with room to spare.
     */
    static final Duration LOGIN_WAIT = Duration.ofMinutes(2);

    private static final DateTimeFormatter HHMM =
            DateTimeFormatter.ofPattern("d MMM HH:mm").withZone(ZoneId.of("Asia/Kolkata"));

    /** First wait of the login's retry backoff. Package-private and mutable for tests only. */
    Duration loginRetryBackoff = Duration.ofSeconds(5);

    /** When the last login was started, by any path; null before the first. */
    private volatile Instant lastLoginAttempt;

    /** The last login's failure message and time; cleared by a successful login. */
    private volatile String lastLoginFailure;
    private volatile Instant lastLoginFailedAt;

    /**
     * Zerodha sessions expire every morning. Token is also refreshed on startup via
     * {@link #onStartup()} — this cron covers mid-day recovery if the startup refresh
     * failed. App only runs during market hours, so we schedule within that window.
     */
    @Scheduled(cron = "0 45 9 * * MON-FRI", zone = "Asia/Kolkata")
    public void dailyTokenRefresh() {
        runLoginNow();
    }

    /**
     * The work of {@link #dailyTokenRefresh()}: log in and wait for the answer (B-218). The login
     * used to be started in the background and the job returned at once, so the jobs page recorded
     * a success on all three days Kite refused the app's API key (28-30 Dec 2026). The failure is
     * now logged on the job's own thread, where the jobs page counts it, with Kite's own reason.
     */
    @com.example.trading.jobs.JobRerun("dailyTokenRefresh")
    public void runLoginNow() {
        log.info("Starting Kite login...");
        Instant started = Instant.now();
        refreshAccessToken(started);
        awaitLogin(LOGIN_WAIT);
        Instant failedAt = lastLoginFailedAt;
        if (loginInProgress.get()) {
            log.error("Kite login did not finish within {} s; jobs that need the broker will skip until it does.",
                    LOGIN_WAIT.toSeconds());
        } else if (failedAt != null && !failedAt.isBefore(started)) {
            log.error("Kite login failed: {}. Jobs that need the broker will skip, naming this reason, "
                    + "until a login works.", lastLoginFailure);
        } else {
            log.info("Kite login succeeded.");
        }
    }

    /**
     * Also attempt to refresh token at startup if current one is placeholder or
     * missing.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        if (config.getAccessToken() == null || config.getAccessToken().contains("placeholder")) {
            log.info("No valid access token found at startup. Initiating automated login...");
            refreshAccessToken();
        }
    }

    /**
     * The broker client found the session dead (B-171): Kite answered {@code TokenException}, or
     * the token predates the last 06:00 cut-off. Log in again now rather than waiting for the
     * 09:45 recovery job. Before this, a process that ran across midnight (an evening deploy)
     * failed every Kite call from 06:00 until 09:45, and the 09:20 holdings sync with it.
     */
    @EventListener
    public void onTokenRejected(KiteTokenRejectedEvent event) {
        handleRejection(event.reason(), Instant.now());
    }

    /** Package-private so the cooldown can be tested without a clock. */
    boolean handleRejection(String reason, Instant now) {
        if (!cooledDown(now)) {
            log.debug("Kite session rejected ({}), but a login started {} s ago - not retrying yet",
                    reason, Duration.between(lastLoginAttempt, now).toSeconds());
            return false;
        }
        log.warn("Kite session is dead ({}). Logging in again now instead of waiting for the 09:45 recovery (B-171).",
                reason);
        refreshAccessToken(now);
        return true;
    }

    /**
     * Why a scheduled job that needs the broker cannot run now, or null when it can (B-218).
     *
     * <p>With a usable token this returns null at once. Without one it starts a login, unless one
     * started less than {@link #RELOGIN_COOLDOWN} ago, waits for whichever login is running, and
     * checks again. So a job that fires after the investor has fixed the cause (renewed the Kite
     * app, say) logs in and runs, with no restart. Without this, every Kite job ran on a dead
     * session and logged one error per stock: up to 1,400 in one run on 28-29 Dec 2026.
     */
    public String sessionProblem() {
        return sessionProblem(Instant.now(), LOGIN_WAIT);
    }

    /** Package-private so tests can pass a clock and a short wait. */
    String sessionProblem(Instant now, Duration wait) {
        if (hasValidToken()) return null;
        if (!loginInProgress.get() && cooledDown(now)) {
            log.warn("A job needs the broker and there is no Kite session. Logging in now.");
            refreshAccessToken(now);
        }
        awaitLogin(wait);
        if (hasValidToken()) return null;
        return describeMissingSession();
    }

    /** The skip line for a job that found no session. */
    String describeMissingSession() {
        String failure = lastLoginFailure;
        Instant failedAt = lastLoginFailedAt;
        if (loginInProgress.get()) {
            return "No Kite session: a login is still running. The next run will use it.";
        }
        if (failure != null && failedAt != null) {
            return "No Kite session: the last login, at " + HHMM.format(failedAt) + ", failed ("
                    + failure + "). Nothing in this job can run without the broker. It will log in "
                    + "again at its next run, so fixing the cause needs no restart.";
        }
        return "No Kite session, and no login has been recorded yet.";
    }

    /** The last login failure for a report, or null when the last login worked or none has run. */
    public String lastLoginFailureLine() {
        String failure = lastLoginFailure;
        Instant failedAt = lastLoginFailedAt;
        if (failure == null || failedAt == null || hasValidToken()) return null;
        return "Kite login failed at " + HHMM.format(failedAt) + ": " + failure;
    }

    public void refreshAccessToken() {
        refreshAccessToken(Instant.now());
    }

    private boolean cooledDown(Instant now) {
        Instant last = lastLoginAttempt;
        return last == null || Duration.between(last, now).compareTo(RELOGIN_COOLDOWN) >= 0;
    }

    private void awaitLogin(Duration wait) {
        long deadline = System.nanoTime() + wait.toNanos();
        while (loginInProgress.get() && System.nanoTime() < deadline) {
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void refreshAccessToken(Instant now) {
        if (!loginInProgress.compareAndSet(false, true)) {
            log.warn("Login already in progress. Skipping duplicate request.");
            return;
        }
        lastLoginAttempt = now;
        authService.automateLogin()
                // Any auth step whose HTTP response carries an empty body completes the chain
                // empty rather than erroring, which used to look like a successful refresh
                // holding a null token. Fail loudly, upstream of the retry, so it is retried.
                .switchIfEmpty(Mono.error(new IllegalStateException(
                        "Login flow completed without returning an access token")))
                .retryWhen(Retry.backoff(3, loginRetryBackoff)
                        .maxBackoff(Duration.ofSeconds(30))
                        .doBeforeRetry(retrySignal ->
                            log.warn("Authentication failed. Retry attempt {} of 3. Error: {}",
                                retrySignal.totalRetries() + 1,
                                retrySignal.failure().getMessage())))
                .doOnSuccess(token -> {
                    lastLoginFailure = null;
                    lastLoginFailedAt = null;
                    log.info("Token refresh successful. Token: {}...{}",
                            token.substring(0, Math.min(4, token.length())),
                            token.length() > 8 ? token.substring(token.length() - 4) : "");
                })
                .doOnError(error -> {
                    // The retry wraps the last failure; report the cause Kite gave.
                    Throwable cause = error.getCause() != null && reactor.core.Exceptions.isRetryExhausted(error)
                            ? error.getCause() : error;
                    lastLoginFailure = cause.getMessage();
                    lastLoginFailedAt = Instant.now();
                })
                // doFinally, not doOnSuccess/doOnError: a cancelled subscription would
                // otherwise latch the flag true and block every later refresh for the JVM's life.
                .doFinally(signal -> loginInProgress.set(false))
                // Both consumers are required. Without an error consumer the failure reaches
                // Reactor's default onErrorDropped handler, which dumps a raw stack trace at
                // ERROR immediately after we have already logged the readable message.
                .subscribe(
                        token -> { },
                        error -> log.error("Token refresh failed after all retry attempts. Type: {}. Message: {}. Application will continue with invalid token - trading operations will fail until next login attempt.",
                                error.getClass().getSimpleName(), error.getMessage()));
    }

    /**
     * Check if the current access token is usable: present, not a placeholder, and not issued
     * before the last 06:00 cut-off. The last test was missing until B-171, so a process that ran
     * overnight reported yesterday's dead token as valid and let guarded jobs run on it.
     */
    public boolean hasValidToken() {
        String token = config.getAccessToken();
        return token != null && !token.isEmpty() && !token.contains("placeholder")
                && !KiteSessionClock.isExpired(config.getAccessTokenIssuedAt(), Instant.now());
    }
}
