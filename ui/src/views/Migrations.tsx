import { useEffect, useState } from "react";
import { api } from "../api";
import type { Job, Migration, Status } from "../types";
import { Card, Empty, Icon, Modal, StatusBadge, TypeTag } from "../components/ui";
import { RunPanel } from "../components/RunPanel";
import { useToast } from "../components/Toasts";
import { dateTime, number, relative } from "../format";

export function Migrations({ migrations, status, refresh, focus }: {
  migrations: Migration[];
  status: Status | null;
  refresh: () => void;
  focus: string | null;
}) {
  const [openVersions, setOpenVersions] = useState<Set<string>>(new Set());
  const [selected, setSelected] = useState<Job | null>(null);
  const [filter, setFilter] = useState("");
  const toast = useToast();

  useEffect(() => {
    if (focus) setOpenVersions(new Set([focus]));
    else if (migrations.length) setOpenVersions(new Set(migrations.map((m) => m.version)));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [focus, migrations.length]);

  const toggle = (v: string) =>
    setOpenVersions((s) => {
      const n = new Set(s);
      n.has(v) ? n.delete(v) : n.add(v);
      return n;
    });

  const runJob = async (job: Job, op: "migrate" | "rollback") => {
    try {
      await api.runJob(job.version, job.name, op);
      toast("info", `${op === "migrate" ? "Running" : "Rolling back"} ${job.key}`);
      setSelected(null);
      refresh();
    } catch (e) {
      toast("error", (e as Error).message);
    }
  };

  const q = filter.trim().toLowerCase();
  const visible = migrations
    .map((m) => ({ ...m, jobs: m.jobs.filter((j) => !q || `${j.name} ${j.type} ${j.description}`.toLowerCase().includes(q)) }))
    .filter((m) => m.jobs.length);

  return (
    <div className="stack">
      <RunPanel status={status} onStarted={refresh} />
      <Card title="Jobs" actions={<input className="search" placeholder="Filter jobs…" value={filter} onChange={(e) => setFilter(e.target.value)} />}>
        {visible.length === 0 ? <Empty title="No matching job" /> : visible.map((m) => (
          <div key={m.version} className="version-group">
            <button className="version-head" onClick={() => toggle(m.version)} aria-expanded={openVersions.has(m.version)}>
              <span className={`chev ${openVersions.has(m.version) ? "open" : ""}`}><Icon name="chevron" /></span>
              <span className="mono strong">v{m.version}</span>
              <StatusBadge status={m.status} />
              <span className="muted small">{m.jobs.length} job(s)</span>
            </button>
            {openVersions.has(m.version) && (
              <table className="table">
                <thead>
                  <tr><th>#</th><th>Job</th><th>Type</th><th>Status</th><th>Last run</th><th className="num">Items</th><th /></tr>
                </thead>
                <tbody>
                  {m.jobs.map((j) => (
                    <tr key={j.key} className={!j.active ? "disabled" : ""} onClick={() => setSelected(j)}>
                      <td className="muted">{j.order}</td>
                      <td>
                        <div className="strong">{j.name}</div>
                        {j.description && <div className="muted small">{j.description}</div>}
                      </td>
                      <td><TypeTag type={j.type} /></td>
                      <td>{j.active ? <StatusBadge status={j.status} /> : <span className="muted small">disabled</span>}</td>
                      <td className="muted small" title={dateTime(j.lastRunAt)}>{relative(j.lastRunAt)}</td>
                      <td className="num">{number(j.lastProcessed)}</td>
                      <td className="row-actions" onClick={(e) => e.stopPropagation()}>
                        <button className="icon-btn" title="Run this job" disabled={!j.active || status?.running} onClick={() => runJob(j, "migrate")}><Icon name="play" /></button>
                        <button className="icon-btn" title="Roll back this job" disabled={!j.active || status?.running} onClick={() => runJob(j, "rollback")}><Icon name="undo" /></button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        ))}
      </Card>

      {selected && (
        <Modal title={selected.key} onClose={() => setSelected(null)} wide
          footer={
            <>
              <button className="btn danger-outline" disabled={!selected.active || status?.running} onClick={() => runJob(selected, "rollback")}><Icon name="undo" /> Roll back</button>
              <button className="btn primary" disabled={!selected.active || status?.running} onClick={() => runJob(selected, "migrate")}><Icon name="play" /> Run</button>
            </>
          }>
          <div className="job-meta">
            <TypeTag type={selected.type} />
            <StatusBadge status={selected.status} />
            {!selected.active && <span className="muted">disabled</span>}
          </div>
          {selected.description && <p>{selected.description}</p>}
          {selected.lastError && <pre className="error-box">{selected.lastError}</pre>}
          <dl className="kv">
            <dt>Version</dt><dd className="mono">{selected.version}</dd>
            <dt>Order</dt><dd>{selected.order}</dd>
            <dt>Last run</dt><dd>{dateTime(selected.lastRunAt)}</dd>
            <dt>Items processed</dt><dd>{number(selected.lastProcessed)}</dd>
            {Object.entries(selected.details ?? {}).map(([k, v]) => (
              <Detail key={k} name={k} value={v} />
            ))}
          </dl>
        </Modal>
      )}
    </div>
  );
}

function Detail({ name, value }: { name: string; value: unknown }) {
  const label = name.replace(/([A-Z])/g, " $1").replace(/^./, (c) => c.toUpperCase());
  let content: React.ReactNode;
  if (Array.isArray(value)) content = value.length ? value.map((v) => <div key={String(v)} className="mono">{String(v)}</div>) : "—";
  else if (value && typeof value === "object")
    content = (
      <table className="mini">
        <tbody>{Object.entries(value as Record<string, unknown>).map(([k, v]) => <tr key={k}><td className="mono">{k}</td><td className="muted">←</td><td className="mono">{String(v)}</td></tr>)}</tbody>
      </table>
    );
  else if (typeof value === "string" && value.length > 60) content = <pre className="code">{value}</pre>;
  else content = <span className="mono">{String(value)}</span>;
  return (<><dt>{label}</dt><dd>{content}</dd></>);
}
