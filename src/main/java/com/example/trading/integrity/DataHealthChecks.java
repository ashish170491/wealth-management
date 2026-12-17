package com.example.trading.integrity;

import java.util.List;

/**
 * Where the data-health findings come from, for a caller that must not depend on the dashboard.
 *
 * <p>The dashboard composes the checks and nothing may depend on that package, so it implements this
 * port and the morning briefing reads it. One set of findings, so the email and the Data health
 * screen cannot disagree (SPEC 44.6).
 */
public interface DataHealthChecks {

    /** Every check, passes included. DB-only. */
    List<DataHealth.Finding> currentFindings();
}
