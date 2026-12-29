package com.avx.migration.batch.spec;

/**
 * Receives batch progress from an {@link Executor}.
 */
@FunctionalInterface
public interface ProgressListener {

    ProgressListener NOOP = (processed, total) -> { };

    /**
     * @param processed number of items processed so far
     * @param total     total number of items of the job
     */
    void onProgress(long processed, long total);
}
