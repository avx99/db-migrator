package com.avx.migration.batch;

import com.avx.migration.batch.spec.Executor;
import com.avx.migration.batch.spec.ProgressListener;
import com.avx.migration.jobs.spec.Job;
import lombok.extern.slf4j.Slf4j;

/**
 * Processes the batches of a job one after the other on the calling thread.
 */
@Slf4j
public class SequentialExecutor implements Executor {

    private final Job<?> job;
    private final String version;
    private final ProgressListener listener;

    public SequentialExecutor(Job<?> job, String version) {
        this(job, version, ProgressListener.NOOP);
    }

    public SequentialExecutor(Job<?> job, String version, ProgressListener listener) {
        this.job = job;
        this.version = version;
        this.listener = listener == null ? ProgressListener.NOOP : listener;
    }

    @Override
    public void execute(Integer batchSize) {
        long total = sizeOf(job);
        long pages = Executor.pages(total, batchSize);
        log.info("[SEQUENTIAL] {} v{}: {} item(s), batch size {}, {} batch(es)",
                job.getClass().getSimpleName(), version, total, batchSize, pages);

        long processed = 0;
        listener.onProgress(0, total);
        for (int page = 0; page < pages; page++) {
            job.migrate(page, batchSize, version);
            processed = Math.min(total, processed + batchSize);
            log.debug("Batch {}/{} done ({} / {})", page + 1, pages, processed, total);
            listener.onProgress(processed, total);
        }
        log.info("[SEQUENTIAL] {} v{} completed, {} item(s) processed", job.getClass().getSimpleName(), version, total);
    }

    @Override
    public void rollback() {
        log.info("Rolling back {} v{}", job.getClass().getSimpleName(), version);
        job.rollback(version);
    }

    static long sizeOf(Job<?> job) {
        Long size = job.getSize();
        return size == null ? 0 : Math.max(0, size);
    }
}
