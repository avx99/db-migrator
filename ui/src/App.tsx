import { useCallback, useEffect, useState } from "react";
import { api } from "./api";
import type { Migration, Status } from "./types";
import { useEventStream } from "./hooks/useEventStream";
import { Icon, ProgressBar } from "./components/ui";
import { Overview } from "./views/Overview";
import { Migrations } from "./views/Migrations";
import { Console } from "./views/Console";
import { History } from "./views/History";
import { DataSources } from "./views/DataSources";
import { SettingsView } from "./views/SettingsView";

const VIEWS = [
  { id: "overview", label: "Overview", icon: "grid" },
  { id: "migrations", label: "Migrations", icon: "layers" },
  { id: "console", label: "Live console", icon: "terminal" },
  { id: "history", label: "History", icon: "clock" },
  { id: "datasources", label: "Data sources", icon: "database" },
  { id: "settings", label: "Settings", icon: "settings" },
] as const;
type ViewId = (typeof VIEWS)[number]["id"];

const viewFromHash = (): ViewId => {
  const id = window.location.hash.replace(/^#\/?/, "").split("?")[0];
  return (VIEWS.find((v) => v.id === id)?.id ?? "overview") as ViewId;
};

export function App() {
  const [view, setView] = useState<ViewId>(viewFromHash);
  const [focus, setFocus] = useState<string | null>(null);
  const [migrations, setMigrations] = useState<Migration[]>([]);
  const [status, setStatus] = useState<Status | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const [theme, setTheme] = useState<"dark" | "light">(() => (localStorage.getItem("dbm-theme") as "dark" | "light") ?? "dark");

  const refresh = useCallback(() => {
    Promise.all([api.migrations(), api.status()])
      .then(([m, s]) => { setMigrations(m); setStatus(s); setError(null); setTick((t) => t + 1); })
      .catch((e) => setError(e.message));
  }, []);

  const { lines, setLines, progress, connection } = useEventStream(refresh);

  useEffect(() => { refresh(); const id = window.setInterval(refresh, 10_000); return () => window.clearInterval(id); }, [refresh]);
  useEffect(() => {
    const onHash = () => setView(viewFromHash());
    window.addEventListener("hashchange", onHash);
    return () => window.removeEventListener("hashchange", onHash);
  }, []);
  useEffect(() => { document.documentElement.dataset.theme = theme; localStorage.setItem("dbm-theme", theme); }, [theme]);

  const go = (id: ViewId) => { window.location.hash = `/${id}`; setView(id); };
  const run = status?.current;
  const errors = lines.filter((l) => l.level === "ERROR").length;

  return (
    <div className="app">
      <aside className="sidebar">
        <div className="brand">
          <img src="./favicon.svg" alt="" width={28} height={28} />
          <div><strong>DB Migrator</strong><span>v2 console</span></div>
        </div>
        <nav>
          {VIEWS.map((v) => (
            <button key={v.id} className={view === v.id ? "active" : ""} onClick={() => go(v.id)}>
              <Icon name={v.icon} /> <span>{v.label}</span>
              {v.id === "console" && errors > 0 && <span className="pill bad">{errors}</span>}
              {v.id === "migrations" && <span className="pill">{migrations.reduce((n, m) => n + m.jobs.length, 0)}</span>}
            </button>
          ))}
        </nav>
        <div className="sidebar-footer">
          <div className={`conn conn-${connection}`}><span className="dot" />{connection === "live" ? "Live" : connection === "connecting" ? "Connecting…" : "Offline"}</div>
          <div className="muted small">Mode: {status?.mode ?? "…"}</div>
        </div>
      </aside>

      <main>
        <header className="topbar">
          <h1>{VIEWS.find((v) => v.id === view)?.label}</h1>
          <div className="topbar-right">
            {run ? (
              <div className="running">
                <span className="spinner" />
                <span>{run.operation === "MIGRATE" ? "Migrating" : "Rolling back"} <span className="mono">{run.currentJob ?? ""}</span></span>
                <div className="running-bar"><ProgressBar value={progress?.processed ?? 0} total={progress?.total ?? 0} indeterminate={!progress} /></div>
              </div>
            ) : status?.last ? (
              <span className={`last last-${status.last.status.toLowerCase()}`}>Last run: {status.last.status.toLowerCase()}</span>
            ) : null}
            <button className="icon-btn" title="Refresh" onClick={refresh}><Icon name="refresh" /></button>
            <button className="icon-btn" title="Toggle theme" onClick={() => setTheme(theme === "dark" ? "light" : "dark")}>
              <Icon name={theme === "dark" ? "sun" : "moon"} />
            </button>
          </div>
        </header>
        {error && <div className="banner">Cannot reach the DB Migrator API: {error}</div>}
        <div className="content">
          {view === "overview" && <Overview migrations={migrations} status={status} progress={progress} refresh={refresh}
                                            open={(v) => { setFocus(v); go("migrations"); }} />}
          {view === "migrations" && <Migrations migrations={migrations} status={status} refresh={refresh} focus={focus} />}
          {view === "console" && <Console lines={lines} clear={() => setLines([])} />}
          {view === "history" && <History tick={tick} />}
          {view === "datasources" && <DataSources />}
          {view === "settings" && <SettingsView running={!!status?.running} />}
        </div>
      </main>
    </div>
  );
}
