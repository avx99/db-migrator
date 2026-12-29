package com.avx.migration.tasks;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One config-driven migration ({@code migration.tasks[n]}).
 *
 * <pre>
 * migration:
 *   tasks:
 *     - name: create-schema
 *       type: SQL
 *       version: "1.0.0"
 *       order: 1
 *       target: app
 *       scripts: [ classpath:db/1.0.0/schema.sql ]
 *       rollback-scripts: [ classpath:db/1.0.0/schema-rollback.sql ]
 *
 *     - name: copy-customers
 *       type: TABLE_COPY
 *       version: "1.0.0"
 *       order: 2
 *       source: legacy
 *       target: app
 *       source-table: CUSTOMER
 *       where: "DELETED = 0"
 *       order-by: ID
 *       target-table: customers
 *       columns: { id: ID, full_name: NAME, email: EMAIL }
 *       transformer: customerNormalizer
 *       version-column: migration_version
 *
 *     - name: import-countries
 *       type: CSV_IMPORT
 *       version: "1.0.0"
 *       target: app
 *       file: classpath:data/countries.csv
 *       target-table: countries
 * </pre>
 */
@Data
public class TaskProperties {

    // ---- common -------------------------------------------------------------
    private String name;
    private TaskType type;
    private String version;
    private int order = 0;
    private String description = "";
    private boolean enabled = true;
    /** Data source read from (TABLE_COPY). */
    private String source;
    /** Data source written to. */
    private String target;

    // ---- SQL ----------------------------------------------------------------
    /** Script locations (classpath:, file:). {@code ${version}} is substituted. */
    private List<String> scripts = new ArrayList<>();
    /** Inline SQL, alternative to {@code scripts}. */
    private String sql;
    private List<String> rollbackScripts = new ArrayList<>();
    /** Inline rollback SQL, for every task type. {@code ${version}} is substituted. */
    private String rollbackSql;

    // ---- TABLE_COPY / CSV_IMPORT -------------------------------------------
    private String sourceTable;
    /** Free SQL query, alternative to {@code source-table}. */
    private String sourceQuery;
    private String where;
    /** Stable ordering used for paging, e.g. the primary key. Required with source-table. */
    private String orderBy;
    private String targetTable;
    /** target column -> source column (or CSV header). Empty means "copy every column as is". */
    private Map<String, String> columns = new LinkedHashMap<>();
    /** Name of a {@link RowTransformer} bean applied to each row before the column mapping. */
    private String transformer;
    /** Target column stamped with the version; enables automatic rollback (DELETE ... WHERE col = version). */
    private String versionColumn;

    // ---- CSV_IMPORT ---------------------------------------------------------
    private String file;
    private String delimiter = ",";
    private String encoding = "UTF-8";
}
