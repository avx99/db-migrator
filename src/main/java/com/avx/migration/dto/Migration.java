package com.avx.migration.dto;

import lombok.Builder;

import java.util.List;

/**
 * A version and its jobs.
 *
 * @param status aggregated status: PENDING, PARTIAL, MIGRATED, FAILED
 */
@Builder
public record Migration(
        String version,
        String status,
        List<Job> jobs
) {
}
