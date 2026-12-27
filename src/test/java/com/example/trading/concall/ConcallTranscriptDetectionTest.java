package com.example.trading.concall;

import com.example.trading.ai.NseDataService.AnnouncementRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-051. "Earnings call" and "conference call" also appear in the subjects of slide decks, call
 * schedules and audio recordings. A slide deck read as a transcript files its bullet points as
 * management's promises. The word "transcript" decides first; only without it are the
 * non-transcript filings about a call rejected.
 */
class ConcallTranscriptDetectionTest {

    private static final String PDF = "https://nsearchives.nseindia.com/corporate/x.pdf";

    private static boolean transcript(String subject) {
        return new AnnouncementRecord("26-Aug-2026", subject, PDF).isTranscript();
    }

    @Test @DisplayName("an investor presentation for the earnings call is not a transcript")
    void presentationIsNotATranscript() {
        assertThat(transcript("Investor presentation for Q1 FY27 earnings conference call")).isFalse();
    }

    @Test @DisplayName("a call schedule, an audio recording and a notice are not transcripts")
    void scheduleAudioRecordingNotice() {
        assertThat(transcript("Schedule of analyst / institutional investor meet - earnings call")).isFalse();
        assertThat(transcript("Audio recording of the earnings conference call")).isFalse();
        assertThat(transcript("Link to recording of the analyst call")).isFalse();
        assertThat(transcript("Notice of earnings call")).isFalse();
    }

    @Test @DisplayName("'transcript' decides first, even beside a word on the reject list")
    void transcriptWordWins() {
        assertThat(transcript("Transcript of the earnings conference call held on 12 August 2026")).isTrue();
        assertThat(transcript("Transcript of the earnings call presentation")).isTrue();
        assertThat(transcript("Transcript of audio recording of conference call")).isTrue();
    }

    @Test @DisplayName("a call report without the word 'transcript' still counts when nothing rejects it")
    void plainCallReportStillCounts() {
        assertThat(transcript("Earnings conference call held on 12 August 2026")).isTrue();
    }
}
