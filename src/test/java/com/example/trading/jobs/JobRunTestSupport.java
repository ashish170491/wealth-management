package com.example.trading.jobs;

/**
 * Lets a test outside this package run a scheduled method inside a recorded run and read back
 * what the job said about itself (SPEC §56), without widening {@link JobRunContext}'s API.
 */
public final class JobRunTestSupport {

    private JobRunTestSupport() {
    }

    /** Starts an automatic (not manual) run on the current thread. */
    public static void beginRun(String jobKey) {
        JobRunContext.begin(new JobRunContext.ActiveRun(1L, jobKey));
    }

    /** The reason the job gave for skipping, or null when it did not skip. */
    public static String skipReason() {
        JobRunContext.ActiveRun run = JobRunContext.current();
        return run == null ? null : run.explicitSkipReason;
    }

    public static void endRun() {
        JobRunContext.end();
    }
}
