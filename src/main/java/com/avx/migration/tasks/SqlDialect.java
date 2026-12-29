package com.avx.migration.tasks;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Locale;

/** Minimal vendor awareness for paging queries. */
final class SqlDialect {

    private final boolean limitOffset;

    private SqlDialect(boolean limitOffset) {
        this.limitOffset = limitOffset;
    }

    static SqlDialect detect(JdbcTemplate jdbc) {
        String product = jdbc.execute((java.sql.Connection c) -> c.getMetaData().getDatabaseProductName());
        String p = product == null ? "" : product.toLowerCase(Locale.ROOT);
        boolean limit = p.contains("mysql") || p.contains("mariadb") || p.contains("sqlite")
                || p.contains("postgres") || p.contains("h2") || p.contains("hsql");
        return new SqlDialect(limit);
    }

    String paginate(String sql, long offset, int limit) {
        return limitOffset
                ? sql + " LIMIT " + limit + " OFFSET " + offset
                : sql + " OFFSET " + offset + " ROWS FETCH NEXT " + limit + " ROWS ONLY";
    }
}
