package com.avx.migration.history;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * One execution (migration or rollback) of one job, as stored in the history.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Execution {
    private String id;
    /** Groups the executions triggered by the same migrate/rollback request. */
    private String runId;
    private OperationType operation;
    private String version;
    private String job;
    private String jobType;
    private ExecutionStatus status;
    private long total;
    private long processed;
    private Instant startedAt;
    private Instant finishedAt;
    private String error;

    public String jobKey() {
        return version + "/" + job;
    }
}
