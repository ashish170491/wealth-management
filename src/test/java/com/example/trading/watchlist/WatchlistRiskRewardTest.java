package com.example.trading.watchlist;

import com.example.trading.broker.BrokerClient;
import com.example.trading.holdings.StockValuationService;
import com.example.trading.persistence.HoldingsRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B-061. The watchlist's risk:reward was a constant: the stop and the first target are both two ATRs
 * from the entry, so it read 1.0 for every stock while being printed as a per-stock figure. It is no
 * longer written, and a stale value is cleared on every run - including runs that never reach the
 * entry-signal step, which is where a non-buy row kept its old 1.0 for ever.
 */
class WatchlistRiskRewardTest {

    @Test @DisplayName("a stored constant risk:reward is cleared even when the run never reaches the entry signal")
    void staleValueIsClearedOnEveryRun() {
        WatchlistEntity stale = new WatchlistEntity();
        stale.setSymbol("NSE:TCS");
        stale.setRiskRewardRatio(1.0);

        WatchlistRepository repo = mock(WatchlistRepository.class);
        when(repo.findBySymbol("NSE:TCS")).thenReturn(Optional.of(stale));
        when(repo.save(any(WatchlistEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        BrokerClient broker = mock(BrokerClient.class);
        when(broker.getHistoricalData(anyString(), anyString(), anyString(), anyString())).thenReturn(List.of());

        WatchlistAnalysisService service = new WatchlistAnalysisService(broker, repo, new WatchlistConfig(),
                mock(StockValuationService.class), mock(HoldingsRepository.class));

        WatchlistEntity saved = service.analyzeSymbol("NSE:TCS").entity();
        assertThat(saved.getRiskRewardRatio()).isNull();
    }

    @Test @DisplayName("the watchlist email no longer prints a risk:reward column")
    void reportHasNoRiskRewardColumn() throws Exception {
        String src = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/com/example/trading/watchlist/WatchlistReportService.java"));
        assertThat(src).doesNotContain("<th>R:R</th>").doesNotContain("getRiskRewardRatio");
        String research = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/com/example/trading/ai/StockResearchService.java"));
        assertThat(research).doesNotContain("Risk:Reward").doesNotContain("getRiskRewardRatio");
    }
}
