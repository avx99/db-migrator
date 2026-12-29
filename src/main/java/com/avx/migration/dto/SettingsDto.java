package com.avx.migration.dto;

import com.avx.migration.config.ExecutorType;
import com.avx.migration.config.MigrationMode;
import com.avx.migration.config.RollbackStrategy;

/**
 * Runtime-editable settings. Changes apply to the next run and are not persisted to application.yml.
 * {@code mode} is read-only (it decides which beans exist).
 */
public record SettingsDto(
        Integer batchSize,
        ExecutorType executor,
        Integer parallelThreads,
        RollbackStrategy rollbackStrategy,
        Boolean skipExecuted,
        MigrationMode mode
) {
}
