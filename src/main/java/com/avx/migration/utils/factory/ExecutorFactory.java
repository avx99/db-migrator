package com.avx.migration.utils.factory;

import com.avx.migration.batch.ParallelExecutor;
import com.avx.migration.batch.SequentialExecutor;
import com.avx.migration.batch.spec.Executor;
import com.avx.migration.batch.spec.ProgressListener;
import com.avx.migration.config.ExecutorType;
import com.avx.migration.jobs.spec.Job;

/**
 * Creates {@link Executor}s for a given {@link ExecutorType}.
 */
public final class ExecutorFactory {

    private ExecutorFactory() {
    }

    /** v1 signature: sequential defaults, no progress reporting. */
    public static Executor getExecutor(ExecutorType type, Job<?> job, String version) {
        return getExecutor(type, job, version, 4, ProgressListener.NOOP);
    }

    public static Executor getExecutor(ExecutorType type, Job<?> job, String version, int threads, ProgressListener listener) {
        if (type == null) {
            type = ExecutorType.SEQUENTIAL;
        }
        return switch (type) {
            case SEQUENTIAL -> new SequentialExecutor(job, version, listener);
            case PARALLEL -> new ParallelExecutor(job, version, threads, listener);
        };
    }
}
