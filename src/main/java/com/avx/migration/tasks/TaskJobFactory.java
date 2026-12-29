package com.avx.migration.tasks;

import com.avx.migration.datasource.DataSourceRegistry;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Validates {@code migration.tasks} and turns each entry into a {@link TaskJob}.
 */
@Component
public class TaskJobFactory {

    private final DataSourceRegistry registry;
    private final ApplicationContext ctx;
    private final ResourceLoader resources;

    public TaskJobFactory(DataSourceRegistry registry, ApplicationContext ctx, ResourceLoader resources) {
        this.registry = registry;
        this.ctx = ctx;
        this.resources = resources;
    }

    public TaskJob create(TaskProperties p) {
        var errors = validate(p);
        if (!errors.isEmpty()) {
            throw new IllegalStateException("Invalid migration task '" + p.getName() + "': " + String.join("; ", errors));
        }
        var scripts = new ScriptRunner(registry, resources);
        Supplier<RowTransformer> transformer = () -> p.getTransformer() == null || p.getTransformer().isBlank()
                ? null
                : ctx.getBean(p.getTransformer(), RowTransformer.class);
        return switch (p.getType()) {
            case SQL -> new SqlScriptJob(p, scripts);
            case TABLE_COPY -> new TableCopyJob(p, registry, transformer, scripts);
            case CSV_IMPORT -> new CsvImportJob(p, registry, transformer, scripts, resources);
        };
    }

    List<String> validate(TaskProperties p) {
        var errors = new ArrayList<String>();
        if (blank(p.getName())) errors.add("name is required");
        if (p.getType() == null) errors.add("type is required (SQL, TABLE_COPY, CSV_IMPORT)");
        if (blank(p.getVersion())) errors.add("version is required");
        if (blank(p.getTarget())) errors.add("target data source is required");
        else if (!registry.contains(p.getTarget())) errors.add("unknown target data source '" + p.getTarget() + "'");
        if (p.getType() == null) return errors;
        switch (p.getType()) {
            case SQL -> {
                if (p.getScripts().isEmpty() && blank(p.getSql())) errors.add("scripts or sql is required");
            }
            case TABLE_COPY -> {
                if (blank(p.getSource())) errors.add("source data source is required");
                else if (!registry.contains(p.getSource())) errors.add("unknown source data source '" + p.getSource() + "'");
                if (blank(p.getSourceTable()) && blank(p.getSourceQuery())) errors.add("source-table or source-query is required");
                if (!blank(p.getSourceTable()) && blank(p.getOrderBy())) errors.add("order-by is required with source-table (stable paging)");
                if (blank(p.getTargetTable())) errors.add("target-table is required");
            }
            case CSV_IMPORT -> {
                if (blank(p.getFile())) errors.add("file is required");
                if (blank(p.getTargetTable())) errors.add("target-table is required");
            }
        }
        return errors;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
