import type { DataSourceInfo, Execution, HistoryEvent, Migration, MigrationEvent, Settings, Status } from "./types";

const BASE = "api/migrations";

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    ...init,
    headers: { "Content-Type": "application/json", ...(init?.headers ?? {}) },
  });
  if (!res.ok) {
    let message = `${res.status} ${res.statusText}`;
    try {
      const body = await res.json();
      if (body?.error) message = body.error;
    } catch {
      /* not json */
    }
    throw new Error(message);
  }
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const api = {
  migrations: () => request<Migration[]>(""),
  status: () => request<Status>("/status"),
  history: (limit = 200) => request<Execution[]>(`/history?limit=${limit}`),
  executionEvents: (id: string) => request<HistoryEvent[]>(`/history/${id}/events`),
  events: () => request<MigrationEvent[]>("/events"),
  datasources: () => request<DataSourceInfo[]>("/datasources"),
  settings: () => request<Settings>("/settings"),
  saveSettings: (s: Partial<Settings>) => request<Settings>("/settings", { method: "PUT", body: JSON.stringify(s) }),
  migrate: (from: string, to: string, force: boolean) =>
    request<void>("/migrate", { method: "POST", body: JSON.stringify({ from, to, force }) }),
  rollback: (from: string, to: string, force: boolean) =>
    request<void>("/rollback", { method: "POST", body: JSON.stringify({ from, to, force }) }),
  runJob: (version: string, name: string, op: "migrate" | "rollback") =>
    request<void>(`/jobs/${encodeURIComponent(version)}/${encodeURIComponent(name)}/${op}`, { method: "POST" }),
  streamUrl: `${BASE}/events/stream`,
};
