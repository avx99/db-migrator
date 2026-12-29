package com.avx.migration.tasks;

import com.avx.migration.datasource.DataSourceRegistry;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Executes SQL scripts (with {@code ${version}} substitution) in a transaction of a named data source. */
final class ScriptRunner {

    private final DataSourceRegistry registry;
    private final ResourceLoader resources;

    ScriptRunner(DataSourceRegistry registry, ResourceLoader resources) {
        this.registry = registry;
        this.resources = resources;
    }

    void run(String datasource, List<String> locations, String inline, String version) {
        var ds = registry.dataSource(datasource);
        registry.transactionTemplate(datasource).executeWithoutResult(status -> {
            var connection = DataSourceUtils.getConnection(ds);
            try {
                for (String location : locations) {
                    ScriptUtils.executeSqlScript(connection, encoded(read(location), version, location));
                }
                if (inline != null && !inline.isBlank()) {
                    ScriptUtils.executeSqlScript(connection, encoded(inline, version, "inline"));
                }
            } finally {
                DataSourceUtils.releaseConnection(connection, ds);
            }
        });
    }

    String read(String location) {
        var resource = resources.getResource(location);
        if (!resource.exists()) {
            throw new IllegalStateException("SQL script not found: " + location);
        }
        try (var in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + location, e);
        }
    }

    private static EncodedResource encoded(String sql, String version, String description) {
        String content = sql.replace("${version}", version);
        return new EncodedResource(new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8), description),
                StandardCharsets.UTF_8);
    }
}
