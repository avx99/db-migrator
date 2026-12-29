package com.avx.migration.history;

import com.avx.migration.enumeration.EventType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Non-persistent history, used when no history data source is configured. */
public class InMemoryHistoryRepository implements HistoryRepository {

    private final List<Execution> executions = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<String, List<HistoryEvent>> events = new ConcurrentHashMap<>();

    @Override
    public void insert(Execution execution) {
        executions.add(copy(execution));
    }

    @Override
    public void update(Execution execution) {
        executions.replaceAll(e -> e.getId().equals(execution.getId()) ? copy(execution) : e);
    }

    @Override
    public void addEvent(String executionId, EventType level, String message) {
        events.computeIfAbsent(executionId, k -> new CopyOnWriteArrayList<>())
                .add(new HistoryEvent(UUID.randomUUID().toString(), executionId, level, message, Instant.now()));
    }

    @Override
    public List<Execution> findExecutions(int limit) {
        var list = new ArrayList<>(executions);
        list.sort(Comparator.comparing(Execution::getStartedAt).reversed());
        return list.stream().limit(limit).toList();
    }

    @Override
    public Optional<Execution> findExecution(String id) {
        return executions.stream().filter(e -> e.getId().equals(id)).findFirst();
    }

    @Override
    public List<HistoryEvent> findEvents(String executionId) {
        return List.copyOf(events.getOrDefault(executionId, List.of()));
    }

    @Override
    public List<Execution> findAllChronological() {
        var list = new ArrayList<>(executions);
        list.sort(Comparator.comparing(Execution::getStartedAt));
        return list;
    }

    @Override
    public boolean persistent() {
        return false;
    }

    private static Execution copy(Execution e) {
        return e.toBuilder().build();
    }
}
