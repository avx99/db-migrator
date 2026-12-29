package com.avx.migration.datasource;

import com.avx.migration.config.MigrationUtilsProperties;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Pre-configured data sources for migration jobs, built from {@code migration.datasources}.
 * <p>
 * Inject it in any job to get ready-to-use JDBC helpers, transactions and (optionally) JPA
 * entity managers for the source and target databases, without writing any configuration class:
 *
 * <pre>
 * &#64;Executable(version = "1.0.0")
 * &#64;Component
 * &#64;RequiredArgsConstructor
 * public class CourseJob implements Job&lt;Course&gt; {
 *     private final DataSourceRegistry registry;
 *
 *     public void migrate(int page, int size, String version) {
 *         var rows = registry.jdbc("legacy").queryForList("SELECT * FROM COURSE ...");
 *         registry.inJpaTransaction("app", em -&gt; rows.forEach(r -&gt; em.persist(toCourse(r, version))));
 *     }
 * }
 * </pre>
 *
 * The data sources are deliberately <b>not</b> registered as Spring beans, so they never replace or
 * conflict with the host application's own {@code DataSource} / {@code EntityManagerFactory}.
 */
@Slf4j
@Component
public class DataSourceRegistry implements DisposableBean {

    /** Reserved name of the v1 {@code migration.datasource} block when declared. */
    public static final String LEGACY_HISTORY_NAME = "__history";

    private final Map<String, ManagedDataSource> sources = new LinkedHashMap<>();
    private final Map<String, DataSourceProperties> definitions = new LinkedHashMap<>();

    public DataSourceRegistry(MigrationUtilsProperties properties) {
        properties.getDatasources().forEach(this::register);
        if (properties.getDatasource() != null && properties.getDatasource().getUrl() != null) {
            register(LEGACY_HISTORY_NAME, properties.getDatasource());
        }
        if (!sources.isEmpty()) {
            log.info("DB Migrator data sources ready: {}", names());
        }
    }

    private void register(String name, DataSourceProperties props) {
        if (props.getUrl() == null || props.getUrl().isBlank()) {
            throw new IllegalStateException("migration.datasources." + name + ".url is required");
        }
        var ds = new HikariDataSource();
        ds.setPoolName("dbm-" + name);
        ds.setJdbcUrl(props.getUrl());
        ds.setUsername(props.getUsername());
        ds.setPassword(props.getPassword());
        if (props.getDriverClassName() != null && !props.getDriverClassName().isBlank()) {
            ds.setDriverClassName(props.getDriverClassName());
        }
        ds.setMaximumPoolSize(props.getPoolSize());
        ds.setReadOnly(props.isReadOnly());

        Object emf = null;
        var tm = (org.springframework.transaction.PlatformTransactionManager) new DataSourceTransactionManager(ds);
        if (props.getJpa().isEnabled()) {
            if (!JpaSupport.isAvailable()) {
                throw new IllegalStateException("migration.datasources." + name
                        + ".jpa is configured but Hibernate is not on the classpath (add spring-boot-starter-data-jpa)");
            }
            emf = JpaSupport.buildEntityManagerFactory(name, ds, props.getJpa());
            tm = JpaSupport.transactionManager(emf, ds);
        }
        var jdbc = new JdbcTemplate(ds);
        sources.put(name, new ManagedDataSource(name, ds, jdbc, new NamedParameterJdbcTemplate(jdbc), tm, emf));
        definitions.put(name, props);
    }

    /** Names of the configured data sources (without the internal v1 history one). */
    public List<String> names() {
        return sources.keySet().stream().filter(n -> !LEGACY_HISTORY_NAME.equals(n)).toList();
    }

    public boolean contains(String name) {
        return sources.containsKey(name);
    }

    public ManagedDataSource get(String name) {
        var source = sources.get(name);
        if (source == null) {
            throw new IllegalArgumentException("Unknown data source '" + name + "'. Configured: " + names());
        }
        return source;
    }

    public DataSource dataSource(String name) {
        return get(name).dataSource();
    }

    public JdbcTemplate jdbc(String name) {
        return get(name).jdbcTemplate();
    }

    public NamedParameterJdbcTemplate namedJdbc(String name) {
        return get(name).namedJdbcTemplate();
    }

    /** JPA-aware when JPA is configured for the data source, JDBC otherwise. */
    public TransactionTemplate transactionTemplate(String name) {
        return get(name).transactionTemplate();
    }

    public EntityManagerFactory entityManagerFactory(String name) {
        var source = get(name);
        if (!source.jpaEnabled()) {
            throw new IllegalStateException("JPA is not configured for data source '" + name
                    + "'. Set migration.datasources." + name + ".jpa.packages-to-scan");
        }
        return (EntityManagerFactory) source.entityManagerFactory();
    }

    /**
     * Transaction-aware shared {@link EntityManager}: use it inside {@link #transactionTemplate(String)}
     * or {@link #inJpaTransaction(String, Function)}.
     */
    public EntityManager entityManager(String name) {
        return JpaSupport.sharedEntityManager(entityManagerFactory(name));
    }

    /** Runs {@code work} in a JPA transaction on the given data source and returns its result. */
    public <R> R inJpaTransaction(String name, Function<EntityManager, R> work) {
        var em = entityManager(name);
        return transactionTemplate(name).execute(status -> work.apply(em));
    }

    /** Lightweight health information used by the UI. */
    public Map<String, Object> describe(String name) {
        var source = get(name);
        var props = definitions.get(name);
        var info = new LinkedHashMap<String, Object>();
        info.put("name", name);
        info.put("url", props.getUrl());
        info.put("username", props.getUsername());
        info.put("readOnly", props.isReadOnly());
        info.put("jpa", source.jpaEnabled());
        try (var connection = source.dataSource().getConnection()) {
            var meta = connection.getMetaData();
            info.put("status", "UP");
            info.put("product", meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion());
        } catch (Exception e) {
            info.put("status", "DOWN");
            info.put("error", e.getMessage());
        }
        return info;
    }

    @Override
    public void destroy() {
        sources.values().forEach(source -> {
            try {
                if (source.entityManagerFactory() != null) {
                    JpaSupport.close(source.entityManagerFactory());
                }
                ((HikariDataSource) source.dataSource()).close();
            } catch (Exception e) {
                log.warn("Failed to close data source {}: {}", source.name(), e.getMessage());
            }
        });
    }
}
