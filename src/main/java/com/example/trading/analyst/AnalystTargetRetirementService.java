package com.example.trading.analyst;

import com.example.trading.marketdata.MarketDataService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Closes the open targets filed under a ticker that no longer trades (B-199).
 *
 * <p>A call is filed under the ticker the brokerage named. When that ticker stops trading (a
 * rename, a merger, or a partly-paid share or rights entitlement that has run its course), the
 * daily pass can never price it, and retried it every day as {@code UNPRICED}. This marks those
 * rows {@link AnalystTargetStatus#UNPRICEABLE}, which is final.
 *
 * <p>Three refusals carry the safety:
 * <ul>
 *   <li><b>The broker is asked first.</b> If it prices the symbol in any series form, nothing is
 *       closed: a ticker on a board the lookup did not know about (the REIT case, B-199) is a
 *       lookup gap, not a dead ticker.</li>
 *   <li><b>Only open rows move.</b> A REACHED, MISSED or SUPERSEDED call is already a fact.</li>
 *   <li><b>Nothing is moved to a successor.</b> A target on the old company is not a target on the
 *       new one (Gotcha 14).</li>
 * </ul>
 * It is never called automatically: a feed that is down for a day would otherwise close calls for
 * good (B-054). Each row is saved on its own, so one failure cannot discard the rest (B-128).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AnalystTargetRetirementService {

    private final AnalystTargetRepository repository;
    private final MarketDataService marketDataService;

    public enum Outcome { CLOSED, NO_OPEN_TARGETS, STILL_TRADES }

    public record Result(String symbol, Outcome outcome, int closed, int failed,
                         Double brokerPrice, String message) {
    }

    /** Statuses a ticker change can close: the open ones. Pure. */
    static boolean isOpen(String status) {
        return AnalystTargetStatus.PENDING.name().equals(status)
                || AnalystTargetStatus.UNPRICED.name().equals(status);
    }

    public Result markUnpriceable(String rawSymbol) {
        String symbol = rawSymbol == null ? "" : rawSymbol.trim().toUpperCase(Locale.ROOT);

        List<AnalystTargetEntity> open = new ArrayList<>();
        for (AnalystTargetEntity t : repository.findBySymbolOrderByIssuedOnDesc(symbol)) {
            if (isOpen(t.getStatus())) open.add(t);
        }
        if (open.isEmpty()) {
            return new Result(symbol, Outcome.NO_OPEN_TARGETS, 0, 0, null,
                    "No open target is filed under " + symbol + ", so there is nothing to close.");
        }

        // MarketDataService answers 0.0 for "no price" and never null on its own failure paths
        // (Gotcha 22); test <= 0, and treat null the same way.
        Double price = marketDataService.getCurrentPrice(symbol);
        if (price != null && price > 0) {
            return new Result(symbol, Outcome.STILL_TRADES, 0, 0, price,
                    "The broker still prices " + symbol + " at " + price + ", so its targets are "
                            + "measurable and were left open.");
        }

        int closed = 0, failed = 0;
        for (AnalystTargetEntity t : open) {
            try {
                t.setStatus(AnalystTargetStatus.UNPRICEABLE.name());
                repository.save(t);
                closed++;
            } catch (Exception e) {
                failed++;
                log.warn("Analyst ledger: could not close target {} ({}) as UNPRICEABLE: {}",
                        t.getId(), symbol, e.getMessage());
            }
        }
        log.info("Analyst ledger: closed {} open target(s) on {} as UNPRICEABLE - the broker cannot "
                + "price the ticker in any series form (B-199). {} failed.", closed, symbol, failed);
        return new Result(symbol, Outcome.CLOSED, closed, failed, null,
                closed + " open target(s) on " + symbol + " closed: the ticker no longer trades. "
                        + "They stay on the record and out of every hit rate."
                        + (failed > 0 ? " " + failed + " could not be saved; run it again." : ""));
    }
}
