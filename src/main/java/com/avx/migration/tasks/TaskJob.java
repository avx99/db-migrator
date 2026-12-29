package com.avx.migration.tasks;

import com.avx.migration.jobs.spec.Job;
import com.avx.migration.jobs.spec.Migrable;

import java.util.Map;

/** A {@link Job} built from configuration. */
public interface TaskJob extends Job<Migrable> {

    TaskProperties properties();

    /** Details shown in the UI (tables, scripts, data sources...). */
    Map<String, Object> describe();
}
