package com.avx.migration.history;

import com.avx.migration.enumeration.EventType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JDBC history storage. Uses plain, portable SQL (no identity columns, no vendor types) so it works on
 * PostgreSQL, MySQL/MariaDB, SQL Server, Oracle and H2. Tables are created at startup when missing.
 */
@Slf4j
public class JdbcHistoryRepository implements HistoryRepository {

    private static final int MAX_TEXT = 3900;

    private final JdbcTemplate jdbc;
    private final String executions;
    private final String events;

    public JdbcHistoryRepository(JdbcTemplate jdbc, String prefix, boolean initializeSchema) {
        this.jdbc = jdbc;
        this.executions = prefix + "execution";
        this.events = prefix + "event";
        if (initializeSchema) {
            initializeSchema();
        }
    }

    private void initializeSchema() {
        if (!tableExists(executions)) {
            log.info("Creating history table {}", executions);
            jdbc.execute("CREATE TABLE " + executions + " ("
                    + "id VARCHAR(36) NOT NULL PRIMARY KEY, "
                    + "run_id VARCHAR(36), "
                    + "operation VARCHAR(16) NOT NULL, "
                    + "job_version VARCHAR(64) NOT NULL, "
                    + "job_name VARCHAR(255) NOT NULL, "
                    + "job_type VARCHAR(32), "
                    + "status VARCHAR(16) NOT NULL, "
                    + "total_items NUMERIC(19), "
                    + "processed_items NUMERIC(19), "
                    + "started_at TIMESTAMP NOT NULL, "
                    + "finished_at TIMESTAMP, "
                    + "error_message VARCHAR(4000))");
        }
        if (!tableExists(events)) {
            log.info("Creating history table {}", events);
            jdbc.execute("CREATE TABLE " + events + " ("
                    + "id VARCHAR(36) NOT NULL PRIMARY KEY, "
                    + "execution_id VARCHAR(36) NOT NULL, "
                    + "event_level VARCHAR(8) NOT NULL, "
                    + "event_message VARCHAR(4000), "
                    + "created_at TIMESTAMP NOT NULL)");
        }
    }

    private boolean tableExists(String table) {
        return Boolean.TRUE.equals(jdbc.execute((java.sql.Connection connection) -> {
            var meta = connection.getMetaData();
            for (var candidate : new String[]{table, table.toUpperCase(), table.toLowerCase()}) {
                try (var rs = meta.getTables(connection.getCatalog(), null, candidate, new String[]{"TABLE"})) {
                    if (rs.next()) {
                        return true;
                    }
                }
            }
            return false;
        }));
    }

    @Override
    public void insert(Execution e) {
        jdbc.update("INSERT INTO " + executions + " (id, run_id, operation, job_version, job_name, job_type, status, "
                        + "total_items, processed_items, started_at, finished_at, error_message) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                e.getId(), e.getRunId(), e.getOperation().name(), e.getVersion(), e.getJob(), e.getJobType(),
                e.getStatus().name(), e.getTotal(), e.getProcessed(), ts(e.getStartedAt()), ts(e.getFinishedAt()),
                truncate(e.getError()));
    }

    @Override
    public void update(Execution e) {
        jdbc.update("UPDATE " + executions + " SET status = ?, total_items = ?, processed_items = ?, finished_at = ?, "
                        + "error_message = ? WHERE id = ?",
                e.getStatus().name(), e.getTotal(), e.getProcessed(), ts(e.getFinishedAt()), truncate(e.getError()), e.getId());
    }

    @Override
    public void addEvent(String executionId, EventType level, String message) {
        jdbc.update("INSERT INTO " + events + " (id, execution_id, event_level, event_message, created_at) VALUES (?,?,?,?,?)",
                UUID.randomUUID().toString(), executionId, level.name(), truncate(message), ts(Instant.now()));
    }

    @Override
    public List<Execution> findExecutions(int limit) {
        var query = "SELECT * FROM " + executions + " ORDER BY started_at DESC";
        var limited = new JdbcTemplate(jdbc.getDataSource());
        limited.setMaxRows(limit);
        return limited.query(query, EXECUTION_MAPPER);
    }

    @Override
    public Optional<Execution> findExecution(String id) {
        return jdbc.query("SELECT * FROM " + executions + " WHERE id = ?", EXECUTION_MAPPER, id).stream().findFirst();
    }

    @Override
    public List<HistoryEvent> findEvents(String executionId) {
        return jdbc.query("SELECT * FROM " + events + " WHERE execution_id = ? ORDER BY created_at",
                (rs, i) -> new HistoryEvent(rs.getString("id"), rs.getString("execution_id"),
                        EventType.valueOf(rs.getString("event_level")), rs.getString("event_message"),
                        instant(rs.getTimestamp("created_at"))),
                executionId);
    }

    @Override
    public List<Execution> findAllChronological() {
        return jdbc.query("SELECT * FROM " + executions + " ORDER BY started_at", EXECUTION_MAPPER);
    }

    @Override
    public boolean persistent() {
        return true;
    }

    private static final RowMapper<Execution> EXECUTION_MAPPER = (rs, i) -> Execution.builder()
            .id(rs.getString("id"))
            .runId(rs.getString("run_id"))
            .operation(OperationType.valueOf(rs.getString("operation")))
            .version(rs.getString("job_version"))
            .job(rs.getString("job_name"))
            .jobType(rs.getString("job_type"))
            .status(ExecutionStatus.valueOf(rs.getString("status")))
            .total(rs.getLong("total_items"))
            .processed(rs.getLong("processed_items"))
            .startedAt(instant(rs.getTimestamp("started_at")))
            .finishedAt(instant(rs.getTimestamp("finished_at")))
            .error(rs.getString("error_message"))
            .build();

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    private static String truncate(String value) {
        return value == null || value.length() <= MAX_TEXT ? value : value.substring(0, MAX_TEXT) + "...";
    }
}
