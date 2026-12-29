package com.avx.migration.tasks;

/** Kinds of migrations that can be declared in configuration, without Java code. */
public enum TaskType {
    /** Run SQL scripts (files or inline) against a target data source. */
    SQL,
    /** Copy rows from a table / query of a source data source into a table of a target data source. */
    TABLE_COPY,
    /** Load a CSV file into a table of a target data source. */
    CSV_IMPORT
}
