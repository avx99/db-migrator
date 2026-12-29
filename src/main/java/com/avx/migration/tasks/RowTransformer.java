package com.avx.migration.tasks;

import java.util.Map;

/**
 * Business logic hook for TABLE_COPY and CSV_IMPORT tasks.
 * <p>
 * Declare it as a Spring bean and reference it by name with {@code transformer: beanName}. It is
 * called for every row read from the source, before the column mapping is applied. Keys are case
 * insensitive.
 *
 * <pre>
 * &#64;Component("customerNormalizer")
 * public class CustomerNormalizer implements RowTransformer {
 *     public Map&lt;String, Object&gt; transform(Map&lt;String, Object&gt; row, String version) {
 *         row.put("EMAIL", ((String) row.get("EMAIL")).trim().toLowerCase());
 *         return row;
 *     }
 * }
 * </pre>
 */
@FunctionalInterface
public interface RowTransformer {

    /**
     * @param row     mutable source row (column name -> value)
     * @param version version being migrated
     * @return the row to write, or {@code null} to skip it
     */
    Map<String, Object> transform(Map<String, Object> row, String version);
}
