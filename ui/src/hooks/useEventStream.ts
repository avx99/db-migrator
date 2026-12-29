import { useEffect, useRef, useState } from "react";
import { api } from "../api";
import type { MigrationEvent } from "../types";

export type Connection = "connecting" | "live" | "offline";

export interface Progress {
  processed: number;
  total: number;
  job: string;
  version: string;
}

const MAX = 2000;

/**
 * Subscribes to the server-sent event stream. Keeps the last log/event lines, the live progress of
 * the running job and calls `onChange` (debounced) whenever the server state probably changed.
 */
export function useEventStream(onChange: () => void) {
  const [lines, setLines] = useState<MigrationEvent[]>([]);
  const [progress, setProgress] = useState<Progress | null>(null);
  const [connection, setConnection] = useState<Connection>("connecting");
  const changeRef = useRef(onChange);
  changeRef.current = onChange;

  useEffect(() => {
    let timer: number | undefined;
    const notify = () => {
      window.clearTimeout(timer);
      timer = window.setTimeout(() => changeRef.current(), 250);
    };

    api.events().then((recent) => setLines(recent.slice(-MAX))).catch(() => undefined);

    const source = new EventSource(api.streamUrl);
    source.addEventListener("hello", () => setConnection("live"));
    source.onerror = () => setConnection(source.readyState === EventSource.CLOSED ? "offline" : "connecting");
    source.onopen = () => setConnection("live");

    const push = (e: MessageEvent) => {
      const event = JSON.parse(e.data) as MigrationEvent;
      setLines((prev) => {
        const next = prev.length >= MAX ? prev.slice(prev.length - MAX + 1) : prev.slice();
        next.push(event);
        return next;
      });
      return event;
    };
    source.addEventListener("log", push);
    source.addEventListener("event", (e) => {
      push(e as MessageEvent);
      notify();
    });
    source.addEventListener("status", (e) => {
      const event = push(e as MessageEvent);
      const run = event.data?.run;
      if (run && run.status !== "RUNNING") setProgress(null);
      notify();
    });
    source.addEventListener("progress", (e) => {
      const event = JSON.parse((e as MessageEvent).data) as MigrationEvent;
      setProgress({
        processed: event.data.processed,
        total: event.data.total,
        job: event.job ?? "",
        version: event.version ?? "",
      });
    });

    return () => {
      window.clearTimeout(timer);
      source.close();
    };
  }, []);

  return { lines, setLines, progress, connection };
}
