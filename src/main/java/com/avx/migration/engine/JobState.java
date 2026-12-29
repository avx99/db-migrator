package com.avx.migration.engine;

/** Current state of a job, derived from the history. */
public enum JobState {
    PENDING, RUNNING, MIGRATED, FAILED, ROLLED_BACK
}
