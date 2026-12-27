package com.example.trading.fundamentals;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Append-only record of what the live annual write changed, or declined to write, in
 * {@code annual_fundamentals} (B-177, SPEC §32.1).
 *
 * <p>Before this, the screening-time write ({@code recordFromXbrl}) replaced a year's figures
 * with whatever the latest filing carried and kept nothing, so a restatement or a reporting-basis
 * flip left no trace. One row is written per changed figure:
 * <ul>
 *   <li>{@code field} = the entity property, e.g. {@code sales}, with the old and new value,
 *       when a figure that was already stored changes;</li>
 *   <li>{@code field} = {@code consolidated} when a stored basis changes;</li>
 *   <li>{@code field} = {@link #SKIPPED_FILING_BASIS} when a filing was not written because its
 *       basis differs from the symbol's majority. Logged once per symbol, year and basis, so a
 *       company that genuinely switched basis (a first subsidiary) is visible here rather than
 *       silently dropped every run.</li>
 * </ul>
 *
 * <p>Never updated, never deleted, and saved row by row (Gotcha 129).
 */
@Entity
@Table(name = "annual_fundamentals_revision",
        indexes = @Index(name = "idx_annual_fundamentals_revision_symbol_year",
                columnList = "symbol, fiscalYear"))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AnnualFundamentalsRevisionEntity {

    /** Field marker for a filing skipped because its basis differs from the symbol's majority. */
    public static final String SKIPPED_FILING_BASIS = "SKIPPED_FILING_BASIS";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String symbol;

    @Column(nullable = false)
    private Integer fiscalYear;

    @Column(nullable = false, length = 40)
    private String field;

    private Double oldValue;
    private Double newValue;

    /** The row's basis before the write (null when unknown). */
    private Boolean oldConsolidated;

    /** The incoming filing's basis. */
    private Boolean newConsolidated;

    /** Writer that produced the change; {@code XBRL} today. */
    @Column(length = 16)
    private String source;

    private LocalDateTime revisedAt;

    @PrePersist
    protected void onCreate() {
        if (revisedAt == null) revisedAt = LocalDateTime.now();
    }
}
