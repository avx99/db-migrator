package com.avx.migration.config;

import com.avx.migration.jobs.spec.MigrationLauncher;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Triggers {@link MigrationLauncher#jobLauncher()} once the application has started.
 * The launcher itself decides whether anything runs (mode, enabled flag, versions).
 */
@Configuration
public class JobStarterConfig {

    @Bean
    public CommandLineRunner dbMigratorCommandLineRunner(MigrationLauncher launcher) {
        return args -> launcher.jobLauncher();
    }
}
