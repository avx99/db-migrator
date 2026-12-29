import { useEffect, useState } from "react";
import { api } from "../api";
import type { DataSourceInfo } from "../types";
import { Card, Empty, Icon } from "../components/ui";

export function DataSources() {
  const [sources, setSources] = useState<DataSourceInfo[] | null>(null);
  const load = () => api.datasources().then(setSources).catch(() => setSources([]));
  useEffect(() => { load(); }, []);

  return (
    <Card title="Data sources" actions={<button className="btn ghost" onClick={load}><Icon name="refresh" /> Check again</button>}>
      {sources === null ? <div className="muted">Checking connections…</div> : sources.length === 0 ? (
        <Empty title="No data source configured">Declare them under <code>migration.datasources</code>.</Empty>
      ) : (
        <div className="ds-grid">
          {sources.map((s) => (
            <div key={s.name} className={`ds ds-${s.status.toLowerCase()}`}>
              <div className="ds-head">
                <Icon name="database" size={20} />
                <strong>{s.name}</strong>
                <span className={`badge badge-${s.status === "UP" ? "migrated" : "failed"}`}><span className="dot" />{s.status}</span>
              </div>
              <div className="mono small ds-url">{s.url}</div>
              <dl className="kv small">
                <dt>Product</dt><dd>{s.product ?? "—"}</dd>
                <dt>User</dt><dd>{s.username ?? "—"}</dd>
                <dt>Access</dt><dd>{s.readOnly ? "read-only" : "read / write"}</dd>
                <dt>JPA</dt><dd>{s.jpa ? "EntityManagerFactory ready" : "JDBC only"}</dd>
              </dl>
              {s.error && <pre className="error-box">{s.error}</pre>}
              <div className="ds-usage mono small">registry.jdbc("{s.name}"){s.jpa ? ` · registry.entityManager("${s.name}")` : ""}</div>
            </div>
          ))}
        </div>
      )}
    </Card>
  );
}
