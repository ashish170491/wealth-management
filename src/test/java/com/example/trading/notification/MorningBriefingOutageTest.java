package com.example.trading.notification;

import com.example.trading.integrity.OutageNotice;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** What the reader sees when the data behind the briefing is broken (SPEC 44.6, B-194). */
class MorningBriefingOutageTest {

    private static final OutageNotice.Notice BROKEN = new OutageNotice.Notice(
            List.of("Valuation: measured on no stock at all (0 of 310 stocks)"),
            List.of("Insider filings (PIT): newest filing 2026-11-09 (37 days ago)"), List.of());
    private static final OutageNotice.Notice UNCHECKED = OutageNotice.checksFailed();
    private static final OutageNotice.Notice CLEAR = new OutageNotice.Notice(List.of(), List.of(), List.of());

    private final EmailTemplateService templates = new EmailTemplateService();

    @Test
    @DisplayName("An outage marks the subject and names each broken part in a red box")
    void anOutageIsVisibleInSubjectAndBody() {
        assertThat(MorningBriefingService.subjectPrefix(BROKEN)).isEqualTo("[Data problem] ");
        assertThat(MorningBriefingService.buildOutageSection(BROKEN, templates))
                .contains("alert-danger", "0 of 310 stocks", "2026-11-09", "What this means");
    }

    @Test
    @DisplayName("Checks that could not run are shown in amber and do not claim an outage")
    void uncheckedIsNotAnOutage() {
        assertThat(MorningBriefingService.subjectPrefix(UNCHECKED)).isEmpty();
        assertThat(MorningBriefingService.buildOutageSection(UNCHECKED, templates))
                .contains("alert-warning", "could not check").doesNotContain("is missing");
    }

    @Test
    @DisplayName("A clear morning adds nothing to the email")
    void clearAddsNothing() {
        assertThat(MorningBriefingService.buildOutageSection(CLEAR, templates)).isEmpty();
        assertThat(MorningBriefingService.subjectPrefix(CLEAR)).isEmpty();
    }
}
