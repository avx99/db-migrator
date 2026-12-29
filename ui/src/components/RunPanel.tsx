import { useEffect, useState } from "react";
import { api } from "../api";
import type { Status } from "../types";
import { Card, Icon, Modal } from "./ui";
import { useToast } from "./Toasts";

type Op = "migrate" | "rollback";

/** Version range picker + Migrate / Rollback actions (with confirmation). */
export function RunPanel({ status, onStarted }: { status: Status | null; onStarted: () => void }) {
  const versions = status?.versions ?? [];
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [force, setForce] = useState(false);
  const [confirm, setConfirm] = useState<Op | null>(null);
  const [busy, setBusy] = useState(false);
  const toast = useToast();

  useEffect(() => {
    if (versions.length && !versions.includes(from)) setFrom(versions[0]);
    if (versions.length && !versions.includes(to)) setTo(versions[versions.length - 1]);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [versions.join(",")]);

  const running = !!status?.running;

  const start = async (op: Op) => {
    setBusy(true);
    try {
      if (op === "migrate") await api.migrate(from, to, force);
      else await api.rollback(to, from, force);
      toast("info", `${op === "migrate" ? "Migration" : "Rollback"} started`);
      onStarted();
    } catch (e) {
      toast("error", (e as Error).message);
    } finally {
      setBusy(false);
      setConfirm(null);
    }
  };

  return (
    <Card title="Run" className="run-panel">
      <div className="run-form">
        <label>
          <span>From version</span>
          <select value={from} onChange={(e) => setFrom(e.target.value)} disabled={!versions.length}>
            {versions.map((v) => <option key={v}>{v}</option>)}
          </select>
        </label>
        <Icon name="arrow" />
        <label>
          <span>To version</span>
          <select value={to} onChange={(e) => setTo(e.target.value)} disabled={!versions.length}>
            {versions.map((v) => <option key={v}>{v}</option>)}
          </select>
        </label>
        <label className="check">
          <input type="checkbox" checked={force} onChange={(e) => setForce(e.target.checked)} />
          <span title="Migrate: re-run jobs already migrated. Rollback: also roll back jobs that are not migrated.">Force</span>
        </label>
        <div className="run-buttons">
          <button className="btn primary" disabled={running || busy || !versions.length} onClick={() => setConfirm("migrate")}>
            <Icon name="play" /> Migrate
          </button>
          <button className="btn danger-outline" disabled={running || busy || !versions.length} onClick={() => setConfirm("rollback")}>
            <Icon name="undo" /> Rollback
          </button>
        </div>
      </div>
      {confirm && (
        <Modal
          title={confirm === "migrate" ? "Start migration?" : "Start rollback?"}
          onClose={() => setConfirm(null)}
          footer={
            <>
              <button className="btn ghost" onClick={() => setConfirm(null)}>Cancel</button>
              <button className={`btn ${confirm === "migrate" ? "primary" : "danger"}`} disabled={busy} onClick={() => start(confirm)}>
                {confirm === "migrate" ? "Migrate" : "Roll back"}
              </button>
            </>
          }
        >
          {confirm === "migrate" ? (
            <p>Every enabled job from <b>{from}</b> to <b>{to}</b> will run in version and order sequence
              {force ? ", including jobs that are already migrated." : ". Jobs already migrated are skipped."}</p>
          ) : (
            <p>Jobs from <b>{to}</b> down to <b>{from}</b> (inclusive) will be rolled back, newest first
              {force ? ", including jobs that are not marked as migrated." : "."} This changes data in your target databases.</p>
          )}
        </Modal>
      )}
    </Card>
  );
}
