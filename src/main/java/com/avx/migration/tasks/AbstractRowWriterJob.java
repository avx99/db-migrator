package com.avx.migration.tasks;

import com.avx.migration.datasource.DataSourceRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.util.LinkedCaseInsensitiveMap;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Shared logic of row based tasks: transform, map columns, stamp version, batch insert, rollback.
 */
@Slf4j
abstract class AbstractRowWriterJob implements TaskJob {

    protected final TaskProperties props;
    protected final DataSourceRegistry registry;
    private final Supplier<RowTransformer> transformer;
    private final ScriptRunner scripts;
    private volatile Map<String, Integer> targetColumnTypes;

    AbstractRowWriterJob(TaskProperties props, DataSourceRegistry registry, Supplier<RowTransformer> transformer,
                         ScriptRunner scripts) {
        this.props = props;
        this.registry = registry;
        this.transformer = transformer;
        this.scripts = scripts;
    }

    /** Transforms, maps and inserts {@code rows} into the target table in one transaction. */
    protected int write(List<Map<String, Object>> rows, String version) {
        var t = transformer.get();
        var out = new ArrayList<Map<String, Object>>(rows.size());
        for (var source : rows) {
            Map<String, Object> row = new LinkedCaseInsensitiveMap<>();
            row.putAll(source);
            if (t != null) {
                row = t.transform(row, version);
                if (row == null) {
                    continue;
                }
            }
            out.add(map(row, version));
        }
        if (out.isEmpty()) {
            return 0;
        }
        var columns = new ArrayList<>(out.getFirst().keySet());
        var types = targetColumnTypes();
        var sql = "INSERT INTO " + props.getTargetTable() + " (" + String.join(", ", columns) + ") VALUES ("
                + String.join(", ", columns.stream().map(c -> "?").toList()) + ")";

        registry.transactionTemplate(props.getTarget()).executeWithoutResult(status ->
                registry.jdbc(props.getTarget()).batchUpdate(sql, new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws SQLException {
                        var row = out.get(i);
                        for (int c = 0; c < columns.size(); c++) {
                            bind(ps, c + 1, row.get(columns.get(c)), types.get(columns.get(c).toLowerCase()));
                        }
                    }

                    @Override
                    public int getBatchSize() {
                        return out.size();
                    }
                }));
        return out.size();
    }

    private Map<String, Object> map(Map<String, Object> row, String version) {
        Map<String, Object> target = new LinkedHashMap<>();
        if (props.getColumns().isEmpty()) {
            target.putAll(row);
        } else {
            props.getColumns().forEach((targetColumn, sourceColumn) -> target.put(targetColumn, row.get(sourceColumn)));
        }
        if (props.getVersionColumn() != null && !props.getVersionColumn().isBlank()) {
            target.put(props.getVersionColumn(), version);
        }
        return target;
    }

    private static void bind(PreparedStatement ps, int index, Object value, Integer sqlType) throws SQLException {
        if (value instanceof String s && s.isEmpty() && sqlType != null && !isText(sqlType)) {
            value = null;
        }
        if (value == null) {
            ps.setNull(index, sqlType == null ? Types.NULL : sqlType);
        } else if (sqlType == null || sqlType == Types.OTHER) {
            ps.setObject(index, value);
        } else {
            ps.setObject(index, value, sqlType);
        }
    }

    private static boolean isText(int type) {
        return type == Types.VARCHAR || type == Types.CHAR || type == Types.LONGVARCHAR || type == Types.NVARCHAR
                || type == Types.NCHAR || type == Types.LONGNVARCHAR || type == Types.CLOB || type == Types.NCLOB;
    }

    /** Column types of the target table, so string values (CSV) are converted by the driver. */
    private Map<String, Integer> targetColumnTypes() {
        if (targetColumnTypes == null) {
            synchronized (this) {
                if (targetColumnTypes == null) {
                    var types = new LinkedHashMap<String, Integer>();
                    try {
                        registry.jdbc(props.getTarget()).query("SELECT * FROM " + props.getTargetTable() + " WHERE 1 = 0",
                                (org.springframework.jdbc.core.ResultSetExtractor<Void>) rs -> {
                                    var meta = rs.getMetaData();
                                    for (int i = 1; i <= meta.getColumnCount(); i++) {
                                        types.put(meta.getColumnLabel(i).toLowerCase(), meta.getColumnType(i));
                                    }
                                    return null;
                                });
                    } catch (Exception e) {
                        log.warn("Cannot read column types of {}: {}", props.getTargetTable(), e.getMessage());
                    }
                    targetColumnTypes = types;
                }
            }
        }
        return targetColumnTypes;
    }

    @Override
    public void rollback(String version) {
        if (props.getRollbackSql() != null && !props.getRollbackSql().isBlank()) {
            log.info("Rolling back '{}' with rollback-sql", props.getName());
            scripts.run(props.getTarget(), List.of(), props.getRollbackSql(), version);
        } else if (props.getVersionColumn() != null && !props.getVersionColumn().isBlank()) {
            int deleted = registry.transactionTemplate(props.getTarget()).execute(status -> registry.jdbc(props.getTarget())
                    .update("DELETE FROM " + props.getTargetTable() + " WHERE " + props.getVersionColumn() + " = ?", version));
            log.info("Rolled back '{}': {} row(s) of version {} deleted from {}", props.getName(), deleted, version,
                    props.getTargetTable());
        } else {
            log.warn("Task '{}' has neither version-column nor rollback-sql: nothing to roll back", props.getName());
        }
    }

    @Override
    public TaskProperties properties() {
        return props;
    }

    protected Map<String, Object> baseDescription() {
        var d = new LinkedHashMap<String, Object>();
        if (props.getSource() != null) d.put("source", props.getSource());
        d.put("target", props.getTarget());
        d.put("targetTable", props.getTargetTable());
        if (!props.getColumns().isEmpty()) d.put("columns", props.getColumns());
        if (props.getTransformer() != null) d.put("transformer", props.getTransformer());
        if (props.getVersionColumn() != null) d.put("versionColumn", props.getVersionColumn());
        if (props.getRollbackSql() != null) d.put("rollbackSql", props.getRollbackSql());
        return d;
    }
}
