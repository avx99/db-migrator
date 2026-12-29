import { useEffect, useState } from "react";
import { api } from "../api";
import type { Settings } from "../types";
import { Card } from "../components/ui";
import { useToast } from "../components/Toasts";

export function SettingsView({ running }: { running: boolean }) {
  const [settings, setSettings] = useState<Settings | null>(null);
  const [saved, setSaved] = useState<Settings | null>(null);
  const toast = useToast();

  useEffect(() => {
    api.settings().then((s) => { setSettings(s); setSaved(s); }).catch((e) => toast("error", e.message));
  }, [toast]);

  if (!settings) return <Card title="Settings"><div className="muted">Loading…</div></Card>;
  const dirty = JSON.stringify(settings) !== JSON.stringify(saved);
  const set = <K extends keyof Settings>(k: K, v: Settings[K]) => setSettings({ ...settings, [k]: v });

  const save = async () => {
    try {
      const s = await api.saveSettings(settings);
      setSettings(s);
      setSaved(s);
      toast("success", "Settings saved. They apply to the next run.");
    } catch (e) {
      toast("error", (e as Error).message);
    }
  };

  return (
    <Card title="Settings" actions={<span className="muted small">Runtime only: restart restores application.yml values</span>}>
      <div className="form">
        <Field label="Mode" help="Decided at startup (migration.mode).">
          <input value={settings.mode} disabled />
        </Field>
        <Field label="Executor" help="PARALLEL processes the batches of a job concurrently on virtual threads.">
          <div className="segmented">
            {(["SEQUENTIAL", "PARALLEL"] as const).map((e) => (
              <button key={e} className={settings.executor === e ? "on" : ""} onClick={() => set("executor", e)}>{e}</button>
            ))}
          </div>
        </Field>
        <Field label="Parallel threads" help="Max batches of the same job running at once (PARALLEL only).">
          <input type="number" min={1} max={256} value={settings.parallelThreads} disabled={settings.executor !== "PARALLEL"}
                 onChange={(e) => set("parallelThreads", Number(e.target.value))} />
        </Field>
        <Field label="Batch size" help="Items passed to each Job#migrate(page, size, version) call.">
          <input type="number" min={1} value={settings.batchSize} onChange={(e) => set("batchSize", Number(e.target.value))} />
        </Field>
        <Field label="Rollback strategy" help="ON_ERROR rolls back the jobs of a failing run, newest first. FORCE only applies to automatic startup runs.">
          <select value={settings.rollbackStrategy} onChange={(e) => set("rollbackStrategy", e.target.value as Settings["rollbackStrategy"])}>
            <option value="NONE">NONE: stop on first failure</option>
            <option value="ON_ERROR">ON_ERROR: roll back the run on failure</option>
            <option value="FORCE">FORCE: startup runs roll back instead of migrate</option>
          </select>
        </Field>
        <Field label="Skip executed jobs" help="Uses history to skip jobs that are already migrated.">
          <label className="switch">
            <input type="checkbox" checked={settings.skipExecuted} onChange={(e) => set("skipExecuted", e.target.checked)} />
            <span />
          </label>
        </Field>
      </div>
      <div className="form-actions">
        <button className="btn ghost" disabled={!dirty} onClick={() => setSettings(saved)}>Reset</button>
        <button className="btn primary" disabled={!dirty || running} onClick={save}>{running ? "Run in progress…" : "Save settings"}</button>
      </div>
    </Card>
  );
}

function Field({ label, help, children }: { label: string; help: string; children: React.ReactNode }) {
  return (
    <div className="field">
      <div><div className="field-label">{label}</div><div className="field-help">{help}</div></div>
      <div className="field-control">{children}</div>
    </div>
  );
}
