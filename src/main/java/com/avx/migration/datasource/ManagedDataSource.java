package com.avx.migration.datasource;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

/**
 * Everything DB Migrator built for one named data source.
 *
 * @param name                 logical name from the configuration
 * @param dataSource           pooled data source
 * @param jdbcTemplate         JDBC helper bound to the data source
 * @param namedJdbcTemplate    named-parameter JDBC helper
 * @param transactionManager   JPA transaction manager when JPA is configured, JDBC otherwise
 * @param entityManagerFactory {@code jakarta.persistence.EntityManagerFactory} or {@code null}
 */
public record ManagedDataSource(
        String name,
        DataSource dataSource,
        JdbcTemplate jdbcTemplate,
        NamedParameterJdbcTemplate namedJdbcTemplate,
        PlatformTransactionManager transactionManager,
        Object entityManagerFactory
) {
    public TransactionTemplate transactionTemplate() {
        return new TransactionTemplate(transactionManager);
    }

    public boolean jpaEnabled() {
        return entityManagerFactory != null;
    }
}
