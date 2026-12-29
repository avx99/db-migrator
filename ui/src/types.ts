export type JobStatus = "PENDING" | "RUNNING" | "MIGRATED" | "FAILED" | "ROLLED_BACK";
export type VersionStatus = "PENDING" | "PARTIAL" | "MIGRATED" | "FAILED" | "RUNNING";
export type JobType = "JAVA" | "SQL" | "TABLE_COPY" | "CSV_IMPORT";
export type Level = "DEBUG" | "INFO" | "WARN" | "ERROR";

export interface Job {
  key: string;
  version: string;
  name: string;
  type: JobType;
  description: string;
  order: number;
  active: boolean;
  executed: boolean;
  rollBacked: boolean;
  status: JobStatus;
  lastRunAt: string | null;
  lastProcessed: number | null;
  lastError: string | null;
  details: Record<string, unknown>;
}

export interface Migration {
  version: string;
  status: VersionStatus;
  jobs: Job[];
}

export interface RunSummary {
  runId: string;
  operation: "MIGRATE" | "ROLLBACK";
  from: string;
  to: string;
  status: "RUNNING" | "SUCCESS" | "FAILED";
  jobsTotal: number;
  jobsDone: number;
  jobsSkipped: number;
  currentJob: string | null;
  startedAt: string;
  finishedAt: string | null;
  message: string | null;
}

export interface Status {
  running: boolean;
  current: RunSummary | null;
  last: RunSummary | null;
  versions: string[];
  mode: "INTERACTIVE" | "NON_INTERACTIVE";
  historyPersistent: boolean;
  datasources: string[];
}

export interface Execution {
  id: string;
  runId: string;
  operation: "MIGRATE" | "ROLLBACK";
  version: string;
  job: string;
  jobType: JobType;
  status: "RUNNING" | "SUCCESS" | "FAILED" | "SKIPPED";
  total: number;
  processed: number;
  startedAt: string;
  finishedAt: string | null;
  error: string | null;
}

export interface HistoryEvent {
  id: string;
  executionId: string;
  level: Level;
  message: string;
  createdAt: string;
}

export interface MigrationEvent {
  id: string;
  kind: "EVENT" | "LOG" | "PROGRESS" | "STATUS";
  level: Level;
  message: string;
  executionId: string | null;
  job: string | null;
  version: string | null;
  timestamp: string;
  data: Record<string, any>;
}

export interface DataSourceInfo {
  name: string;
  url: string;
  username: string | null;
  readOnly: boolean;
  jpa: boolean;
  status: "UP" | "DOWN";
  product?: string;
  error?: string;
}

export interface Settings {
  batchSize: number;
  executor: "SEQUENTIAL" | "PARALLEL";
  parallelThreads: number;
  rollbackStrategy: "NONE" | "ON_ERROR" | "FORCE";
  skipExecuted: boolean;
  mode: "INTERACTIVE" | "NON_INTERACTIVE";
}
