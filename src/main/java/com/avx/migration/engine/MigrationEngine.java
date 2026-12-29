package com.avx.migration.engine;

import com.avx.migration.config.MigrationUtilsProperties;
import com.avx.migration.config.RollbackStrategy;
import com.avx.migration.enumeration.EventType;
import com.avx.migration.events.MigrationEvent;
import com.avx.migration.events.MigrationEventBus;
import com.avx.migration.history.Execution;
import com.avx.migration.history.ExecutionStatus;
import com.avx.migration.history.HistoryRepository;
import com.avx.migration.history.OperationType;
import com.avx.migration.utils.VersionsUtils;
import com.avx.migration.utils.factory.ExecutorFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Runs migrations and rollbacks over a version range, applies the rollback strategy, records history
 * and publishes events. Only one run can be active at a time.
 */
@Slf4j
@Component
public class MigrationEngine {

    private final MigrationUtilsProperties properties;
    private final JobCatalog catalog;
    private final HistoryRepository history;
    private final MigrationEventBus bus;
    private final ReentrantLock lock = new ReentrantLock();
    private final AtomicReference<RunSummary> current = new AtomicReference<>();
    private final AtomicReference<RunSummary> last = new AtomicReference<>();

    public MigrationEngine(MigrationUtilsProperties properties, JobCatalog catalog, HistoryRepository history,
                           MigrationEventBus bus) {
        this.properties = properties;
        this.catalog = catalog;
        this.history = history;
        this.bus = bus;
    }

    // ------------------------------------------------------------------ queries

    public boolean isRunning() {
        return current.get() != null;
    }

    public RunSummary currentRun() {
        return current.get();
    }

    public RunSummary lastRun() {
        return last.get();
    }

    /** State of every job, computed from history (oldest to newest execution). */
    public Map<String, JobStatusView> jobStates() {
        var states = new HashMap<String, JobStatusView>();
        for (var e : history.findAllChronological()) {
            JobState state = switch (e.getStatus()) {
                case RUNNING -> JobState.RUNNING;
                case FAILED -> JobState.FAILED;
                case SUCCESS -> e.getOperation() == OperationType.MIGRATE ? JobState.MIGRATED : JobState.ROLLED_BACK;
                case SKIPPED -> null;
            };
            if (state != null) {
                states.put(e.jobKey(), new JobStatusView(state, e));
            }
        }
        return states;
    }

    public record JobStatusView(JobState state, Execution lastExecution) {
    }

    // ------------------------------------------------------------------ commands

    /**
     * Migrates every enabled job whose version is in {@code [from, to]} (bounds in any order).
     *
     * @param force re-run jobs already migrated
     */
    public RunSummary migrate(String from, String to, boolean force) {
        var range = range(from, to);
        var jobs = jobsIn(range[0], range[1]);
        return run(OperationType.MIGRATE, range[0], range[1], jobs, force);
    }

    /**
     * Rolls back every enabled job whose version is in {@code [to, from]} (inclusive, bounds in any
     * order), newest version and highest order first.
     *
     * @param force also roll back jobs that are not currently migrated
     */
    public RunSummary rollback(String from, String to, boolean force) {
        var range = range(from, to);
        var jobs = new ArrayList<>(jobsIn(range[0], range[1]));
        jobs.sort(JobCatalog.EXECUTION_ORDER.reversed());
        return run(OperationType.ROLLBACK, range[1], range[0], jobs, force);
    }

    /** Runs a single job (UI "run this job" action). */
    public RunSummary runJob(String key, OperationType operation) {
        var job = catalog.byKey().get(key);
        if (job == null) {
            throw new IllegalArgumentException("Unknown job " + key);
        }
        return run(operation, job.version(), job.version(), List.of(job), true);
    }

