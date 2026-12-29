package com.avx.migration.config;

/**
 * Strategy used to process the batches of a job.
 */
public enum ExecutorType {

    /** Batches are processed one after the other on the calling thread. */
    SEQUENTIAL,

    /**
     * Batches of the same job are processed concurrently on virtual threads, bounded by
     * {@code migration.parallel.threads}. Jobs themselves still run one after the other, in
     * version/order sequence, so cross-job ordering guarantees are preserved.
     * <p>
     * {@code Job#migrate(page, size, version)} must be safe to call concurrently for different pages.
     */
    PARALLEL
}
