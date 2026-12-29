package com.avx.migration.history;

import com.avx.migration.enumeration.EventType;

import java.time.Instant;

/** An event attached to an {@link Execution}. */
public record HistoryEvent(String id, String executionId, EventType level, String message, Instant createdAt) {
}
