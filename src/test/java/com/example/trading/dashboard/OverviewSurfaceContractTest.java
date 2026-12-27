package com.example.trading.dashboard;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source scans of the dashboard scripts behind B-121, B-123, B-125, B-201 and B-052.
 *
 * <p>There is no build step for {@code static/js} and nothing type-checks the wire (the
 * ValuationSurfaceContractTest precedent), so a severity the renderer does not know, or a heading
 * that counts a different list from the one beneath it, fails silently in a browser. These cases
 * read the files themselves so the rule is pinned where it can actually break.
 */
class OverviewSurfaceContractTest {

    private static final Path JS = Path.of("src/main/resources/static/js");

    private static String js(String file) throws IOException {
        return Files.readString(JS.resolve(file));
    }

    @Test
    @DisplayName("B-121: ui.js alert() colours the risk module's RED and YELLOW, not as blue info boxes")
    void alertMapsRiskSeverities() throws IOException {
        String ui = js("ui.js");
        Matcher m = Pattern.compile("export function alert\\([^)]*\\)\\s*\\{([^}]*\\})").matcher(ui);
        assertThat(m.find()).isTrue();
        String map = m.group(1);
        assertThat(map).containsPattern("RED:\\s*'urgent'");
        assertThat(map).containsPattern("YELLOW:\\s*'warning'");
    }

    @Test
    @DisplayName("B-121/B-123: the Overview never claims a tolerance or allocation the investor did not set")
    void overviewMakesNoUnconditionalClaimAboutTargets() throws IOException {
        String page = js("page-index.js");
        // The old copy made these claims whatever targetsStated said.
        assertThat(page).doesNotContain("within the tolerance you set");
        assertThat(page).doesNotContain("drift from the allocation you set");
        // The sort delivers urgent, then warnings, then notes - not a finer order than that.
        assertThat(page).doesNotContain("most urgent first");
        // The coverage line is drawn from the payload, not left out.
        assertThat(page).contains("attentionCoverage");
    }

    @Test
    @DisplayName("B-125: the thesis-drift heading counts the same rows the table draws")
    void decayHeadingAndTableShareOneHelper() throws IOException {
        String page = js("page-holdings.js");
        assertThat(page).contains("function driftedRows(");
        assertThat(page).doesNotContain("d.verdict !== 'INTACT'");
        // The table and the heading both go through the helper.
        assertThat(Pattern.compile("driftedRows\\(").matcher(page).results().count()).isGreaterThanOrEqualTo(3);
        // The empty state no longer claims every holding was compared with a month ago.
        assertThat(page).doesNotContain("still scores about as well as it did a month ago");
    }

    @Test
    @DisplayName("B-125: the plan heading says the targets are not set while they are not")
    void driftHeadingConsultsTargetsStated() throws IOException {
        String page = js("page-holdings.js");
        assertThat(page).contains("'Targets not set'");
    }

    @Test
    @DisplayName("B-201: the stock page does not call a measured-only or deleted-engine row a recommendation")
    void stockPageMarksSuppressedPicks() throws IOException {
        String page = js("page-stock.js");
        assertThat(page).doesNotContain("'Times the app recommended this stock'");
        // Every status the server can send has a label, or a row would print a raw code.
        for (String status : List.of(
                com.example.trading.api.RecommendationAccuracyController.STATUS_MEASURED_NOT_SHOWN,
                com.example.trading.api.RecommendationAccuracyController.STATUS_SWITCHED_OFF_SINCE,
                com.example.trading.api.RecommendationAccuracyController.STATUS_ENGINE_REMOVED,
                com.example.trading.api.RecommendationAccuracyController.STATUS_READING)) {
            assertThat(page).containsPattern(status + ":\\s*'");
        }
        // A marked row draws no target: the Target column tests the status first.
        assertThat(page).contains("render: (r) => (r.status ? el('span.muted'");
    }

    @Test
    @DisplayName("B-052: discovery reads the under-radar floors from the payload, never a literal")
    void discoveryDeclaresNoNumericFloor() throws IOException {
        String page = js("page-discovery.js");
        assertThat(page).doesNotContainPattern("const\\s+QUALITY_FLOOR\\s*=\\s*\\d");
        assertThat(page).doesNotContainPattern("const\\s+UNDER_RADAR_FLOOR\\s*=\\s*\\d");
        assertThat(page).contains("underRadarFloors");
    }

    @Test
    @DisplayName("B-052: discovery stamps the insider feed and the expansion funnel, and labels both")
    void discoveryStampsItsTwoOtherSources() throws IOException {
        String nav = js("nav.js");
        Matcher m = Pattern.compile("'discovery\\.html':\\s*\\[([^\\]]*)\\]").matcher(nav);
        assertThat(m.find()).isTrue();
        assertThat(m.group(1)).contains("insiderDisclosures").contains("dynamicUniverse");
        assertThat(nav).containsPattern("insiderDisclosures:\\s*'");
        assertThat(nav).containsPattern("dynamicUniverse:\\s*'");
    }
}
