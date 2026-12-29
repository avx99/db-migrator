# db-migrator

A plug-and-play Spring Boot library to migrate and transform data between databases, by version, with
rollback, history, a live web console and config-driven migrations.

* **Java jobs**: `@Executable` beans implementing `Job<T>` (v1 API, unchanged).
* **Config-driven tasks (v2)**: `SQL`, `TABLE_COPY`, `CSV_IMPORT`, declared in `application.yml`, no code.
* **Multiple named data sources (v2)**: pooled connections, `JdbcTemplate`, transactions and optional JPA
  `EntityManager`s for each one, injected through `DataSourceRegistry`.
* **Executors**: `SEQUENTIAL`, or `PARALLEL` (v2), which runs batches concurrently on Java 21 virtual threads.
* **Rollback strategies**: `NONE`, `ON_ERROR`, `FORCE`.
* **History**: every execution and event is stored in the database; jobs that already ran are skipped.
* **Web console (v2)**: a React UI served on port **3333** when `migration.ui.enabled=true`.

## Requirements

* JDK 21, Spring Boot 3.x (servlet/Tomcat for the UI)
* Node.js 18+ only to *build* the library with its UI (`-PskipUi` to skip)

## Install

```kotlin
dependencies {
    implementation("com.avx99:db-migrator:2.0.0")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa") // optional, for JPA data sources
    runtimeOnly("org.postgresql:postgresql")                                // your JDBC drivers
}
```

Build and install locally: `./gradlew publishToMavenLocal`.

## Configuration reference

```yaml
migration:
  enabled: true                 # automatic run switch (NON_INTERACTIVE)
  mode: INTERACTIVE             # INTERACTIVE (UI / REST) | NON_INTERACTIVE (run at startup)
  executor: PARALLEL            # SEQUENTIAL | PARALLEL
  parallel:
    threads: 4                  # max concurrent batches of one job
  batch-size: 500
  rollback-strategy: ON_ERROR   # NONE | ON_ERROR | FORCE
  skip-executed: true           # skip jobs already migrated (from history)
  jobs-package: com.acme.jobs   # optional filter for @Executable beans
  versions: []                  # optional allow-list; empty = every version found

  datasources:
    legacy:
      url: jdbc:mysql://legacy:3306/shop
      username: reader
      password: secret
      read-only: true
      pool-size: 10
      jpa:                      # optional: builds an EntityManagerFactory
        packages-to-scan: com.acme.legacy.domain
        ddl-auto: none
        properties: { hibernate.jdbc.batch_size: 100 }
    app:
      url: jdbc:postgresql://app:5432/shop
      username: app
      password: secret

  history:
    datasource: app             # dbm_execution / dbm_event tables (in-memory when omitted)
    table-prefix: dbm_

  tasks:
    - name: create-schema
      type: SQL
      version: "1.0.0"
      order: 1
      target: app
      scripts: [ classpath:db/1.0.0/schema.sql ]
      rollback-scripts: [ classpath:db/1.0.0/schema-rollback.sql ]
    - name: copy-customers
      type: TABLE_COPY
      version: "1.0.0"
      order: 2
      source: legacy
      target: app
      source-table: customer      # or source-query: "SELECT ..."
      where: "deleted = 0"
      order-by: id                # stable paging key (required with source-table)
      target-table: customers
      columns: { id: id, email: email_address }   # target <- source
      transformer: customerNormalizer             # RowTransformer bean (optional)
      version-column: migration_version           # enables automatic rollback
    - name: import-countries
      type: CSV_IMPORT
      version: "1.0.0"
      target: app
      file: classpath:data/countries.csv
      target-table: countries
      version-column: migration_version

  ui:
    enabled: true
    port: 3333
    address: 127.0.0.1          # 0.0.0.0 inside containers
    username: admin             # optional basic auth for the UI and API
    password: change-me
```

The v1 `migration.datasource` block is still accepted and used for history.

## Java jobs

```java
@Component
@Executable(version = "1.0.0", order = "3", description = "Courses via JPA")
@RequiredArgsConstructor
public class CourseJob implements Job<Course> {
    private final DataSourceRegistry registry;

    public Long getSize() {
        return registry.jdbc("legacy").queryForObject("SELECT COUNT(*) FROM course", Long.class);
    }

    public void migrate(int page, int size, String version) {
        var rows = registry.jdbc("legacy").queryForList("SELECT * FROM course ORDER BY id LIMIT ? OFFSET ?", size, page * size);
        registry.inJpaTransaction("app", em -> { rows.forEach(r -> em.persist(toCourse(r, version))); return null; });
    }

    public void rollback(String version) {
        registry.jdbc("app").update("DELETE FROM courses WHERE version = ?", version);
    }
}
```

`DataSourceRegistry`: `jdbc(name)`, `namedJdbc(name)`, `dataSource(name)`, `transactionTemplate(name)`,
`entityManagerFactory(name)`, `entityManager(name)`, `inJpaTransaction(name, fn)`.
These data sources are not Spring beans, so they never replace your application's own `DataSource`.

With `executor: PARALLEL`, `migrate(page, size, version)` must work on any page independently
(use `ORDER BY` + offset paging).

## Execution rules

* Jobs are sorted by version (numerically: `1.10.0 > 1.9.0`), then `order`, then name.
* A run stops at the first failing job. With `ON_ERROR`, the jobs executed in that run are rolled back, newest first.
* Rollback runs from the newest version and highest order down to the oldest.
* With `skip-executed`, a migration skips jobs that are already migrated, and a rollback only touches jobs that are migrated or failed. Pass `force: true` to override.
* `NON_INTERACTIVE`: at startup, every version is migrated (or rolled back with `FORCE`).

## REST API (`/api/migrations`)

| Method | Path | |
|---|---|---|
| GET | `/` | versions, jobs and status |
| POST | `/migrate` | `{ "from": "1.0.0", "to": "2.0.0", "force": false }` (async, 202) |
| POST | `/rollback` | `{ "from": "2.0.0", "to": "1.0.0", "force": false }` (async, 202) |
| POST | `/jobs/{version}/{name}/{migrate\|rollback}` | run one job |
| GET | `/status` | running run, last run, versions |
| GET | `/history`, `/history/{id}/events` | execution history |
| GET | `/events`, `/events/stream` | recent events, server-sent events |
| GET | `/datasources` | data sources health |
| GET/PUT | `/settings` | runtime settings (batch size, executor, threads, strategy) |

The API is on the application port in `INTERACTIVE` mode (as in v1) and always on the UI port when the UI is enabled.

## UI development

```bash
cd ui && npm install && npm run dev   # http://localhost:5173, proxies /api to localhost:3333
```

`./gradlew build` runs `npm run build` and packs `ui/dist` into `META-INF/db-migrator-ui` of the jar.

## Example

See [`../db-migrator-example`](../db-migrator-example): legacy → app migration with every job type, runnable with H2 or MySQL → PostgreSQL.
