package com.avx.migration.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/**
 * Auto-configuration entry point of DB Migrator.
 * <p>
 * Adding the library to a Spring Boot application is enough: every component under
 * {@code com.avx.migration} is registered. Since v2 the library no longer registers a
 * {@code DataSource} bean, so the host application's own data source auto-configuration is untouched.
 * Data sources used by migrations are exposed through {@link com.avx.migration.datasource.DataSourceRegistry}.
 *
 * @since 1.0.0
 */
@AutoConfiguration
@ComponentScan(basePackages = "com.avx.migration")
public class DbMigratorAutoConfiguration {
}
