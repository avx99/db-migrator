package com.avx.migration.batch;

import com.avx.migration.batch.spec.Executor;
import com.avx.migration.batch.spec.ProgressListener;
import com.avx.migration.jobs.spec.Job;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Processes the batches of a job concurrently on Java 21 virtual threads.
 * <p>
 * At most {@code threads} batches run at the same time (bounded by a semaphore, which also keeps
 * the connection pools of the source and target databases from being exhausted). On the first
 * failing batch no new batch is started, running batches are allowed to finish, and the failure is
 * re-thrown so the engine can apply the rollback strategy.
 * <p>
 * Requirement: {@code Job#migrate(page, size, version)} must not depend on the previous page having
 * been processed (stable ORDER BY + offset paging, no "WHERE migrated = false" style paging).
 */
@Slf4j
public class ParallelExecutor implements Executor {

    private final Job<?> job;
    private final String version;
    private final int threads;
    private final ProgressListener listener;

    public ParallelExecutor(Job<?> job, String version, int threads, ProgressListener listener) {
        this.job = job;
        this.version = version;
        this.threads = Math.max(1, threads);
        this.listener = listener == null ? ProgressListener.NOOP : listener;
    }

    @Override
    public void execute(Integer batchSize) {
        long total = SequentialExecutor.sizeOf(job);
        long pages = Executor.pages(total, batchSize);
        log.info("[PARALLEL x{}] {} v{}: {} item(s), batch size {}, {} batch(es)",
                threads, job.getClass().getSimpleName(), version, total, batchSize, pages);
        listener.onProgress(0, total);

        var permits = new Semaphore(threads);
        var failed = new AtomicBoolean(false);
        var failure = new AtomicReference<Throwable>();
        var processed = new AtomicLong();
        var futures = new ArrayList<Future<?>>();

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int p = 0; p < pages && !failed.get(); p++) {
                final int page = p;
                permits.acquireUninterruptibly();
                if (failed.get()) {
                    permits.release();
                    break;
                }
                futures.add(pool.submit(() -> {
                    try {
                        job.migrate(page, batchSize, version);
                        long itemsInPage = Math.min(batchSize, total - (long) page * batchSize);
                        listener.onProgress(Math.min(total, processed.addAndGet(itemsInPage)), total);
                    } catch (Throwable t) {
                        if (failed.compareAndSet(false, true)) {
                            failure.set(t);
                        }
                        log.error("Batch {} of {} failed: {}", page + 1, job.getClass().getSimpleName(), t.getMessage());
                    } finally {
                        permits.release();
                    }
                }));
            }
            for (var future : futures) {
                try {
                    future.get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while waiting for batches", e);
                } catch (ExecutionException ignored) {
                    // failures are captured in the task itself
                }
            }
        }

        if (failure.get() != null) {
            var t = failure.get();
            throw t instanceof RuntimeException re ? re : new IllegalStateException(t.getMessage(), t);
        }
        log.info("[PARALLEL x{}] {} v{} completed, {} item(s) processed", threads, job.getClass().getSimpleName(), version, total);
    }

    @Override
    public void rollback() {
        log.info("Rolling back {} v{}", job.getClass().getSimpleName(), version);
        job.rollback(version);
    }
}
