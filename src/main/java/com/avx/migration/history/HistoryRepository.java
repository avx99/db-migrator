package com.avx.migration.history;

import com.avx.migration.enumeration.EventType;

import java.util.List;
import java.util.Optional;

/**
 * Storage of execution history and events.
 * <p>
 * DB Migrator uses a JDBC implementation when {@code migration.history.datasource} (or the v1
 * {@code migration.datasource}) is configured, and an in-memory one otherwise.
 */
public interface HistoryRepository {

    void insert(Execution execution);

    void update(Execution execution);

    void addEvent(String executionId, EventType level, String message);

    /** Most recent first. */
    List<Execution> findExecutions(int limit);

    Optional<Execution> findExecution(String id);

    List<HistoryEvent> findEvents(String executionId);

    /** Every execution, oldest first. Used to compute the state of each job. */
    List<Execution> findAllChronological();

    /** {@code true} when the history survives restarts. */
    boolean persistent();
}
