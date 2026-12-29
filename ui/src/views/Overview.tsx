import type { Migration, Status } from "../types";
import type { Progress } from "../hooks/useEventStream";
import { Card, Empty, ProgressBar, StatusBadge } from "../components/ui";
import { RunPanel } from "../components/RunPanel";
import { dateTime, duration, number } from "../format";

export function Overview({ migrations, status, progress, refresh, open }: {
  migrations: Migration[];
  status: Status | null;
  progress: Progress | null;
  refresh: () => void;
  open: (version: string) => void;
}) {
  const jobs = migrations.flatMap((m) => m.jobs);
  const count = (s: string) => jobs.filter((j) => j.active && j.status === s).length;
  const run = status?.current ?? status?.last ?? null;

  return (
    <div className="stack">
      <div className="tiles">
        <Tile label="Versions" value={migrations.length} />
        <Tile label="Jobs" value={jobs.length} hint={`${jobs.filter((j) => !j.active).length} disabled`} />
        <Tile label="Migrated" value={count("MIGRATED")} tone="good" />
        <Tile label="Pending" value={count("PENDING") + count("ROLLED_BACK")} />
        <Tile label="Failed" value={count("FAILED")} tone={count("FAILED") ? "bad" : undefined} />
      </div>

      <div className="grid-2">
        <RunPanel status={status} onStarted={refresh} />
        <Card title={status?.running ? "Current run" : "Last run"}>
          {!run ? (
            <Empty title="Nothing has run yet">Pick a version range and press Migrate.</Empty>
          ) : (
            <div className="run-card">
              <div className="run-head">
                <span className={`op op-${run.operation.toLowerCase()}`}>{run.operation}</span>
                <span className="mono">{run.from} → {run.to}</span>
                <StatusBadge status={run.status} />
              </div>
              {run.status === "RUNNING" && (
                <>
                  <div className="muted small">Job {Math.min(run.jobsDone + 1, run.jobsTotal)} of {run.jobsTotal}: <span className="mono">{run.currentJob ?? "…"}</span></div>
                  <ProgressBar value={run.jobsDone} total={run.jobsTotal} />
                  {progress && (
                    <>
                      <div className="muted small">Items in {progress.version}/{progress.job}: {number(progress.processed)} / {number(progress.total)}</div>
                      <ProgressBar value={progress.processed} total={progress.total} />
                    </>
                  )}
                </>
              )}
              {run.message && <p className={run.status === "FAILED" ? "error-text" : ""}>{run.message}</p>}
              <dl className="kv">
                <dt>Started</dt><dd>{dateTime(run.startedAt)}</dd>
                <dt>Duration</dt><dd>{run.finishedAt ? duration(run.startedAt, run.finishedAt) : "running…"}</dd>
                <dt>Executed / skipped</dt><dd>{run.jobsDone} / {run.jobsSkipped}</dd>
              </dl>
            </div>
          )}
        </Card>
      </div>

      <Card title="Versions">
        {migrations.length === 0 ? (
          <Empty title="No jobs found">Declare <code>@Executable</code> beans or <code>migration.tasks</code> in your configuration.</Empty>
        ) : (
          <ol className="timeline">
            {migrations.map((m) => {
              const done = m.jobs.filter((j) => j.status === "MIGRATED").length;
              const active = m.jobs.filter((j) => j.active).length;
              return (
                <li key={m.version} className={`t-${m.status.toLowerCase()}`} onClick={() => open(m.version)}>
                  <span className="t-dot" />
                  <div className="t-body">
                    <div className="t-title"><span className="mono">v{m.version}</span><StatusBadge status={m.status} /></div>
                    <div className="muted small">{done}/{active} jobs migrated · {[...new Set(m.jobs.map((j) => j.type))].join(", ")}</div>
                  </div>
                </li>
              );
            })}
          </ol>
        )}
        {status && !status.historyPersistent && (
          <p className="warning small">History is kept in memory: set <code>migration.history.datasource</code> to keep it across restarts.</p>
        )}
      </Card>
    </div>
  );
}

function Tile({ label, value, hint, tone }: { label: string; value: number; hint?: string; tone?: "good" | "bad" }) {
  return (
    <div className={`tile ${tone ?? ""}`}>
      <span className="tile-label">{label}</span>
      <span className="tile-value">{value}</span>
      {hint && <span className="tile-hint">{hint}</span>}
    </div>
  );
}
