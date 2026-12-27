package com.example.trading.persistence;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * One-time startup schema fixes that Hibernate ddl-auto=update cannot handle
 * (it ignores column-type changes on existing columns). Currently migrates
 * PostgreSQL {@code oid}-typed LOB columns to {@code TEXT} so they can be read
 * outside the originating transaction. See SPEC.md §17 Persistence.
 *
 * Each migration is idempotent — it checks the current column type before
 * acting. Failures are logged but do not block application startup.
 */
@Component
@DependsOn("entityManagerFactory")
@RequiredArgsConstructor
@Slf4j
public class SchemaMigrationRunner {

    private static final List<String[]> LOB_TO_TEXT_COLUMNS = List.of(
            new String[]{"signal_performance_tracking", "signal_details"},
            new String[]{"market_suggestions", "reasoning"},
            new String[]{"market_suggestions", "news_snippets"},
            new String[]{"strategy_execution_logs", "market_snapshot"}
    );

    private final JdbcTemplate jdbc;

    @PostConstruct
    public void run() {
        detectDatabaseEncoding();
        log.info("Schema migration: checking LOB→TEXT conversions...");
        for (String[] tableColumn : LOB_TO_TEXT_COLUMNS) {
            migrateLobToText(tableColumn[0], tableColumn[1]);
        }
        addMissingColumns();
        widenColumns();
        dropStaleEnumCheckConstraints();
        dropObsoleteNotNullConstraints();
        normalizeRecommendationSymbols();
        backfillOutcomeDaysElapsed();
        fillEstimatedAnnualAvailability();
    }

    /**
     * Tell {@link StorableText} what the database can hold (B-172). Runs first, and in a
     * {@code @PostConstruct} that every scheduled job starts after, so no write precedes it.
     * A failure leaves the pass-through default, which is how the app behaved before.
     */
    private void detectDatabaseEncoding() {
        try {
            String encoding = jdbc.queryForObject("SHOW server_encoding", String.class);
            if (StorableText.configure(encoding)) {
                log.warn("Database encoding is {}: it cannot store characters such as the rupee sign, so "
                        + "text the database would reject is rewritten on write (rupee sign -> \"Rs\", "
                        + "others -> '?'). Converting tradingdb to UTF8 switches this off. B-172.", encoding);
            } else {
                log.info("Database encoding is {}: text is stored as given.", encoding);
            }
        } catch (Exception e) {
            log.warn("Could not read the database encoding ({}); text is stored as given, and a "
                    + "character the database cannot hold will fail its write (B-172).", e.getMessage());
        }
    }

