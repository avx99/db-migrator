import { useEffect, useState } from "react";
import { api } from "../api";
import type { Execution, HistoryEvent } from "../types";
import { Card, Empty, Icon, LevelTag, Modal, StatusBadge, TypeTag } from "../components/ui";
import { dateTime, duration, number, time } from "../format";

export function History({ tick }: { tick: number }) {
  const [executions, setExecutions] = useState<Execution[]>([]);
  const [selected, setSelected] = useState<Execution | null>(null);
  const [events, setEvents] = useState<HistoryEvent[]>([]);
  const [op, setOp] = useState<"ALL" | "MIGRATE" | "ROLLBACK">("ALL");
  const [onlyFailed, setOnlyFailed] = useState(false);

  useEffect(() => {
    api.history(300).then(setExecutions).catch(() => undefined);
  }, [tick]);

  useEffect(() => {
    if (selected) api.executionEvents(selected.id).then(setEvents).catch(() => setEvents([]));
  }, [selected]);

  const shown = executions.filter((e) => (op === "ALL" || e.operation === op) && (!onlyFailed || e.status === "FAILED"));

  return (
    <Card title="Execution history" actions={
      <>
        <select value={op} onChange={(e) => setOp(e.target.value as typeof op)}>
          <option value="ALL">All operations</option>
          <option value="MIGRATE">Migrations</option>
          <option value="ROLLBACK">Rollbacks</option>
        </select>
        <label className="check small"><input type="checkbox" checked={onlyFailed} onChange={(e) => setOnlyFailed(e.target.checked)} /> Failed only</label>
        <button className="icon-btn" title="Refresh" onClick={() => api.history(300).then(setExecutions)}><Icon name="refresh" /></button>
      </>
    }>
      {shown.length === 0 ? <Empty title="No executions yet" /> : (
        <table className="table">
          <thead><tr><th>Started</th><th>Operation</th><th>Job</th><th>Type</th><th>Status</th><th className="num">Items</th><th>Duration</th></tr></thead>
          <tbody>
            {shown.map((e) => (
              <tr key={e.id} onClick={() => setSelected(e)}>
                <td className="small">{dateTime(e.startedAt)}</td>
                <td><span className={`op op-${e.operation.toLowerCase()}`}>{e.operation}</span></td>
                <td><span className="mono">{e.version}</span> <span className="strong">{e.job}</span></td>
                <td>{e.jobType && <TypeTag type={e.jobType} />}</td>
                <td><StatusBadge status={e.status} /></td>
                <td className="num">{e.operation === "MIGRATE" ? `${number(e.processed)} / ${number(e.total)}` : "—"}</td>
                <td className="small">{duration(e.startedAt, e.finishedAt)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {selected && (
        <Modal title={`${selected.operation} ${selected.version}/${selected.job}`} onClose={() => setSelected(null)} wide>
          <dl className="kv">
            <dt>Status</dt><dd><StatusBadge status={selected.status} /></dd>
            <dt>Run</dt><dd className="mono small">{selected.runId}</dd>
            <dt>Started</dt><dd>{dateTime(selected.startedAt)}</dd>
            <dt>Duration</dt><dd>{duration(selected.startedAt, selected.finishedAt)}</dd>
            {selected.operation === "MIGRATE" && (<><dt>Items</dt><dd>{number(selected.processed)} / {number(selected.total)}</dd></>)}
          </dl>
          {selected.error && <pre className="error-box">{selected.error}</pre>}
          <h4>Events</h4>
          <div className="console small-console">
            {events.length === 0 && <div className="console-empty">No events</div>}
            {events.map((e) => (
              <div key={e.id} className={`line line-${e.level.toLowerCase()}`}>
                <span className="ts">{time(e.createdAt)}</span>
                <LevelTag level={e.level} />
                <span className="msg">{e.message}</span>
              </div>
            ))}
          </div>
        </Modal>
      )}
    </Card>
  );
}
