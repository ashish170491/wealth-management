package com.example.trading.dashboard;

import com.example.trading.intelligence.recommendation.RecommendationAccuracyService.SourceHorizonStats;
import com.example.trading.learning.validation.PromotionGate;
import com.example.trading.persistence.WeightReviewEntity;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Overview's track-record panel states how many independent periods its figures rest on
 * (B-122). The count is the walk-forward review's, never the row count, and "no review on record"
 * is null, never zero (Gotcha 21, Gotcha 92).
 *
 * <p>Numbers are the live ones on 2026-12-18: 11,609 MULTIBAGGER outcomes at 90 days, against a
 * recorded 90-day review from 2026-09-05 that counted one independent period.
 */
class AccuracyHeadlineTest {

    @Test
    void theCountComesFromTheLatestRecordedReviewNotTheRowCount() {
        DashboardDto.AccuracyHeadline h = DashboardService.accuracyHeadline(
                List.of(stats("MULTIBAGGER", 90, 11_609)),
                List.of(review(1L, LocalDate.of(2026, 6, 1), 0),
                        review(2L, LocalDate.of(2026, 9, 5), 1)));

        assertThat(h.sampleSize()).isEqualTo(11_609);
        assertThat(h.independentPeriods()).isEqualTo(1);
        assertThat(h.periodsReviewedOn()).isEqualTo(LocalDate.of(2026, 9, 5));
        assertThat(h.periodsRequired()).isEqualTo(PromotionGate.MIN_INDEPENDENT_PERIODS);
    }

    @Test
    void reviewOrderInTheListDoesNotDecideWhichIsLatest() {
        DashboardDto.AccuracyHeadline h = DashboardService.accuracyHeadline(
                List.of(stats("MULTIBAGGER", 90, 11_609)),
                List.of(review(5L, LocalDate.of(2026, 12, 18), 4),
                        review(2L, LocalDate.of(2026, 9, 5), 1)));

        assertThat(h.independentPeriods()).isEqualTo(4);
        assertThat(h.periodsReviewedOn()).isEqualTo(LocalDate.of(2026, 12, 18));
    }

    @Test
    void noReviewOnRecordIsNullNeverZero() {
        DashboardDto.AccuracyHeadline h = DashboardService.accuracyHeadline(
                List.of(stats("MULTIBAGGER", 90, 11_609)), List.of());

        assertThat(h.independentPeriods()).isNull();
        assertThat(h.periodsRequired()).isNull();
        assertThat(h.periodsReviewedOn()).isNull();
        assertThat(h.sampleSize()).isEqualTo(11_609);   // the figures themselves still show
    }

    @Test
    void aReviewThatCountedNothingIsSkippedRatherThanReadAsZero() {
        DashboardDto.AccuracyHeadline h = DashboardService.accuracyHeadline(
                List.of(stats("MULTIBAGGER", 90, 11_609)),
                List.of(review(9L, LocalDate.of(2026, 12, 1), null),
                        review(2L, LocalDate.of(2026, 9, 5), 1)));

        assertThat(h.independentPeriods()).isEqualTo(1);
    }

    @Test
    void anotherEnginesHeadlineDoesNotBorrowTheCompositesReview() {
        // Reviews measure the MULTIBAGGER composite. Pinning its count to another engine's figures
        // would state a sample size that was never measured for them.
        DashboardDto.AccuracyHeadline h = DashboardService.accuracyHeadline(
                List.of(stats("QUANT_DISCOVERY", 90, 20_000), stats("MULTIBAGGER", 90, 11_609)),
                List.of(review(2L, LocalDate.of(2026, 9, 5), 1)));

        assertThat(h.source()).isEqualTo("QUANT_DISCOVERY");
        assertThat(h.independentPeriods()).isNull();
    }

    @Test
    void aDeletedEngineNeverHeadlinesHoweverManyRowsItHas() {
        DashboardDto.AccuracyHeadline h = DashboardService.accuracyHeadline(
                List.of(stats("SECTOR_REVERSAL", 90, 50_000), stats("MULTIBAGGER", 90, 11_609)),
                List.of());

        assertThat(h.source()).isEqualTo("MULTIBAGGER");
    }

    private static SourceHorizonStats stats(String source, int horizon, int n) {
        return SourceHorizonStats.builder()
                .source(source).horizonDays(horizon).sampleSize(n)
                .hitRatePercent(43.5).meanReturnPercent(-0.4).meanExcessReturnPercent(0.0)
                .informationCoefficient(0.043)
                .build();
    }

    private static WeightReviewEntity review(Long id, LocalDate date, Integer periods) {
        return WeightReviewEntity.builder()
                .id(id).reviewDate(date).horizonDays(90).independentPeriods(periods)
                .build();
    }
}
