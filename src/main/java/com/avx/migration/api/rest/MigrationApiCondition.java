package com.avx.migration.api.rest;

import org.springframework.boot.autoconfigure.condition.AnyNestedCondition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/** The REST API exists in INTERACTIVE mode, or whenever the UI is enabled. */
class MigrationApiCondition extends AnyNestedCondition {

    MigrationApiCondition() {
        super(ConfigurationPhase.REGISTER_BEAN);
    }

    @ConditionalOnProperty(name = "migration.mode", havingValue = "INTERACTIVE")
    static class Interactive {
    }

    @ConditionalOnProperty(name = "migration.ui.enabled", havingValue = "true")
    static class UiEnabled {
    }
}
