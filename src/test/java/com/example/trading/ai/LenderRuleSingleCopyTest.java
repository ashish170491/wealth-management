package com.example.trading.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-179 / Gotcha 151 - the row-level lender test lives in one place.
 *
 * <p>B-144 left five copies of "who is a lender", and B-179 found that they disagreed about the
 * same fee financials. This scan fails when a new class re-derives the answer inline instead of
 * calling {@link NseDataService#isLenderRow} / {@link NseDataService#isLenderNewest}.
 */
class LenderRuleSingleCopyTest {

    private static final Path MAIN = Path.of("src/main/java");

    /** {@code "NA_FINANCIAL".equals(x.getCapexVerdict())} and the IgnoreCase form. */
    private static final Pattern INLINE_MARKER = Pattern.compile(
            "\"NA_FINANCIAL\"\\s*\\.\\s*equals(IgnoreCase)?\\s*\\(\\s*[\\w.]*[Cc]apexVerdict");

    /**
     * Allowed to read the marker inline: the shared function itself; ScreeningCoverage, whose
     * not-applicable test is a coverage denominator rather than a lender decision; and
     * ValuationGapService, deliberately left alone because changing its lender read would write
     * new SPEC §57 snapshot rows.
     */
    private static final Set<String> ALLOWED = Set.of(
            "NseDataService.java", "ScreeningCoverage.java", "ValuationGapService.java");

    /**
     * Allowed to mention both the marker and the industry test: the shared function itself, and
     * the SPEC §57 FinancialSectorGate, which asks a deliberately broader question ("is this a
     * financial-sector business?", fee businesses included) and is left alone so that no new §57
     * snapshot rows are written.
     */
    private static final Set<String> INDUSTRY_ALLOWED = Set.of(
            "NseDataService.java", "FinancialSectorGate.java");

    private static List<Path> sources() throws IOException {
        try (Stream<Path> s = Files.walk(MAIN)) {
            return s.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    @Test
    @DisplayName("No class outside the shared function combines the marker with the industry test")
    void noInlineMarkerPlusIndustry() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path p : sources()) {
            if (INDUSTRY_ALLOWED.contains(p.getFileName().toString())) continue;
            String src = Files.readString(p, StandardCharsets.UTF_8);
            if (src.contains("NA_FINANCIAL") && src.contains("isLenderIndustry(")) offenders.add(p.toString());
        }
        assertThat(offenders).as("route these through NseDataService.isLenderRow").isEmpty();
    }

    @Test
    @DisplayName("No class outside the allow-list compares capexVerdict with NA_FINANCIAL inline")
    void noInlineMarkerCheck() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path p : sources()) {
            if (ALLOWED.contains(p.getFileName().toString())) continue;
            String src = Files.readString(p, StandardCharsets.UTF_8);
            if (INLINE_MARKER.matcher(src).find()) offenders.add(p.toString());
        }
        assertThat(offenders).as("route these through NseDataService.isLenderRow").isEmpty();
    }
}