    /**
     * Columns Hibernate {@code ddl-auto=update} did not create, added explicitly.
     * Format: {table, column, type}.
     *
     * <p>Update usually adds columns, but not always — the boolean {@code consolidated} on
     * {@code annual_fundamentals} was declared on the entity and never appeared, so every write
     * to that table failed with "column does not exist" and the backfill reported zero years
     * written while looking like it had run. `ADD COLUMN IF NOT EXISTS` is idempotent, so this
     * list is safe to keep and cheap to extend.
     */
    private static final List<String[]> ENSURE_COLUMNS = List.<String[]>of(
            new String[]{"annual_fundamentals", "consolidated", "boolean"},
            // B-195: a BSE-only holding. Every holdings read maps this column, so it must exist.
            new String[]{"holdings", "nse_listed", "boolean"},
            // B-166: the integrated-feed gap pass records when it last tried a symbol. Gotcha 74:
            // if this column is silently missing the pass re-queues every symbol on every run.
            new String[]{"fundamentals_backfill_status", "integrated_gap_checked_on", "date"},
            // B-097: a seeded thesis is not a statement. Gotcha 74 case - a silently missing
            // column here would make every investor-written thesis read as generated.
            new String[]{"holding_conviction", "thesis_stated", "boolean"},
            // Same rule one level up: a SEEDED allocation target is not a chosen one. Gotcha 74
            // case - if this column is silently missing, every seeded target reads as stated and
            // the landing page goes back to raising ten daily warnings nobody can act on.
            new String[]{"portfolio_profile", "targets_stated", "boolean"},
            // Portfolio truth (SPEC 46): benchmark closes and cash are new tables, but the
            // unique constraints are declared on the entities; nothing to ensure here.
            // PIT V2.0 ingestion key (B-089). Gotcha 74: ddl-auto=update does not reliably
            // add a declared column, and if this one is missing every insider filing is
            // re-downloaded on every run while appearing to work.
            new String[]{"insider_disclosures", "filing_app_id", "varchar(32)"},
            // SPEC §56.9: a re-run from the jobs page is filed as MANUAL. Gotcha 74 case - if
            // this column is silently missing, every manual re-run fails to record and the page
            // stays red after a successful re-run.
            new String[]{"job_run", "run_trigger", "varchar(16)"},
            // Schema lock for the universe backfill (SPEC §32.6). These five must exist BEFORE
            // the ~4,000-request archive pass runs: every year it writes is stamped source=XBRL,
            // and the import path then refuses to touch that row (Gotcha 49), so a column added
            // afterwards can only be filled by re-fetching every filing. The XBRL cache is 7 days
            // and process-local, and this app restarts daily, so a re-run pays the full price.
            new String[]{"annual_fundamentals", "available_from", "date"},
            new String[]{"annual_fundamentals", "available_from_estimated", "boolean"},
            new String[]{"annual_fundamentals", "dividends_paid", "double precision"},
            new String[]{"annual_fundamentals", "profit_before_tax", "double precision"},
            new String[]{"annual_fundamentals", "face_value", "double precision"},
            // SPEC §12.12 suggested entry - Gotcha 74: ddl-auto=update does not reliably add
            // a declared column, and a silent failure here shows as "no entry level" everywhere.
            // Macro event exposure (SPEC 48). market_impact_news is an existing, populated table,
            // so this column is the Gotcha 74 case: without it every ingest re-offers the same
            // headlines to the extractor for ever, while appearing to work.
            new String[]{"market_impact_news", "macro_extracted_at", "timestamp"},
            // Analyst target ledger (SPEC 49.5). Same Gotcha 74 case one row down: without this
            // column every capture re-offers the same headlines for ever while appearing to work,
            // and the ledger's own freshness stamp would never move.
            new String[]{"market_impact_news", "analyst_extracted_at", "timestamp"},

            // Analyst target ledger, structured research feed (SPEC 49.11). Gotcha 74 again: both
            // are added to a table that already has rows, and a write that silently fails here
            // would report "wrote 0 rows" from a backfill that ran perfectly.
            // Quarterly result tracking (SPEC 50). quarterly_results is created by Hibernate on
            // first boot, so these only matter on an upgrade where the table exists but a later
            // column does not - the Gotcha 74 case, where the feature writes nothing while
            // appearing to run. available_from is the one that must not be missing: without it
            // every stored quarter silently loses the date it became public, which is the whole
            // defence against look-ahead bias in any future result-based signal (Gotcha 100).
            new String[]{"quarterly_results", "available_from", "date"},
            new String[]{"quarterly_results", "available_from_estimated", "boolean"},
            new String[]{"quarterly_results", "consolidated", "boolean"},
            new String[]{"quarterly_results", "audited", "boolean"},
            new String[]{"quarterly_results", "revised", "boolean"},
            new String[]{"quarterly_results", "revision_remark", "varchar(500)"},
            new String[]{"quarterly_results", "filing_seq_id", "varchar(32)"},
            new String[]{"quarterly_results", "announced_at", "timestamp"},
            new String[]{"quarterly_results", "first_seen_at", "timestamp"},
            new String[]{"analyst_targets", "called_on", "date"},
            new String[]{"analyst_targets", "broker_stated_price", "double precision"},
            new String[]{"multibagger_scores", "support20d", "double precision"},
            new String[]{"multibagger_scores", "atr14", "double precision"},
            new String[]{"multibagger_scores", "ema50", "double precision"},
            // Watchlist tracking (SPEC §37): the two booleans are the Gotcha-74 case; the rest
            // are listed so a seed run on a partially-migrated table cannot fail silently.
            new String[]{"watchlist", "active", "boolean"},
            new String[]{"watchlist", "in_holdings", "boolean"},
            new String[]{"watchlist", "added_on", "date"},
            new String[]{"watchlist", "price_at_add", "double precision"},
            new String[]{"watchlist", "nifty_at_add", "double precision"},
            new String[]{"watchlist", "added_note", "varchar(500)"},
            new String[]{"watchlist", "source", "varchar(255)"},
            new String[]{"watchlist", "removed_on", "date"},
            new String[]{"watchlist", "price_at_removal", "double precision"},
            new String[]{"watchlist", "adhoc_quality_score", "integer"},
            new String[]{"watchlist", "adhoc_quality_at", "timestamp"},
            // Scoring provenance (SPEC §38.1). Both tables are populated, so these can only
            // ever be nullable — a historical row's provenance is genuinely unknown and must
            // not be back-filled with today's version.
            new String[]{"multibagger_scores", "scoring_version", "varchar(32)"},
            new String[]{"recommendations", "scoring_version", "varchar(32)"},
            // Shadow composites and weight reviews (SPEC §38.7). Both tables are created by
            // Hibernate on first boot, so these entries only matter on an upgrade where the
            // table exists but a later column does not — the Gotcha 74 case, where the feature
            // then writes nothing while appearing to run.
            new String[]{"shadow_composites", "variant_set_revision", "integer"},
            new String[]{"shadow_composites", "reconstruction_exact", "boolean"},
            new String[]{"weight_reviews", "passed_except_stability", "boolean"},
            new String[]{"weight_reviews", "adopted", "boolean"},
            // Screener growth + ownership columns (SPEC §12.5, 2026-09-09). Gotcha 74: a silently
            // missing column here would fail every screening row's persist, and the page would
            // read "not measured" for growth and promoter holding on a stock the run measured.
            new String[]{"multibagger_scores", "earnings_growth_verdict", "varchar(32)"},
            new String[]{"multibagger_scores", "yoy_revenue_growth", "double precision"},
            new String[]{"multibagger_scores", "yoy_profit_growth", "double precision"},
            new String[]{"multibagger_scores", "promoter_holding_pct", "double precision"},
            new String[]{"multibagger_scores", "promoter_holding_change_pct", "double precision"},
            new String[]{"multibagger_scores", "fii_holding_pct", "double precision"},
            new String[]{"multibagger_scores", "dii_holding_pct", "double precision"}
    );

