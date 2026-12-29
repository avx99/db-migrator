package com.avx.migration.engine;

import com.avx.migration.jobs.spec.Job;

import java.util.Map;

/**
 * A job known to DB Migrator, whatever its origin: an {@code @Executable} bean ({@code type = JAVA})
 * or a configured task ({@code SQL}, {@code TABLE_COPY}, {@code CSV_IMPORT}).
 */
public record JobDefinition(
        String name,
        String version,
        int order,
        String description,
        boolean enabled,
        String type,
        Job<?> job,
        Map<String, Object> details
) {
    public String key() {
        return version + "/" + name;
    }
}
