package com.avx.migration.engine;

import com.avx.migration.history.OperationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** State of a migrate / rollback request. */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class RunSummary {
    public enum Status { RUNNING, SUCCESS, FAILED }

    private String runId;
    private OperationType operation;
    private String from;
    private String to;
    private Status status;
    private int jobsTotal;
    private int jobsDone;
    private int jobsSkipped;
    private String currentJob;
    private Instant startedAt;
    private Instant finishedAt;
    private String message;
}