    /**
     * Columns holding an {@code @Enumerated(STRING)} value whose enum has since gained members.
     * Format: {table, column}.
     *
     * <p><b>Gotcha 74's fourth face, and the most silent of them.</b> When Hibernate creates a
     * table for a string-valued enum it also writes a {@code CHECK} constraint enumerating the
     * values that existed <em>that day</em>. {@code ddl-auto=update} adds columns, never alters an
     * existing column's type (B-116), never relaxes a NOT NULL (B-026) - and never rewrites one of
     * these either. So the day an enum gains a member, every row carrying it is rejected by the
     * database with a constraint violation, and because the write is usually a {@code saveAll} the
     * whole batch rolls back with it (B-128's shape).
     *
     * <p>It cost a live run on 2026-09-20: §52.15 added eighteen debt and seven hybrid categories
     * to {@code SebiCategory}, and the first NAV pull afterwards failed outright on
     * {@code mf_scheme_category_check} - 1,306 schemes rejected because the constraint still listed
     * the equity-only set. Nothing in the application was wrong; the table simply remembered an
     * older version of the enum.
     *
     * <p>The constraints are <b>dropped rather than rewritten</b>. Rewriting means regenerating the
     * list on every enum change and getting it exactly right each time, and a stale hand-written
     * constraint fails in precisely the same silent way. The enum is already enforced in Java on
     * the way in, so the database copy adds nothing but a second thing to keep in step (Gotcha 85).
     */
    private static final List<String[]> ENUM_CHECK_COLUMNS = List.<String[]>of(
            new String[]{"mf_scheme", "category"},
            new String[]{"mf_scheme", "asset_class"},
            new String[]{"mf_scheme", "structure"},
            new String[]{"mf_scheme", "plan"},
            new String[]{"mf_scheme", "nav_option"},
            new String[]{"mf_holding", "scheme_resolved_from"},
            // A plain String column today, so Hibernate writes no check on it and this finds none.
            // Listed anyway because B-207 added DUPLICATE to AnalystTargetStatus: if the column is
            // ever mapped as an enum, a constraint from that day must not reject the new value.
            new String[]{"analyst_targets", "status"}
    );

