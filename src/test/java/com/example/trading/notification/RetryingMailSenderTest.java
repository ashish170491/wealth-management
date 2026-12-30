package com.example.trading.notification;

import jakarta.mail.internet.MimeMessage;
import org.eclipse.angus.mail.util.MailConnectException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * B-219: on 22 Dec 2026 the network was down 09:20-09:31 and the 09:30 morning briefing was
 * lost, because every send tried once. These pin which failures are retried, and that the ones
 * that might already have delivered are not.
 */
class RetryingMailSenderTest {

    /** The failure the 22 Dec log shows: Spring's wrapper around angus's connect failure. */
    private static MailSendException couldNotConnect() {
        return new MailSendException("Mail server connection failed", connect());
    }

    private static MailConnectException connect() {
        return new MailConnectException(new org.eclipse.angus.mail.util.SocketConnectException(
                "Couldn't connect to host", new java.net.UnknownHostException("smtp.gmail.com"),
                "smtp.gmail.com", 587, -1));
    }

    private final List<Duration> slept = new ArrayList<>();

    private RetryingMailSender wrap(JavaMailSender delegate) {
        return new RetryingMailSender(delegate, slept::add);
    }

    @Test
    @DisplayName("22 Dec: the server cannot be reached twice, then can - the briefing is sent, after waiting")
    void connectFailureIsRetried() {
        JavaMailSender delegate = mock(JavaMailSender.class);
        doThrow(couldNotConnect()).doThrow(couldNotConnect()).doNothing().when(delegate).send(any(MimeMessage.class));

        wrap(delegate).send(mock(MimeMessage.class));

        verify(delegate, times(3)).send(any(MimeMessage.class));
        assertThat(slept).containsExactly(Duration.ofSeconds(30), Duration.ofSeconds(90));
    }

    @Test
    @DisplayName("An outage longer than the waits gives up after four attempts and reports the failure")
    void givesUpAfterTheLastWait() {
        JavaMailSender delegate = mock(JavaMailSender.class);
        doThrow(couldNotConnect()).when(delegate).send(any(MimeMessage.class));

        assertThatThrownBy(() -> wrap(delegate).send(mock(MimeMessage.class)))
                .isInstanceOf(MailSendException.class);
        verify(delegate, times(4)).send(any(MimeMessage.class));
        assertThat(slept).isEqualTo(RetryingMailSender.WAITS);
    }

    @Test
    @DisplayName("A refused login is not a connection failure: retrying cannot fix it, so it fails at once")
    void authFailureIsNotRetried() {
        JavaMailSender delegate = mock(JavaMailSender.class);
        doThrow(new MailAuthenticationException("535 Username and Password not accepted"))
                .when(delegate).send(any(MimeMessage.class));

        assertThatThrownBy(() -> wrap(delegate).send(mock(MimeMessage.class)))
                .isInstanceOf(MailAuthenticationException.class);
        verify(delegate, times(1)).send(any(MimeMessage.class));
        assertThat(slept).isEmpty();
    }

    @Test
    @DisplayName("A timeout mid-send is not retried: the message may already have been delivered")
    void midSendTimeoutIsNotRetried() {
        MailSendException midSend = new MailSendException(Map.of(new Object(),
                new jakarta.mail.MessagingException("Read timed out", new SocketTimeoutException("Read timed out"))));
        assertThat(RetryingMailSender.isConnectFailure(midSend)).isFalse();
        assertThat(RetryingMailSender.isConnectFailure(couldNotConnect())).isTrue();
        // Spring's per-message form, which JavaMailSenderImpl uses for a failed send.
        assertThat(RetryingMailSender.isConnectFailure(new MailSendException(Map.of(new Object(),
                connect())))).isTrue();
    }

    @Test
    @DisplayName("A send that works first time is sent once with no wait")
    void healthySendIsUntouched() {
        JavaMailSender delegate = mock(JavaMailSender.class);
        doNothing().when(delegate).send(any(MimeMessage.class));
        wrap(delegate).send(mock(MimeMessage.class));
        verify(delegate, times(1)).send(any(MimeMessage.class));
        assertThat(slept).isEmpty();
    }
}
