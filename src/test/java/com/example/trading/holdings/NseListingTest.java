package com.example.trading.holdings;

import com.example.trading.ai.NseDataService.EquityListing;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** B-195: a company listed only on BSE must not be asked for on NSE, nor scored on price alone. */
class NseListingTest {

    private static List<EquityListing> list(EquityListing... extra) {
        List<EquityListing> out = new ArrayList<>(List.of(extra));
        for (int i = 0; i < NseListing.MIN_PLAUSIBLE_LIST; i++) {
            out.add(new EquityListing("FILL" + i, "Filler", "EQ", null, "INE" + i));
        }
        return out;
    }

    private static EquityListing row(String symbol, String isin) {
        return new EquityListing(symbol, symbol, "EQ", null, isin);
    }

    @Test
    void theExchangeItselfIsNotListedOnNse() {
        assertThat(NseListing.isListed("BSE:NSE", "INE721I01024", list())).isFalse();
    }

    @Test
    void aBseHeldCompanyListedOnBothIsListed() {
        assertThat(NseListing.isListed("BSE:INFY", "INE009A01021", list(row("INFY", "INE009A01021")))).isTrue();
        assertThat(NseListing.isListed("BSE:INFY", null, list(row("INFY", "INE009A01021")))).isTrue();
    }

    @Test
    void theIsinSettlesItWhenTheTickersDiffer() {
        assertThat(NseListing.isListed("BSE:OLDNAME", "INE1X", list(row("NEWNAME", "INE1X")))).isTrue();
    }

    @Test
    void anNsePositionIsListedEvenWhenTheMainboardListOmitsIt() {
        assertThat(NseListing.isListed("NSE:MONOLITH", "INE2X", list())).isTrue();
    }

    @Test
    void aFailedOrShortListIsUnknownAndNeverNotListed() {
        assertThat(NseListing.isListed("BSE:INFY", "INE009A01021", List.of())).isNull();
        assertThat(NseListing.isListed("BSE:INFY", "INE009A01021", null)).isNull();
        assertThat(NseListing.isListed("BSE:INFY", "INE009A01021", List.of(row("TCS", "INE3X")))).isNull();
        assertThat(NseListing.isListed("INFY", null, list())).isNull();
    }
}