    /**
     * Drop the check constraint Postgres is enforcing on each enum column, if one is there.
     *
     * <p>Idempotent and safe to keep: the constraint name is read from {@code pg_constraint} rather
     * than guessed, because Hibernate's naming has changed across versions and a guessed name that
     * does not match fails silently - leaving the real constraint in place and the symptom
     * unchanged, which is the worst possible outcome for a fix.
     */
    private void dropStaleEnumCheckConstraints() {
        for (String[] spec : ENUM_CHECK_COLUMNS) {
            String table = spec[0];
            String column = spec[1];
            try {
                List<String> names = jdbc.queryForList(
                        "SELECT con.conname FROM pg_constraint con "
                                + "JOIN pg_class rel ON rel.oid = con.conrelid "
                                + "JOIN pg_attribute att ON att.attrelid = rel.oid "
                                + "  AND att.attnum = ANY(con.conkey) "
                                + "WHERE con.contype = 'c' AND rel.relname = ? AND att.attname = ?",
                        String.class, table, column);
                for (String name : names) {
                    jdbc.execute("ALTER TABLE " + table + " DROP CONSTRAINT IF EXISTS \"" + name + "\"");
                    log.info("Schema migration: dropped stale enum check constraint {} on {}.{} - "
                            + "the enum is enforced in Java and the database copy could only go "
                            + "out of date (Gotcha 74).", name, table, column);
                }
            } catch (Exception e) {
                // Never fatal: the table may not exist yet on a first boot. WARN rather than DEBUG
                // because the symptom downstream is a whole feature writing nothing.
                log.warn("Schema migration: could not check enum constraints on {}.{} ({}). If that "
                        + "enum has gained a value, writes carrying it will fail.",
                        table, column, e.getMessage());
            }
        }
    }

    /**
     * Columns whose declared width grew after the table was created. Hibernate's
     * {@code ddl-auto=update} adds columns but never alters an existing one's type (Gotcha 74), so
     * a widened {@code @Column(length = ...)} silently stays narrow and every write of a longer
     * value fails at runtime. Format: {table, column, new type}.
     */
    private static final List<String[]> WIDEN_COLUMNS = List.<String[]>of(
            // B-116: NSE's free-text "Issue Type" outgrew varchar(32) and failed the whole
            // IPO capture transaction, freezing the table from 2026-09-14.
            new String[]{"ipo_issues", "issue_type", "varchar(160)"}
    );

    /** Widen any column whose entity now declares more room than the table has. */
    private void widenColumns() {
        for (String[] spec : WIDEN_COLUMNS) {
            try {
                jdbc.execute("ALTER TABLE " + spec[0] + " ALTER COLUMN " + spec[1]
                        + " TYPE " + spec[2]);
            } catch (Exception e) {
                log.warn("Schema migration: could not widen {}.{} to {} ({}). Writes of longer "
                        + "values to that column will keep failing until it is widened.",
                        spec[0], spec[1], spec[2], e.getMessage());
            }
        }
    }

    /** Add any column the entity declares that the table is missing. */
    private void addMissingColumns() {
        for (String[] spec : ENSURE_COLUMNS) {
            try {
                jdbc.execute("ALTER TABLE " + spec[0] + " ADD COLUMN IF NOT EXISTS "
                        + spec[1] + " " + spec[2]);
            } catch (Exception e) {
                // Never fatal: the table may not exist yet on a first boot, and Hibernate will
                // create it with the column. Logged at WARN because a silent skip here shows up
                // downstream as "this feature wrote nothing", which is much harder to trace.
                log.warn("Schema migration: could not ensure {}.{} exists ({}). Writes to that "
                        + "table may fail until it does.", spec[0], spec[1], e.getMessage());
            }
        }
    }

    /**
     * Columns whose entity field changed from a primitive to a wrapper, so the legacy
     * NOT NULL constraint must be dropped. Format: {table, column}.
     */
    private static final List<String[]> NULLABLE_NOW = List.of(
            new String[]{"multibagger_scores", "valuation_score"},
            new String[]{"multibagger_scores", "institutional_interest_score"},
            new String[]{"multibagger_scores", "sector_tailwind_score"},
            // B-101: the headline table no longer classifies anything - the impact level and
            // category were the input to two alert emails that told a long-term investor to adjust
            // stop-losses, and both are gone (SPEC 48.2). The columns stay because they hold real
            // history, but impact_level was declared NOT NULL in the classifying era and
            // ddl-auto=update never relaxes a constraint, so without this every single headline
            // insert would fail and the scan would look like it was finding no news at all.
            new String[]{"market_impact_news", "impact_level"},
            new String[]{"market_impact_news", "source"}
    );

