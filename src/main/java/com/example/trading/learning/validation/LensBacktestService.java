package com.example.trading.learning.validation;

import com.example.trading.fundamentals.AnnualFundamentalsEntity;
import com.example.trading.fundamentals.AnnualFundamentalsRepository;
import com.example.trading.multibagger.MultibaggerScreenerService;
import com.example.trading.persistence.MultibaggerScoreEntity;
import com.example.trading.persistence.MultibaggerScoreRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Wires {@link LensBacktest} to the database and the broker (SPEC §58).
 *
 * <p><b>Cost.</b> Two paced Kite calls per screened symbol (Kite serves at most 2,000 days of
 * daily candles per request, and the back-test reaches back to 2016), through the shared
 * {@link DailyCandleCache} so nothing here opens a second budget against the one gate (Gotcha
 * 97). Measured at roughly ten minutes for the ~410-symbol universe. The controller refuses it
 * while the afternoon jobs own that budget.
 *
 * <p><b>Writes nothing.</b> No score, no weight, no table. The result is returned to the caller,
 * which is a person deciding what the evidence means.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LensBacktestService {

    /** The Nifty 50, the benchmark every return here is set beside. */
    static final String INDEX = "NSE:NIFTY 50";

    /** A screening date with fewer rows than this is a partial run, not a cross-section (Gotcha 158e). */
    private static final int MIN_ROWS_FOR_A_RUN = 100;

    private final MultibaggerScreenerService screenerService;
    private final AnnualFundamentalsRepository annualRepository;
    private final MultibaggerScoreRepository scoreRepository;
    private final DailyCandleCache candleCache;

    private final AtomicBoolean running = new AtomicBoolean(false);

    public boolean isRunning() {
        return running.get();
    }

    /**
     * @return the report, or null when another run is already in progress
     */
    public Map<String, Object> run(int firstYear) {
        if (!running.compareAndSet(false, true)) return null;
        try {
            return doRun(firstYear);
        } finally {
            running.set(false);
        }
    }

    private Map<String, Object> doRun(int firstYear) {
        long started = System.currentTimeMillis();
        List<String> universe = screenerService.resolvedScreeningUniverse();

        Map<String, List<AnnualFundamentalsEntity>> bySymbol = new HashMap<>();
        for (AnnualFundamentalsEntity r : annualRepository.findHistoryForSymbols(universe)) {
            bySymbol.computeIfAbsent(r.getSymbol(), k -> new ArrayList<>()).add(r);
        }
        Set<String> lenders = lenders();

        List<LensBacktest.Stock> stocks = new ArrayList<>();
        int noFilingDate = 0;
        for (String symbol : universe) {
            List<AnnualFundamentalsEntity> h = bySymbol.get(symbol);
            if (h == null || h.isEmpty()) continue;
            for (AnnualFundamentalsEntity r : h) if (r.getAvailableFrom() == null) noFilingDate++;
            stocks.add(new LensBacktest.Stock(symbol, lenders.contains(symbol), h));
        }

        List<String> toPrice = new ArrayList<>();
        stocks.forEach(s -> toPrice.add(s.symbol()));
        toPrice.add(INDEX);
        LocalDate from = LensBacktest.FORMATION_DAY.atYear(firstYear).minusDays(10);
        log.info("Lens back-test: {} universe symbols, {} with annual accounts, {} lenders; "
                + "fetching daily closes from {}.", universe.size(), stocks.size(), lenders.size(), from);
        DailyCandleCache.WarmResult warm = candleCache.warm(toPrice, from);

        Map<String, NavigableMap<LocalDate, Double>> closes = new HashMap<>();
        for (LensBacktest.Stock s : stocks) closes.put(s.symbol(), candleCache.dailyCloses(s.symbol()));
        NavigableMap<LocalDate, Double> index = candleCache.dailyCloses(INDEX);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("question", "Would the compounding track record (SPEC §43), asked each 1 September "
                + "using only annual reports already filed, have picked better long-term stocks?");
        if (index.isEmpty()) {
            out.put("refused", true);
            out.put("reason", "No Nifty 50 history came back from the broker, so no return could be "
                    + "set beside the index. Nothing was measured; this is a fetch failure, not a "
                    + "finding.");
            out.put("warm", warm);
            return out;
        }
        LocalDate lastPrice = index.lastKey();

        List<LensBacktest.HorizonResult> horizons = List.of(
                LensBacktest.run(stocks, closes, index, 12, firstYear, lastPrice),
                LensBacktest.run(stocks, closes, index, 36, firstYear, lastPrice));

        Map<String, Object> inputs = new LinkedHashMap<>();
        inputs.put("universeSymbols", universe.size());
        inputs.put("withAnnualAccounts", stocks.size());
        inputs.put("lenders", lenders.size());
        inputs.put("yearsWithNoFilingDate", noFilingDate);
        inputs.put("pricesFrom", from);
        inputs.put("pricesTo", lastPrice);
        inputs.put("earliestIndexClose", index.firstKey());
        inputs.put("warm", warm);
        out.put("inputs", inputs);
        out.put("rule", Map.of(
                "formationDay", "1 September each year",
                "compared", "proven compounders vs the other measured stocks (PARTIAL + NO)",
                "minStocksEachSide", LensBacktest.MIN_GROUP,
                "minYears", LensBacktest.MIN_YEARS,
                "consistentShare", LensBacktest.CONSISTENT_SHARE,
                "fixedBeforeResults", true));
        out.put("horizons", horizons);
        out.put("caveats", LensBacktest.caveats());
        out.put("note", "Nothing was written and no score or weight changed. What this means for "
                + "the composite goes through the promotion gate (SPEC §38.10), never a hand edit.");
        out.put("elapsedMs", System.currentTimeMillis() - started);
        for (LensBacktest.HorizonResult h : horizons) {
            log.info("Lens back-test [{} months]: {} - {}", h.months(), h.reading(), h.sentence());
        }
        return out;
    }

    /**
     * Lenders, read the way the §43 surface reads them ({@code LongHorizonRecordService}):
     * {@code capexVerdict = NA_FINANCIAL} on the latest complete screening run, the marker that
     * actually fires (Gotcha 88), through the one shared row test (B-179). The run is the newest
     * complete one, so every symbol is judged on its newest row, as the §43 panel judges it.
     */
    private Set<String> lenders() {
        Set<String> out = new HashSet<>();
        for (LocalDate d : com.example.trading.multibagger.ScreeningRuns.datesFromLatestComplete(scoreRepository)) {
            List<MultibaggerScoreEntity> rows = scoreRepository.findByScreeningDateOrderByCompositeScoreDesc(d);
            if (rows.size() < MIN_ROWS_FOR_A_RUN) continue;
            for (MultibaggerScoreEntity r : rows) {
                if (com.example.trading.ai.NseDataService.isLenderRow(r)) out.add(r.getSymbol());
            }
            break;
        }
        return out;
    }
}
