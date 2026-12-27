package com.example.trading.fundamentals;

import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Append-only access to {@code annual_fundamentals_revision} (B-177). Deliberately not a
 * {@code JpaRepository}: there is no delete, no bulk save and no update, so the record can only
 * grow, one row at a time.
 *
 * <p>Both write and lookup run in their own transaction ({@code REQUIRES_NEW}). The caller,
 * {@code recordFromXbrl}, is itself transactional, and a failure inside a joined transaction
 * marks the whole of it rollback-only even when the exception is caught - so a failed revision
 * row would have taken the year's figures down with it. Kept separate, a failure here loses
 * one revision row and nothing else (Gotcha 129).
 */
@org.springframework.stereotype.Repository
public interface AnnualFundamentalsRevisionRepository
        extends Repository<AnnualFundamentalsRevisionEntity, Long> {

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    AnnualFundamentalsRevisionEntity save(AnnualFundamentalsRevisionEntity row);

    /** Whether a skipped filing of this basis was already recorded for this symbol and year. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    boolean existsBySymbolAndFiscalYearAndFieldAndNewConsolidated(String symbol, Integer fiscalYear,
                                                                   String field, Boolean newConsolidated);

    long countBySymbol(String symbol);
}
