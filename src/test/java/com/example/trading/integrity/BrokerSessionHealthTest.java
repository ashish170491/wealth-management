package com.example.trading.integrity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-218: the 28-30 Dec 2026 briefings said five sources had stopped updating and never said why.
 * The cause - Kite refusing the app's API key - was in a log line. These pin the check that names it.
 */
class BrokerSessionHealthTest {

    private static final String FAILURE =
            "Kite login failed at 30 Dec 09:02: Auth flow failed with status 400 BAD_REQUEST: Invalid `api_key`.";

    @Test
    @DisplayName("A failed login is a PROBLEM carrying Kite's own reason as its figure")
    void failedLoginIsAProblem() {
        DataHealth.Finding f = DataHealth.brokerSession(false, FAILURE);
        assertThat(f.severity()).isEqualTo(DataHealth.Severity.PROBLEM);
        assertThat(f.figure()).contains("Invalid `api_key`");
        assertThat(f.detail()).contains("no restart");
    }

    @Test
    @DisplayName("A live session is OK; no session with no failed login is only WATCH (normal before the morning login)")
    void otherStates() {
        assertThat(DataHealth.brokerSession(true, null).severity()).isEqualTo(DataHealth.Severity.OK);
        // A stale failure line never outranks a session that works now.
        assertThat(DataHealth.brokerSession(true, FAILURE).severity()).isEqualTo(DataHealth.Severity.OK);
        assertThat(DataHealth.brokerSession(false, null).severity()).isEqualTo(DataHealth.Severity.WATCH);
    }

    @Test
    @DisplayName("The briefing lists the failed login first, ahead of the stale tables it caused")
    void loginLeadsTheBriefingList() {
        DataHealth.Finding stale = new DataHealth.Finding("freshness", "Holding prices",
                DataHealth.Severity.PROBLEM, "Late", "detail", "2 sessions behind (newest 2026-12-25)");
        OutageNotice.Notice n = OutageNotice.from(List.of(stale, DataHealth.brokerSession(false, FAILURE)));

        assertThat(n.isOutage()).isTrue();
        assertThat(n.sources()).hasSize(2);
        assertThat(n.sources().get(0)).startsWith("Kite login:").contains("Invalid `api_key`");
        assertThat(n.sources().get(1)).startsWith("Holding prices:");
    }

    @Test
    @DisplayName("A healthy session adds nothing to the briefing")
    void liveSessionIsSilent() {
        OutageNotice.Notice n = OutageNotice.from(List.of(DataHealth.brokerSession(true, null)));
        assertThat(n.sources()).isEmpty();
    }
}