    /**
     * Drop NOT NULL from columns whose entity field became nullable.
     *
     * <p>Hibernate {@code ddl-auto=update} adds columns but never relaxes an existing
     * constraint. When the four fundamental dimensions changed from {@code int} to
     * {@code Integer} — so an unmeasurable dimension could be excluded from the composite
     * instead of scored a fake neutral — the columns kept their NOT NULL from the primitive
     * era. Postgres then rejected every row carrying a null dimension.
     *
     * <p>That failure was near-silent and cost real data: the 2026-08-22 17:59 run logged
     * "Screened: 288" and "Persisted 78 scores", a 210-row shortfall visible only as
     * {@code SqlExceptionHelper} noise. Trend tracking, per-dimension IC and the §23
     * accuracy loop all read this table, so the loss was not cosmetic.
     *
     * <p>This is the mirror of the trap in CLAUDE.md "Integer-Not-Null Migration Bug":
     * adding a primitive column to a populated table fails, and so does relaxing one.
     */
    private void dropObsoleteNotNullConstraints() {
        for (String[] tableColumn : NULLABLE_NOW) {
            String table = tableColumn[0];
            String column = tableColumn[1];
            try {
                List<String> nullable = jdbc.queryForList(
                        "SELECT is_nullable FROM information_schema.columns "
                                + "WHERE table_name = ? AND column_name = ?",
                        String.class, table, column);
                if (nullable.isEmpty() || "YES".equalsIgnoreCase(nullable.get(0))) {
                    continue; // absent, or already nullable
                }
                jdbc.execute("ALTER TABLE " + table + " ALTER COLUMN " + column + " DROP NOT NULL");
                log.warn("Schema migration: dropped NOT NULL on {}.{} — the dimension is now "
                        + "nullable (unmeasured != neutral) and rows were being rejected.", table, column);
            } catch (Exception e) {
                log.error("Schema migration: could not drop NOT NULL on {}.{}: {}. "
                        + "Screening rows with a null {} will FAIL TO PERSIST.",
                        table, column, e.getMessage(), column);
            }
        }
    }

    /**
     * Backfill exchange prefixes onto bare recommendation symbols (B-022).
     *
     * <p>SECTOR_REVERSAL recorded 1,247 picks as bare names ("AXISBANK") rather than
     * "NSE:AXISBANK". Kite's /quote returns an empty payload for a bare symbol, so
     * {@code RecommendationOutcomeScheduler} silently skipped every one of them and the
     * engine had zero measured outcomes for four months — no hit rate, no IC, and it was
     * missing from the weekly accuracy email entirely.
     *
     * <p>{@code RecommendationTracker} now normalises at write time; this repairs the rows
     * already on disk so ~1,100 already-matured picks become measurable on the next
     * outcome run. Idempotent — the WHERE clause matches only unprefixed rows.
     */
    private void normalizeRecommendationSymbols() {
        try {
            Integer bare = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM recommendations WHERE symbol NOT LIKE '%:%'", Integer.class);
            if (bare == null || bare == 0) {
                return;
            }
            int updated = jdbc.update(
                    "UPDATE recommendations SET symbol = 'NSE:' || symbol WHERE symbol NOT LIKE '%:%'");
            log.warn("Schema migration: prefixed {} bare recommendation symbols with 'NSE:' (B-022). "
                    + "Run POST /api/accuracy/refresh-outcomes to measure the now-eligible picks.", updated);
        } catch (Exception e) {
            // Table may not exist yet on a fresh database — never block startup.
            log.debug("Schema migration: recommendation symbol normalization skipped: {}", e.getMessage());
        }
    }

