package com.avx.migration.jobs.spec;

import com.avx.migration.dto.Migration;

import java.util.List;

/**
 * Programmatic API of DB Migrator (inject it anywhere in your application).
 */
public interface MigrationService {

    /** Every version with its jobs and their current status. */
    List<Migration> getMigrations();

    /** Migrates the versions in {@code [from, to]}, skipping jobs already migrated. */
    void migrate(String from, String to);

    /** Rolls back the versions in {@code [to, from]}, newest first. */
    void rollback(String from, String to);
}
