package com.example.trading.multibagger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-180: every reader of "the latest screening run" goes through {@code ScreeningRuns}.
 *
 * <p>{@code multibagger_scores} holds dates with 86, 2 and 1 rows, because a single-stock screen
 * writes under today's date. A reader that takes the newest date with any rows - the first entry
 * of {@code findScreeningDates()} - then treats one or two stocks as the whole run. On a weekday
 * the 14:00 run fills the date in; on a weekend or holiday it never does.
 *
 * <p>Only three classes may still walk the raw date list: {@code ScreeningRuns} itself (it reads
 * row counts, not dates), {@code ValuationGapService} (its own complete-date rule feeds the §57
 * fingerprint, Gotcha 163), and {@code ShadowCompositeService} (walks every date on purpose; a
 * one-row date yields no cross-section and is skipped there).
 */
class ScreeningRunReadersTest {

    private static final Set<String> ALLOWED = Set.of(
            "ScreeningRuns.java", "ValuationGapService.java", "ShadowCompositeService.java",
            "MultibaggerScoreRepository.java");

    @Test
    @DisplayName("No reader takes the newest screening date with any rows as the latest run")
    void noReaderWalksTheRawDateList() throws IOException {
        Path root = Path.of("src/main/java");
        List<String> offenders;
        try (Stream<Path> files = Files.walk(root)) {
            offenders = files
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !ALLOWED.contains(p.getFileName().toString()))
                    .filter(p -> {
                        try {
                            return Files.readString(p, StandardCharsets.UTF_8)
                                    .contains("findScreeningDates()");
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .map(p -> p.getFileName().toString())
                    .sorted()
                    .toList();
        }
        assertThat(offenders)
                .as("these read findScreeningDates() directly instead of ScreeningRuns")
                .isEmpty();
    }
}