    private String[] range(String from, String to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("'from' and 'to' versions are required");
        }
        return VersionsUtils.compareVersions(from, to) <= 0 ? new String[]{from, to} : new String[]{to, from};
    }

    private List<JobDefinition> jobsIn(String min, String max) {
        return catalog.all().stream()
                .filter(JobDefinition::enabled)
                .filter(j -> VersionsUtils.isVersionInRange(j.version(), min, max))
                .toList();
    }

    private RunSummary run(OperationType operation, String from, String to, List<JobDefinition> jobs, boolean force) {
        if (!lock.tryLock()) {
            throw new IllegalStateException("A migration is already running: " + current.get());
        }
        var summary = RunSummary.builder()
                .runId(UUID.randomUUID().toString())
                .operation(operation).from(from).to(to)
                .status(RunSummary.Status.RUNNING)
                .jobsTotal(jobs.size())
                .startedAt(Instant.now())
                .build();
        current.set(summary);
        publishRun(summary, operation + " " + from + " -> " + to + " started (" + jobs.size() + " job(s))");
        try {
            var states = jobStates();
            var done = new ArrayList<JobDefinition>();
            for (var job : jobs) {
                if (!force && properties.isSkipExecuted() && shouldSkip(operation, states.get(job.key()))) {
                    summary.setJobsSkipped(summary.getJobsSkipped() + 1);
                    log.info("Skipping {} ({}): already {}", job.key(), operation,
                            operation == OperationType.MIGRATE ? "migrated" : "not migrated");
                    continue;
                }
                summary.setCurrentJob(job.key());
                publishRun(summary, "Running " + job.key());
                boolean ok = execute(summary.getRunId(), job, operation);
                summary.setJobsDone(summary.getJobsDone() + 1);
                if (ok) {
                    done.add(job);
                    continue;
                }
                // failure
                if (operation == OperationType.MIGRATE && properties.getRollbackStrategy() == RollbackStrategy.ON_ERROR) {
                    done.add(job);
                    var toRollback = new ArrayList<>(done);
                    toRollback.sort(JobCatalog.EXECUTION_ORDER.reversed());
                    log.warn("ON_ERROR rollback strategy: rolling back {} job(s) of this run", toRollback.size());
                    for (var r : toRollback) {
                        execute(summary.getRunId(), r, OperationType.ROLLBACK);
                    }
                    return finish(summary, RunSummary.Status.FAILED,
                            job.key() + " failed, " + toRollback.size() + " job(s) rolled back (ON_ERROR)");
                }
                return finish(summary, RunSummary.Status.FAILED, job.key() + " failed, run stopped");
            }
            return finish(summary, RunSummary.Status.SUCCESS, operation + " completed: " + summary.getJobsDone()
                    + " job(s) executed, " + summary.getJobsSkipped() + " skipped");
        } catch (RuntimeException e) {
            log.error("Run {} aborted", summary.getRunId(), e);
            return finish(summary, RunSummary.Status.FAILED, e.getMessage());
        } finally {
            current.set(null);
            lock.unlock();
        }
    }

    private static boolean shouldSkip(OperationType operation, JobStatusView view) {
        var state = view == null ? JobState.PENDING : view.state();
        return operation == OperationType.MIGRATE
                ? state == JobState.MIGRATED
                : state != JobState.MIGRATED && state != JobState.FAILED;
    }

    private RunSummary finish(RunSummary summary, RunSummary.Status status, String message) {
        summary.setStatus(status);
        summary.setFinishedAt(Instant.now());
        summary.setCurrentJob(null);
        summary.setMessage(message);
        last.set(summary.toBuilder().build());
        if (status == RunSummary.Status.SUCCESS) {
            log.info(message);
        } else {
            log.error(message);
        }
        publishRun(summary, message);
        return summary;
    }

    /** Executes one job and records it. Returns {@code false} on failure (never throws). */
    private boolean execute(String runId, JobDefinition job, OperationType operation) {
        var execution = Execution.builder()
                .id(UUID.randomUUID().toString())
                .runId(runId)
                .operation(operation)
                .version(job.version())
                .job(job.name())
                .jobType(job.type())
                .status(ExecutionStatus.RUNNING)
                .startedAt(Instant.now())
                .build();
        history.insert(execution);
        event(execution, EventType.INFO, operation + " of " + job.key() + " (" + job.type() + ") started");

        var processed = new AtomicLong();
        var lastPublish = new AtomicLong();
        var executor = ExecutorFactory.getExecutor(properties.getExecutor(), job.job(), job.version(),
                properties.getParallel().getThreads(), (done, total) -> {
                    processed.set(done);
                    execution.setTotal(total);
                    long now = System.currentTimeMillis();
                    if (done == total || now - lastPublish.get() > 200) {
                        lastPublish.set(now);
                        var data = new LinkedHashMap<String, Object>();
                        data.put("processed", done);
                        data.put("total", total);
                        bus.publish(MigrationEvent.of(MigrationEvent.Kind.PROGRESS, EventType.INFO,
                                job.key() + ": " + done + "/" + total, execution.getId(), job.name(), job.version(), data));
                    }
                });
        try {
            if (operation == OperationType.MIGRATE) {
                executor.execute(properties.getBatchSize());
            } else {
                executor.rollback();
            }
            execution.setProcessed(processed.get());
            execution.setStatus(ExecutionStatus.SUCCESS);
            execution.setFinishedAt(Instant.now());
            history.update(execution);
            long ms = execution.getFinishedAt().toEpochMilli() - execution.getStartedAt().toEpochMilli();
            event(execution, EventType.INFO, operation + " of " + job.key() + " succeeded in " + ms + " ms"
                    + (operation == OperationType.MIGRATE ? " (" + processed.get() + " item(s))" : ""));
            return true;
        } catch (Throwable t) {
            log.error("{} of {} failed", operation, job.key(), t);
            execution.setProcessed(processed.get());
            execution.setStatus(ExecutionStatus.FAILED);
            execution.setFinishedAt(Instant.now());
            execution.setError(rootMessage(t));
            history.update(execution);
            event(execution, EventType.ERROR, operation + " of " + job.key() + " failed: " + rootMessage(t));
            return false;
        }
    }

    private void event(Execution execution, EventType level, String message) {
        history.addEvent(execution.getId(), level, message);
        bus.publish(MigrationEvent.of(MigrationEvent.Kind.EVENT, level, message, execution.getId(),
                execution.getJob(), execution.getVersion(), Map.of("status", execution.getStatus().name())));
    }

    private void publishRun(RunSummary summary, String message) {
        var data = new LinkedHashMap<String, Object>();
        data.put("run", summary.toBuilder().build());
        bus.status(message, data);
    }

    private static String rootMessage(Throwable t) {
        var root = t;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        var msg = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        return root == t ? msg : t.getClass().getSimpleName() + ": " + msg;
    }

    /** Ordered list of versions known by the catalog. */
    public List<String> versions() {
        return catalog.all().stream().map(JobDefinition::version).distinct()
                .sorted(Comparator.comparing(v -> v, VersionsUtils.COMPARATOR)).toList();
    }
}
