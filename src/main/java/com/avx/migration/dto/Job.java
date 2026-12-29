package com.avx.migration.dto;

import lombok.Builder;

import java.time.Instant;
import java.util.Map;

/**
 * Job as exposed by the REST API / UI.
 *
 * @param key        unique key ({@code version/name})
 * @param type       JAVA, SQL, TABLE_COPY or CSV_IMPORT
 * @param status     PENDING, RUNNING, MIGRATED, FAILED or ROLLED_BACK
 * @param details    type specific details (tables, scripts, class...)
 */
@Builder
public record Job(
        String key,
        String version,
        String name,
        String type,
        String description,
        Integer order,
        Boolean active,
        Boolean executed,
        Boolean rollBacked,
        String status,
        Instant lastRunAt,
        Long lastProcessed,
        String lastError,
        Map<String, Object> details
) {
}
