package com.example.trading.concall;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Saves guidance items in one short transaction (B-051).
 *
 * <p>A separate bean on purpose. The analysis it follows downloads a 30-60 page PDF and waits on an
 * AI call; when that ran inside {@code @Transactional} it held a database connection for the whole
 * time. A {@code @Transactional} method on {@link ConcallAnalysisService} itself would not help:
 * a call from inside the same class bypasses Spring's proxy, so the annotation would do nothing.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GuidanceLedgerWriter {

    private final GuidanceItemRepository guidanceRepository;

    /**
     * Save each item unless the same promise (symbol, quarter, normalised metric) is already on file,
     * so a re-run of one transcript never counts one statement twice against the credibility ratio.
     *
     * @return the number of new rows saved
     */
    @Transactional
    public int recordNew(List<GuidanceItemEntity> items) {
        int saved = 0;
        for (GuidanceItemEntity g : items) {
            if (guidanceRepository.findBySymbolAndQuarterAndMetric(g.getSymbol(), g.getQuarter(), g.getMetric())
                    .isPresent()) {
                continue;
            }
            guidanceRepository.save(g);
            saved++;
        }
        log.info("Concall ledger: {} of {} guidance item(s) were new", saved, items.size());
        return saved;
    }
}
