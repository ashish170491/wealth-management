package com.example.trading.fundamentals;

import com.example.trading.fundamentals.AnnualShareCountCheck.Neighbour;
import com.example.trading.fundamentals.AnnualShareCountCheck.Path;
import com.example.trading.fundamentals.AnnualShareCountCheck.Result;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The pure rule table behind the annual share-count guard (B-189, B-176). */
class AnnualShareCountCheckTest {

    private static Result check(Double count, Double face, Neighbour prev, Neighbour next) {
        return AnnualShareCountCheck.check(Path.XBRL, count, face, prev, next);
    }

    @Test
    @DisplayName("A face value of zero or above Rs 100 is refused with the count derived from it")
    void faceValueBounds() {
        assertThat(check(1.0, 630.0, null, null).faceValue()).isNull();
        assertThat(check(1.0, 630.0, null, null).shareCount()).isNull();
        assertThat(check(5.0, 0.0, null, null).faceValue()).isNull();
        Result r100 = check(5.0, 100.0, null, null);
        assertThat(r100.faceValue()).as("Rs 100 itself is allowed").isEqualTo(100.0);
        assertThat(r100.refusedAny()).isFalse();
    }

    @Test
    @DisplayName("The 0.01-crore floor refuses at and below it, and not above")
    void tinyCountFloor() {
        assertThat(check(0.01, null, null, null).shareCount()).isNull();
        assertThat(check(-3.0, 10.0, null, null).shareCount()).isNull();
        assertThat(check(0.0101, 10.0, null, null).shareCount()).isEqualTo(0.0101);
    }

    @Test
    @DisplayName("Above 100,000 crore: refused on XBRL, converted (then checked) on import")
    void absoluteCountByPath() {
        assertThat(check(6391807.3, 10.0, null, null).shareCount()).isNull();
        Double imported = AnnualShareCountCheck.normaliseImported(1_252_950_000.0);
        assertThat(imported).isEqualTo(125.295);
        assertThat(AnnualShareCountCheck.check(Path.IMPORT, imported, null, null, null).shareCount())
                .isEqualTo(125.295);
        assertThat(AnnualShareCountCheck.normaliseImported(1252.95)).isEqualTo(1252.95);
    }

    @Test
    @DisplayName("Neighbours that disagree by more than 10% are no evidence of a spike")
    void disagreeingNeighbours() {
        Result r = check(100.0, 10.0, new Neighbour(2022, 10.0, 10.0), new Neighbour(2024, 11.5, 10.0));
        assertThat(r.shareCount()).isEqualTo(100.0);
    }

    @Test
    @DisplayName("Just under five times the neighbours is accepted; five times is refused")
    void spikeBoundary() {
        Neighbour a = new Neighbour(2022, 10.0, 10.0);
        Neighbour b = new Neighbour(2024, 10.0, 10.0);
        assertThat(check(49.9, 10.0, a, b).shareCount()).isEqualTo(49.9);
        assertThat(check(50.0, 10.0, a, b).shareCount()).isNull();
        assertThat(check(2.0, 10.0, a, b).shareCount()).isNull();
    }

    @Test
    @DisplayName("A face-value blip with the count still matching keeps the count")
    void faceBlipKeepsMatchingCount() {
        Result r = check(14.38, 10.0, new Neighbour(2024, 14.38, 5.0), new Neighbour(2026, 14.38, 5.0));
        assertThat(r.faceValue()).isNull();
        assertThat(r.shareCount()).isEqualTo(14.38);
    }

    @Test
    @DisplayName("Neighbours are the nearest usable years within three, skipping malformed ones")
    void neighbourSelection() {
        List<AnnualFundamentalsEntity> h = List.of(
                row(2015, 63.0, 10.0),                  // more than three years away
                row(2020, 1.0, 630.0), row(2021, 1.0, 630.0),
                row(2022, 0.005, 10.0),
                row(2024, 63.0, 10.0));
        assertThat(AnnualShareCountCheck.neighbour(h, 2023, false)).isNull();
        assertThat(AnnualShareCountCheck.neighbour(h, 2023, true).fiscalYear()).isEqualTo(2024);
        assertThat(AnnualShareCountCheck.neighbour(h, 2019, false)).isNull();
    }

    @Test
    @DisplayName("Every refusal says what it was reached on")
    void refusalsNameTheFigures() {
        Result r = check(0.29642, 10.0, new Neighbour(2022, 29.642, 10.0), new Neighbour(2024, 29.642, 10.0));
        assertThat(r.refusals()).hasSize(1);
        assertThat(r.refusals().get(0)).contains("0.29642").contains("FY2022").contains("FY2024");
    }

    private static AnnualFundamentalsEntity row(int fy, Double count, Double face) {
        return AnnualFundamentalsEntity.builder().symbol("NSE:X").fiscalYear(fy)
                .shareCount(count).faceValue(face).build();
    }
}
