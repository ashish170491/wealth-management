package com.example.trading.macro;

import com.example.trading.persistence.MultibaggerScoreEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-179 - the macro leverage adjustment is suppressed for a lender, and "lender" is the one
 * shared row test, not the FINANCIALS sector or an industry name (both catch fee businesses).
 */
class MacroLenderTest {

    private static MultibaggerScoreEntity row(String capex, String industry, Double roa, Double roe) {
        MultibaggerScoreEntity e = new MultibaggerScoreEntity();
        e.setCapexVerdict(capex);
        e.setIndustry(industry);
        e.setRoaPercent(roa);
        e.setRoePercent(roe);
        return e;
    }

    @Test
    @DisplayName("A bank is a lender with or without a row")
    void bank() {
        assertThat(MacroExposureService.isLender(null, "BANKING")).isTrue();
        assertThat(MacroExposureService.isLender(row("NA_FINANCIAL", "Banks", 1.5, 14.0), "BANKING")).isTrue();
    }

    @Test
    @DisplayName("An NBFC whose row carries the marker is a lender")
    void nbfc() {
        assertThat(MacroExposureService.isLender(row("NA_FINANCIAL", "Finance", 3.5, 16.5), "FINANCIALS")).isTrue();
    }

    @Test
    @DisplayName("A fee financial (CAMS) and an exchange with no figures (MCX) are not lenders")
    void feeBusinessesAreNot() {
        assertThat(MacroExposureService.isLender(row("STEADY", "Financial Services", 26.07, 35.74), "FINANCIALS")).isFalse();
        assertThat(MacroExposureService.isLender(row("NO_DATA", "Finance", null, null), "FINANCIALS")).isFalse();
    }
}
