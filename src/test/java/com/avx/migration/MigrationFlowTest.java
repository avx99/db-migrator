package com.avx.migration;

import com.avx.migration.config.MigrationUtilsProperties;
import com.avx.migration.config.RollbackStrategy;
import com.avx.migration.datasource.DataSourceRegistry;
import com.avx.migration.engine.JobCatalog;
import com.avx.migration.engine.JobState;
import com.avx.migration.engine.MigrationEngine;
import com.avx.migration.engine.RunSummary;
import com.avx.migration.history.HistoryRepository;
import com.avx.migration.testapp.TestApp;
import com.avx.migration.testapp.jobs.FailingJob;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(classes = TestApp.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MigrationFlowTest {

    @Autowired MigrationEngine engine;
    @Autowired JobCatalog catalog;
    @Autowired DataSourceRegistry registry;
    @Autowired HistoryRepository history;
    @Autowired MigrationUtilsProperties properties;

    private long count(String table) {
        return registry.jdbc("app").queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }

    @Test
    @Order(1)
    void catalogMixesJavaJobsAndConfiguredTasksInExecutionOrder() {
        assertThat(catalog.all()).extracting(j -> j.key() + ":" + j.type()).containsExactly(
                "1.0.0/create-schema:SQL",
                "1.0.0/copy-customers:TABLE_COPY",
                "1.0.0/courseJob:JAVA",
                "1.0.0/import-countries:CSV_IMPORT",
                "1.1.0/uppercase-names:SQL",
                "3.0.0/v3-table:SQL",
                "3.0.0/failingJob:JAVA");
        assertThat(registry.names()).containsExactly("legacy", "app");
        assertThat(history.persistent()).isTrue();
    }

    @Test
    @Order(2)
    void readOnlySourceIsDescribed() {
        assertThat(registry.describe("legacy")).containsEntry("status", "UP").containsEntry("readOnly", true);
    }

    @Test
    @Order(3)
    void migratesEveryTypeAcrossDataSourcesInParallel() {
        var run = engine.migrate("1.0.0", "1.1.0", false);

        assertThat(run.getStatus()).as(run.getMessage()).isEqualTo(RunSummary.Status.SUCCESS);
        assertThat(run.getJobsDone()).isEqualTo(5);
        assertThat(count("customers")).isEqualTo(900);
        assertThat(registry.jdbc("app").queryForObject("SELECT email FROM customers WHERE id = 7", String.class))
                .isEqualTo("user7@mail.com");
        assertThat(registry.jdbc("app").queryForObject("SELECT full_name FROM customers WHERE id = 7", String.class))
                .isEqualTo("CUSTOMER 7");
        assertThat(count("courses")).isEqualTo(25);
        assertThat(registry.jdbc("app").queryForObject("SELECT price FROM courses WHERE id = 3", java.math.BigDecimal.class))
                .isEqualByComparingTo("30.00");
        assertThat(count("countries")).isEqualTo(4);
        assertThat(registry.jdbc("app").queryForObject("SELECT name FROM countries WHERE code = 'US'", String.class))
                .isEqualTo("United States, The");
        assertThat(registry.jdbc("app").queryForObject("SELECT population FROM countries WHERE code = 'JP'", Long.class))
                .isNull();
        assertThat(engine.jobStates().get("1.0.0/copy-customers").state()).isEqualTo(JobState.MIGRATED);
    }

    @Test
    @Order(4)
    void secondRunSkipsMigratedJobs() {
        var run = engine.migrate("1.0.0", "1.1.0", false);
        assertThat(run.getStatus()).isEqualTo(RunSummary.Status.SUCCESS);
        assertThat(run.getJobsSkipped()).isEqualTo(5);
        assertThat(count("customers")).isEqualTo(900);
    }

    @Test
    @Order(5)
    void onErrorStrategyRollsBackTheRun() {
        properties.setRollbackStrategy(RollbackStrategy.ON_ERROR);
        try {
            var run = engine.migrate("3.0.0", "3.0.0", false);
            assertThat(run.getStatus()).isEqualTo(RunSummary.Status.FAILED);
            assertThat(run.getMessage()).contains("failingJob failed").contains("rolled back");
            assertThat(FailingJob.ROLLBACKS.get()).isEqualTo(1);
            assertThatThrownBy(() -> count("tmp_v3")).isNotNull(); // table dropped by rollback
            assertThat(engine.jobStates().get("3.0.0/v3-table").state()).isEqualTo(JobState.ROLLED_BACK);
            var failed = history.findExecutions(50).stream().filter(e -> e.getJob().equals("failingJob") && e.getOperation() == com.avx.migration.history.OperationType.MIGRATE).findFirst().orElseThrow();
            assertThat(failed.getError()).contains("boom");
            assertThat(history.findEvents(failed.getId())).anyMatch(e -> e.message().contains("boom"));
        } finally {
            properties.setRollbackStrategy(RollbackStrategy.NONE);
        }
    }

    @Test
    @Order(6)
    void rollbackRunsNewestFirstAndUndoesEverything() {
        var run = engine.rollback("1.1.0", "1.0.0", false);
        assertThat(run.getStatus()).as(run.getMessage()).isEqualTo(RunSummary.Status.SUCCESS);
        assertThat(run.getJobsDone()).isEqualTo(5);
        assertThatThrownBy(() -> count("customers")).isNotNull(); // schema dropped last
        assertThat(engine.jobStates().get("1.0.0/create-schema").state()).isEqualTo(JobState.ROLLED_BACK);
    }

    @Test
    @Order(7)
    void sequentialExecutorGivesTheSameResult() {
        properties.setExecutor(com.avx.migration.config.ExecutorType.SEQUENTIAL);
        properties.setBatchSize(7);
        try {
            var run = engine.migrate("1.0.0", "1.0.0", false);
            assertThat(run.getStatus()).as(run.getMessage()).isEqualTo(RunSummary.Status.SUCCESS);
            assertThat(count("customers")).isEqualTo(900);
            assertThat(count("courses")).isEqualTo(25);
        } finally {
            properties.setExecutor(com.avx.migration.config.ExecutorType.PARALLEL);
            properties.setBatchSize(64);
        }
    }
}
