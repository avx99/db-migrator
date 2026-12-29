package com.avx.migration.jobs;

import com.avx.migration.config.MigrationMode;
import com.avx.migration.config.MigrationUtilsProperties;
import com.avx.migration.config.RollbackStrategy;
import com.avx.migration.dto.Job;
import com.avx.migration.dto.Migration;
import com.avx.migration.engine.JobCatalog;
import com.avx.migration.engine.JobDefinition;
import com.avx.migration.engine.JobState;
import com.avx.migration.engine.MigrationEngine;
import com.avx.migration.engine.RunSummary;
import com.avx.migration.jobs.spec.MigrationLauncher;
import com.avx.migration.jobs.spec.MigrationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Startup launcher (NON_INTERACTIVE mode) and default {@link MigrationService} implementation.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Launcher implements MigrationService, MigrationLauncher {

    private final MigrationUtilsProperties properties;
    private final MigrationEngine engine;
    private final JobCatalog catalog;

    @Override
    public void jobLauncher() {
        var jobs = catalog.all();
        log.info("DB Migrator started: mode={}, executor={}, rollback-strategy={}, {} job(s)",
                properties.getMode(), properties.getExecutor(), properties.getRollbackStrategy(), jobs.size());

        if (properties.getMode() == MigrationMode.INTERACTIVE) {
            log.info("INTERACTIVE mode: jobs are launched manually through the REST API{}",
                    properties.getUi().isEnabled() ? " or the UI on port " + properties.getUi().getPort() : "");
            return;
        }
        if (!properties.isEnabled()) {
            log.info("Migration is disabled (migration.enabled=false), skipping job execution");
            return;
        }
        if (jobs.isEmpty()) {
            log.warn("No jobs found to execute");
            return;
        }
        if (properties.getRollbackStrategy() == RollbackStrategy.NONE) {
            log.warn("No rollback strategy is applied");
        }
        var versions = engine.versions();
        var first = versions.getFirst();
        var lastVersion = versions.getLast();

        RunSummary result = properties.getRollbackStrategy() == RollbackStrategy.FORCE
                ? engine.rollback(lastVersion, first, false)
                : engine.migrate(first, lastVersion, false);
        log.info("DB Migrator startup run finished: {} - {}", result.getStatus(), result.getMessage());
    }

    @Override
    public List<Migration> getMigrations() {
        var states = engine.jobStates();
        var byVersion = new LinkedHashMap<String, List<Job>>();
        for (JobDefinition def : catalog.all()) {
            var view = states.get(def.key());
            var state = view == null ? JobState.PENDING : view.state();
            var last = view == null ? null : view.lastExecution();
            byVersion.computeIfAbsent(def.version(), v -> new ArrayList<>()).add(Job.builder()
                    .key(def.key())
                    .version(def.version())
                    .name(def.name())
                    .type(def.type())
                    .description(def.description())
                    .order(def.order())
                    .active(def.enabled())
                    .executed(state == JobState.MIGRATED)
                    .rollBacked(state == JobState.ROLLED_BACK)
                    .status(state.name())
                    .lastRunAt(last == null ? null : last.getStartedAt())
                    .lastProcessed(last == null ? null : last.getProcessed())
                    .lastError(last == null ? null : last.getError())
                    .details(def.details())
                    .build());
        }
        var result = new ArrayList<Migration>();
        byVersion.forEach((version, jobs) -> result.add(new Migration(version, aggregate(jobs), jobs)));
        return result;
    }

    private static String aggregate(List<Job> jobs) {
        var active = jobs.stream().filter(Job::active).toList();
        if (active.stream().anyMatch(j -> "FAILED".equals(j.status()))) return "FAILED";
        if (active.stream().anyMatch(j -> "RUNNING".equals(j.status()))) return "RUNNING";
        if (!active.isEmpty() && active.stream().allMatch(j -> "MIGRATED".equals(j.status()))) return "MIGRATED";
        if (active.stream().anyMatch(j -> "MIGRATED".equals(j.status()))) return "PARTIAL";
        return "PENDING";
    }

    @Override
    public void migrate(String from, String to) {
        engine.migrate(from, to, false);
    }

    @Override
    public void rollback(String from, String to) {
        engine.rollback(from, to, false);
    }
}
