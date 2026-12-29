package com.avx.migration.datasource;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Connection settings of one named data source ({@code migration.datasources.<name>}).
 */
@Data
public class DataSourceProperties {

    private String url;
    private String username;
    private String password;
    private String driverClassName;

    /** Maximum size of the Hikari pool. */
    private int poolSize = 10;

    /** Read-only data sources reject writes at the connection level (recommended for sources). */
    private boolean readOnly = false;

    /** Optional JPA setup. When {@code packages-to-scan} is set, an EntityManagerFactory is built. */
    private Jpa jpa = new Jpa();

    @Data
    public static class Jpa {
        private List<String> packagesToScan = new ArrayList<>();
        /** Hibernate {@code hbm2ddl.auto}: none, validate, update, create, create-drop. */
        private String ddlAuto = "none";
        private boolean showSql = false;
        /** Any extra JPA / Hibernate property, e.g. {@code hibernate.dialect}. */
        private Map<String, String> properties = new LinkedHashMap<>();

        public boolean isEnabled() {
            return packagesToScan != null && !packagesToScan.isEmpty();
        }
    }
}
