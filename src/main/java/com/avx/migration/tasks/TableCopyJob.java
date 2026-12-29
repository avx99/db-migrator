package com.avx.migration.tasks;

import com.avx.migration.datasource.DataSourceRegistry;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;
import java.util.function.Supplier;

/**
 * {@link TaskType#TABLE_COPY}: pages through a table (or query) of {@code source} and inserts the rows in
 * {@code target-table} of {@code target}. Paging uses {@code ORDER BY order-by} + LIMIT/OFFSET (or
 * OFFSET/FETCH depending on the vendor), so pages are independent and the task is PARALLEL-safe.
 */
@Slf4j
class TableCopyJob extends AbstractRowWriterJob {

    private volatile SqlDialect dialect;

    TableCopyJob(TaskProperties props, DataSourceRegistry registry, Supplier<RowTransformer> transformer, ScriptRunner scripts) {
        super(props, registry, transformer, scripts);
    }

    private String baseQuery() {
        String base;
        if (props.getSourceQuery() != null && !props.getSourceQuery().isBlank()) {
            base = props.getSourceQuery().trim();
        } else {
            base = "SELECT * FROM " + props.getSourceTable();
            if (props.getWhere() != null && !props.getWhere().isBlank()) {
                base += " WHERE " + props.getWhere();
            }
        }
        if (props.getOrderBy() != null && !props.getOrderBy().isBlank()) {
            base += " ORDER BY " + props.getOrderBy();
        }
        return base;
    }

    @Override
    public Long getSize() {
        String count;
        if (props.getSourceQuery() != null && !props.getSourceQuery().isBlank()) {
            count = "SELECT COUNT(*) FROM (" + props.getSourceQuery().trim() + ") dbm_q";
        } else {
            count = "SELECT COUNT(*) FROM " + props.getSourceTable()
                    + (props.getWhere() != null && !props.getWhere().isBlank() ? " WHERE " + props.getWhere() : "");
        }
        return registry.jdbc(props.getSource()).queryForObject(count, Long.class);
    }

    @Override
    public void migrate(int page, int size, String version) {
        if (dialect == null) {
            dialect = SqlDialect.detect(registry.jdbc(props.getSource()));
        }
        var sql = dialect.paginate(baseQuery(), (long) page * size, size);
        var rows = registry.jdbc(props.getSource()).queryForList(sql);
        int written = write(rows, version);
        log.debug("TABLE_COPY '{}' page {}: {} read, {} written", props.getName(), page, rows.size(), written);
    }

    @Override
    public Map<String, Object> describe() {
        var d = baseDescription();
        if (props.getSourceTable() != null) d.put("sourceTable", props.getSourceTable());
        if (props.getSourceQuery() != null) d.put("sourceQuery", props.getSourceQuery());
        if (props.getWhere() != null) d.put("where", props.getWhere());
        if (props.getOrderBy() != null) d.put("orderBy", props.getOrderBy());
        return d;
    }
}
