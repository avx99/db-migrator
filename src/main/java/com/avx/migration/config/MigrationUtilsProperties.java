package com.avx.migration.config;

import com.avx.migration.datasource.DataSourceProperties;
import com.avx.migration.tasks.TaskProperties;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Root configuration of DB Migrator, bound to the {@code migration} namespace.
 *
 * <pre>
 * migration:
 *   enabled: true
 *   mode: INTERACTIVE
 *   executor: PARALLEL
 *   batch-size: 500
 *   datasources:            # named data sources (v2)
 *     legacy: { url: ..., username: ..., jpa: { packages-to-scan: ... } }
 *     app:    { url: ..., username: ... }
 *   history:
 *     datasource: app       # where execution history and events are stored
 *   tasks:                  # config-driven migrations (v2)
 *     - { name: copy-customers, type: TABLE_COPY, version: "1.0.0", source: legacy, target: app, ... }
 *   ui:
 *     enabled: true
 *     port: 3333
 * </pre>
 */
@Component
@Data
@ConfigurationProperties(prefix = "migration")
public class MigrationUtilsProperties {

    /** Number of items handed to {@code Job#migrate} per call. */
    private int batchSize = 100;

    /** Master switch for automatic execution in NON_INTERACTIVE mode. */
    private boolean enabled = true;

    private RollbackStrategy rollbackStrategy = RollbackStrategy.NONE;

    private MigrationMode mode = MigrationMode.NON_INTERACTIVE;

    /** Package containing {@code @Executable} jobs. Empty means every {@code @Executable} bean. */
    private String jobsPackage;

    private ExecutorType executor = ExecutorType.SEQUENTIAL;

    /** Versions that are allowed to run, in order. Empty means every version found. */
    private List<String> versions = new ArrayList<>();

    /** Skip jobs whose last successful migration was not rolled back since (uses history). */
    private boolean skipExecuted = true;

    /** Legacy (v1) single data source used for history. Prefer {@code history.datasource}. */
    private DataSourceProperties datasource;

    /** Named data sources available to jobs through {@code DataSourceRegistry}. */
    private Map<String, DataSourceProperties> datasources = new LinkedHashMap<>();

    /** Config-driven migration tasks (SQL, TABLE_COPY, CSV_IMPORT). */
    private List<TaskProperties> tasks = new ArrayList<>();

    private Parallel parallel = new Parallel();

    private History history = new History();

    private Ui ui = new Ui();

    @Data
    public static class Parallel {
        /** Maximum number of batches of the same job processed at the same time. */
        private int threads = 4;
    }

    @Data
    public static class History {
        /** Name of a data source from {@code migration.datasources}. */
        private String datasource;
        /** Prefix of the history tables. */
        private String tablePrefix = "dbm_";
        /** Create history tables at startup when missing. */
        private boolean initializeSchema = true;
    }

    @Data
    public static class Ui {
        /** Serve the React console on a dedicated port. */
        private boolean enabled = false;
        private int port = 3333;
        /** Interface the UI connector binds to. Use 0.0.0.0 inside containers. */
        private String address = "127.0.0.1";
        /** Optional basic-auth protection of the UI and API. */
        private String username;
        private String password;
        /** Extra logger prefixes streamed to the UI console (the jobs package is always included). */
        private List<String> logPackages = new ArrayList<>();
        /** Number of log lines / events kept in memory for late subscribers. */
        private int bufferSize = 1000;
    }
}
