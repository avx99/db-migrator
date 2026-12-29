package com.avx.migration.history;

import com.avx.migration.config.MigrationUtilsProperties;
import com.avx.migration.datasource.DataSourceRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chooses where history goes: {@code migration.history.datasource}, then the v1
 * {@code migration.datasource}, then memory. Declare your own {@link HistoryRepository} bean to override.
 */
@Slf4j
@Configuration
public class HistoryConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public HistoryRepository historyRepository(MigrationUtilsProperties properties, DataSourceRegistry registry) {
        var history = properties.getHistory();
        String name = history.getDatasource();
        if (name == null && registry.contains(DataSourceRegistry.LEGACY_HISTORY_NAME)) {
            name = DataSourceRegistry.LEGACY_HISTORY_NAME;
        }
        if (name == null) {
            log.warn("No history data source configured (migration.history.datasource): history is kept in memory only");
            return new InMemoryHistoryRepository();
        }
        log.info("Migration history stored in data source '{}'", name);
        return new JdbcHistoryRepository(registry.jdbc(name), history.getTablePrefix(), history.isInitializeSchema());
    }
}
