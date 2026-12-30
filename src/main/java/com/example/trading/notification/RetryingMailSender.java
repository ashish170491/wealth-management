package com.example.trading.notification;

import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessagePreparator;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Retries a mail send that could not reach the mail server (B-219).
 *
 * <p>On 22 Dec 2026 the laptop had no network from 09:20 to about 09:31. The morning briefing
 * fired at 09:30:01, the send failed with {@code Couldn't connect to host smtp.gmail.com}, and the
 * day's briefing was never sent: every send path in the app tried exactly once. This wraps the
 * one {@link JavaMailSender} bean, so all three senders (the shared email service, the holdings
 * report and the watchlist report) and any added later get the same behaviour.
 *
 * <p><b>Only a failure to connect is retried.</b> In that case the message never left this
 * machine, so trying again cannot deliver it twice. A failure after the server accepted the
 * connection (a rejected login, a refused message, a timeout mid-send) is passed straight back.
 *
 * <p><b>Waits of 30 s, 90 s and 3 min</b>, about five minutes in all: long enough for a short
 * outage like the one above, short enough not to hold one of the four scheduler threads through
 * the 15:18-15:28 run of jobs that once starved each other (B-014).
 */
@Slf4j
public class RetryingMailSender implements JavaMailSender {

    static final List<Duration> WAITS = List.of(
            Duration.ofSeconds(30), Duration.ofSeconds(90), Duration.ofMinutes(3));

    /** Sleeps between attempts; replaced in tests. */
    interface Sleeper {
        void sleep(Duration d) throws InterruptedException;
    }

    private final JavaMailSender delegate;
    private final Sleeper sleeper;

    public RetryingMailSender(JavaMailSender delegate) {
        this(delegate, d -> Thread.sleep(d.toMillis()));
    }

    RetryingMailSender(JavaMailSender delegate, Sleeper sleeper) {
        this.delegate = delegate;
        this.sleeper = sleeper;
    }

    /** Wraps the mail sender bean wherever Spring Boot creates it. */
    @Component
    static class Wrapper implements BeanPostProcessor {
        @Override
        public Object postProcessAfterInitialization(Object bean, String beanName) {
            if (bean instanceof JavaMailSender sender && !(bean instanceof RetryingMailSender)) {
                return new RetryingMailSender(sender);
            }
            return bean;
        }
    }

    private interface Send {
        void run();
    }

    private void withRetry(Send send) {
        for (int attempt = 0; ; attempt++) {
            try {
                send.run();
                if (attempt > 0) {
                    log.info("Mail sent on attempt {} after the mail server could not be reached.", attempt + 1);
                }
                return;
            } catch (MailException e) {
                if (attempt >= WAITS.size() || !isConnectFailure(e)) throw e;
                Duration wait = WAITS.get(attempt);
                log.warn("Could not reach the mail server ({}). Trying again in {} s (attempt {} of {}).",
                        rootMessage(e), wait.toSeconds(), attempt + 2, WAITS.size() + 1);
                try {
                    sleeper.sleep(wait);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    /** True when the server was never reached, so the message cannot have been delivered. */
    static boolean isConnectFailure(Throwable e) {
        if (e instanceof org.springframework.mail.MailSendException mse) {
            for (Map.Entry<Object, Exception> f : mse.getFailedMessages().entrySet()) {
                if (chainIsConnectFailure(f.getValue())) return true;
            }
        }
        return chainIsConnectFailure(e);
    }

    private static boolean chainIsConnectFailure(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof org.eclipse.angus.mail.util.MailConnectException
                    || t instanceof UnknownHostException
                    || t instanceof ConnectException
                    || t instanceof NoRouteToHostException) {
                return true;
            }
        }
        return false;
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        return t.getClass().getSimpleName() + ": " + t.getMessage();
    }

    // ------------------------------------------------------------------ delegation

    @Override
    public MimeMessage createMimeMessage() {
        return delegate.createMimeMessage();
    }

    @Override
    public MimeMessage createMimeMessage(InputStream contentStream) throws MailException {
        return delegate.createMimeMessage(contentStream);
    }

    @Override
    public void send(MimeMessage mimeMessage) throws MailException {
        withRetry(() -> delegate.send(mimeMessage));
    }

    @Override
    public void send(MimeMessage... mimeMessages) throws MailException {
        withRetry(() -> delegate.send(mimeMessages));
    }

    @Override
    public void send(MimeMessagePreparator mimeMessagePreparator) throws MailException {
        withRetry(() -> delegate.send(mimeMessagePreparator));
    }

    @Override
    public void send(MimeMessagePreparator... mimeMessagePreparators) throws MailException {
        withRetry(() -> delegate.send(mimeMessagePreparators));
    }

    @Override
    public void send(SimpleMailMessage simpleMessage) throws MailException {
        withRetry(() -> delegate.send(simpleMessage));
    }

    @Override
    public void send(SimpleMailMessage... simpleMessages) throws MailException {
        withRetry(() -> delegate.send(simpleMessages));
    }
}
