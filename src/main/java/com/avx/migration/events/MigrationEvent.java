package com.avx.migration.events;

import com.avx.migration.enumeration.EventType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Something that happened while DB Migrator was working, streamed to the UI.
 *
 * @param id          unique id
 * @param kind        {@link Kind}
 * @param level       severity
 * @param message     human readable message
 * @param executionId history execution the event belongs to (may be null)
 * @param job         job name (may be null)
 * @param version     job version (may be null)
 * @param timestamp   when it happened
 * @param data        extra structured data (progress counters, run status...)
 */
public record MigrationEvent(
        String id,
        Kind kind,
        EventType level,
        String message,
        String executionId,
        String job,
        String version,
        Instant timestamp,
        Map<String, Object> data
) {
    public enum Kind {
        /** Business event of a job execution, persisted in history. */
        EVENT,
        /** Captured log line. */
        LOG,
        /** Batch progress of a running job. */
        PROGRESS,
        /** Run started / finished, settings changed... */
        STATUS
    }

    public static MigrationEvent of(Kind kind, EventType level, String message, String executionId,
                                    String job, String version, Map<String, Object> data) {
        return new MigrationEvent(UUID.randomUUID().toString(), kind, level, message, executionId, job, version,
                Instant.now(), data == null ? Map.of() : data);
    }
}