    /**
     * Backfill {@code recommendation_outcomes.days_elapsed} from the parent pick's issue date (B-028).
     *
     * <p>The column records how long a return actually ran, as opposed to the {@code horizon_days}
     * it is filed under. The two diverged because the outcome scheduler measured every unmeasured
     * pick <i>older than</i> the cutoff using today's price: 20.8% of 30d rows and 29.4% of 90d rows
     * had really run longer than their label, up to 124 days for a "30-day" outcome. Those rows fed
     * every hit rate and Information Coefficient in SPEC §23.
     *
     * <p>The rows are preserved, not deleted — the price and date on them are real, only the label
     * was wrong. Backfilling lets {@code findBySourceAndHorizon} exclude the drifted ones while
     * keeping them available for a longer-horizon analysis later.
     */
    private void backfillOutcomeDaysElapsed() {
        try {
            Integer pending = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM recommendation_outcomes WHERE days_elapsed IS NULL",
                    Integer.class);
            if (pending == null || pending == 0) {
                return;
            }
            int updated = jdbc.update("""
                    UPDATE recommendation_outcomes o
                       SET days_elapsed = (o.measured_date - r.issued_date)
                      FROM recommendations r
                     WHERE r.id = o.recommendation_id
                       AND o.days_elapsed IS NULL
                    """);
            Integer drifted = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM recommendation_outcomes "
                            + "WHERE days_elapsed IS NOT NULL AND days_elapsed > horizon_days + 7",
                    Integer.class);
            log.warn("Schema migration: backfilled days_elapsed on {} of {} outcome row(s) (B-028). "
                    + "{} row(s) ran past their labelled horizon and are now excluded from accuracy "
                    + "metrics — expect sample sizes and IC to move.", updated, pending, drifted);
            int orphaned = pending - updated;
            if (orphaned > 0) {
                log.error("Schema migration: {} outcome row(s) have no parent recommendation and "
                        + "keep a null days_elapsed; they will be excluded from accuracy metrics.", orphaned);
            }
        } catch (Exception e) {
            log.error("Schema migration: days_elapsed backfill failed: {}. Accuracy metrics will "
                    + "exclude every un-backfilled row — rerun before trusting IC.", e.getMessage());
        }
    }

    /**
     * The conservative "publicly available from" estimate, as {@code FundamentalsHistoryService}
     * writes it: 31 March of the financial year plus the filing lag, flagged as estimated.
     */
    static final String FILL_ANNUAL_AVAILABILITY_SQL =
            "UPDATE annual_fundamentals SET available_from = (make_date(fiscal_year, 3, 31) + interval '"
                    + com.example.trading.fundamentals.FundamentalsHistoryService.ESTIMATED_FILING_LAG_MONTHS
                    + " months')::date, available_from_estimated = true "
                    + "WHERE available_from IS NULL AND fiscal_year IS NOT NULL AND source = 'XBRL'";

    /**
     * Give every annual row with no availability date the deterministic estimate (B-177).
     *
     * <p>96 rows (69 of them FY2026) were written before {@code available_from} existed and
     * have not been re-written since, so the point-in-time readers - the §58 lens back-test
     * first - treat those years as never public. The estimate needs no fetch and is the same one
     * the writer stores when a filing carries no broadcast date. Only rows with a null date are
     * touched, so a filed date is never replaced and a second boot changes nothing.
     */
    void fillEstimatedAnnualAvailability() {
        try {
            Integer pending = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM annual_fundamentals "
                            + "WHERE available_from IS NULL AND fiscal_year IS NOT NULL AND source = 'XBRL'",
                    Integer.class);
            if (pending == null || pending == 0) {
                return;
            }
            int updated = jdbc.update(FILL_ANNUAL_AVAILABILITY_SQL);
            log.warn("Schema migration: estimated available_from on {} of {} annual_fundamentals "
                    + "row(s) (31 March + {} months, flagged estimated; B-177).", updated, pending,
                    com.example.trading.fundamentals.FundamentalsHistoryService.ESTIMATED_FILING_LAG_MONTHS);
        } catch (Exception e) {
            log.error("Schema migration: annual availability fill failed: {}. Those years stay "
                    + "unavailable to point-in-time reads until it succeeds.", e.getMessage());
        }
    }

    private void migrateLobToText(String table, String column) {
        try {
            List<String> types = jdbc.queryForList(
                    "SELECT udt_name FROM information_schema.columns " +
                            "WHERE table_name = ? AND column_name = ?",
                    String.class, table, column);
            if (types.isEmpty()) {
                return; // Hibernate hasn't created the column yet; will be TEXT on first write
            }
            String type = types.get(0);
            if ("text".equalsIgnoreCase(type) || type.toLowerCase().startsWith("varchar")) {
                return; // already correct
            }
            if ("oid".equalsIgnoreCase(type)) {
                log.warn("Schema migration: converting {}.{} from oid→TEXT (audit data will be cleared).",
                        table, column);
                jdbc.execute("ALTER TABLE " + table + " DROP COLUMN " + column);
                jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " TEXT");
                log.info("Schema migration: {}.{} recreated as TEXT.", table, column);
            } else {
                log.warn("Schema migration: {}.{} has unexpected type '{}', leaving as-is.",
                        table, column, type);
            }
        } catch (Exception e) {
            log.error("Schema migration for {}.{} failed (non-fatal): {}",
                    table, column, e.getMessage());
        }
    }
}
