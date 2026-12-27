package com.example.trading.multibagger;

import com.example.trading.ai.AiService;
import com.example.trading.ai.StockResearchService;
import com.example.trading.api.MultibaggerController;
import com.example.trading.notification.EmailNotificationService;
import com.example.trading.notification.EmailTemplateService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * B-170: every place that says "candidates" counts the candidate rule, not half of it.
 *
 * <p>A candidate is top {@code candidate-top-percentile}% of the run <b>and</b> a composite of at
 * least {@code min-score-for-candidate}. Counting the floor alone told the investor about twice as
 * many candidates as the app shows (132 against 65 on 2026-10-12; 120 against 65 on 2026-12-26) -
 * in the manual screen's response, in the weekly email's subject, and in which stocks headed its
 * "Top Multibagger Candidates" table.
 *
 * <p>The fixture is built so the rule and its half disagree: twelve stocks clear 60, but only the
 * top four of twenty are in the top 20%.
 */
class CandidateCountTest {

    private MultibaggerConfig config;
    private MultibaggerScreenerService screener;
    private List<MultibaggerScore> ranked;

    @BeforeEach
    void setUp() throws Exception {
        config = new MultibaggerConfig();
        screener = spy(new MultibaggerScreenerService(
                null, null, null, null, null, null, null, null, null, null, config,
                null, null, null, null, null, null, null, null, null, null, null, null, null));
        ranked = universe(90, 85, 82, 75, 72, 70, 68, 66, 64, 63, 62, 61,
                50, 45, 40, 35, 30, 25, 20, 15);
    }

    private List<MultibaggerScore> universe(int... composites) throws Exception {
        List<MultibaggerScore> scores = new ArrayList<>();
        for (int i = 0; i < composites.length; i++) {
            int c = composites[i];
            scores.add(MultibaggerScore.builder()
                    .symbol("NSE:S" + i).tradingSymbol("S" + i).compositeScore(c)
                    .verdict(MultibaggerScore.calculateVerdict(c))
                    .grade(MultibaggerScore.calculateGrade(c))
                    .bullishFactors(new ArrayList<>()).bearishFactors(new ArrayList<>())
                    .build());
        }
        scores.sort(Comparator.comparingInt(MultibaggerScore::getCompositeScore).reversed());
        var m = MultibaggerScreenerService.class.getDeclaredMethod("assignPercentileRanks", List.class);
        m.setAccessible(true);
        m.invoke(screener, scores);
        return scores;
    }

    @Test
    @DisplayName("The fixture really does separate the rule from its half: 12 clear 60, 4 are candidates")
    void fixtureDisagrees() {
        long floorOnly = ranked.stream()
                .filter(s -> s.getCompositeScore() >= config.getMinScoreForCandidate()).count();
        assertThat(floorOnly).isEqualTo(12);
        assertThat(screener.countCandidates(ranked)).isEqualTo(4);
    }

    @Test
    @DisplayName("POST /api/multibagger/screen reports the candidate rule's count")
    void controllerCountsTheRule() {
        doReturn(ranked).when(screener).runFullScreening();
        MultibaggerController controller =
                new MultibaggerController(screener, null, null, config, null, null, null);

        Map<String, Object> body = controller.runScreening().getBody();

        assertThat(body).isNotNull();
        assertThat(((Number) body.get("candidates")).longValue()).isEqualTo(4);
    }

    @Test
    @DisplayName("The weekly email's subject, top table and summary cards count candidates by the rule")
    void weeklyReportCountsTheRule() throws Exception {
        doReturn(ranked).when(screener).getLatestScores();
        EmailNotificationService email = mock(EmailNotificationService.class);
        AiService ai = mock(AiService.class);
        MultibaggerReportService report = new MultibaggerReportService(screener, null, email,
                new EmailTemplateService(), config, ai, mock(StockResearchService.class));

        report.sendWeeklyReport();

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(email).sendHtmlEmail(subject.capture(), html.capture());
        assertThat(subject.getValue()).endsWith("| 4 Candidates Found");

        // The top table lists exactly the candidates, never a 60+ stock outside the top slice.
        assertThat(report.topCandidates(ranked)).extracting(MultibaggerScore::getSymbol)
                .containsExactly("NSE:S0", "NSE:S1", "NSE:S2", "NSE:S3");

        // The verdict-band cards no longer call themselves candidates: banded counts (80+ and
        // 65-79 here: 3 and 5) are not the candidate rule.
        assertThat(html.getValue()).doesNotContain("Strong Candidates")
                .doesNotContain("Potential Candidates");
    }

    @Test
    @DisplayName("A row with no percentile is counted exactly as isCandidate counts it")
    void nullPercentileFollowsTheRule() {
        MultibaggerScore unranked = MultibaggerScore.builder()
                .symbol("NSE:X").compositeScore(70).percentileRank(null).build();
        MultibaggerScore unrankedLow = MultibaggerScore.builder()
                .symbol("NSE:Y").compositeScore(40).percentileRank(null).build();

        assertThat(screener.countCandidates(List.of(unranked, unrankedLow)))
                .isEqualTo(List.of(unranked, unrankedLow).stream().filter(screener::isCandidate).count())
                .isEqualTo(1);
    }
}
