package com.avx.migration.batch.spec;

/**
 * Processes a job in batches.
 * <p>
 * The job's {@code getSize()} is split in pages of {@code batchSize} items and
 * {@code Job#migrate(page, batchSize, version)} is called once per page. Implementations decide
 * how pages are scheduled (one after the other, concurrently...).
 */
public interface Executor {

    /**
     * Executes every batch of the job.
     *
     * @param batchSize the number of records to process in each batch
     * @throws RuntimeException the first failure of a batch, after which no new batch is started
     */
    void execute(Integer batchSize);

    /** Executes the rollback of the job's version. */
    void rollback();

    /** Number of pages needed to process {@code total} items. */
    static long pages(long total, int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batch-size must be > 0");
        }
        return (total + batchSize - 1) / batchSize;
    }
}
