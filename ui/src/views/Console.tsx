import { useEffect, useMemo, useRef, useState } from "react";
import type { Level, MigrationEvent } from "../types";
import { Icon, LevelTag } from "../components/ui";
import { time } from "../format";

const LEVELS: Level[] = ["DEBUG", "INFO", "WARN", "ERROR"];
const KINDS = [
  { id: "LOG", label: "Logs" },
  { id: "EVENT", label: "Job events" },
  { id: "STATUS", label: "Run status" },
] as const;

export function Console({ lines, clear }: { lines: MigrationEvent[]; clear: () => void }) {
  const [levels, setLevels] = useState<Set<Level>>(new Set(["INFO", "WARN", "ERROR"]));
  const [kinds, setKinds] = useState<Set<string>>(new Set(["LOG", "EVENT", "STATUS"]));
  const [query, setQuery] = useState("");
  const [paused, setPaused] = useState(false);
  const [frozen, setFrozen] = useState<MigrationEvent[] | null>(null);
  const [follow, setFollow] = useState(true);
  const box = useRef<HTMLDivElement>(null);

  useEffect(() => setFrozen(paused ? lines : null), [paused]); // eslint-disable-line react-hooks/exhaustive-deps

  const shown = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (frozen ?? lines).filter((l) =>
      levels.has(l.level) && kinds.has(l.kind) && (!q || l.message.toLowerCase().includes(q) || (l.job ?? "").toLowerCase().includes(q)));
  }, [lines, frozen, levels, kinds, query]);

  useEffect(() => {
    if (follow && box.current) box.current.scrollTop = box.current.scrollHeight;
  }, [shown, follow]);

  const flip = <T,>(set: Set<T>, value: T, update: (s: Set<T>) => void) => {
    const n = new Set(set);
    n.has(value) ? n.delete(value) : n.add(value);
    update(n);
  };

  return (
    <div className="console-view">
      <div className="console-toolbar">
        <div className="chips">
          {LEVELS.map((l) => (
            <button key={l} className={`chip level-${l.toLowerCase()} ${levels.has(l) ? "on" : ""}`} onClick={() => flip(levels, l, setLevels)}>{l}</button>
          ))}
        </div>
        <div className="chips">
          {KINDS.map((k) => (
            <button key={k.id} className={`chip ${kinds.has(k.id) ? "on" : ""}`} onClick={() => flip(kinds, k.id as string, setKinds)}>{k.label}</button>
          ))}
        </div>
        <input className="search" placeholder="Search…" value={query} onChange={(e) => setQuery(e.target.value)} />
        <div className="spacer" />
        <label className="check small"><input type="checkbox" checked={follow} onChange={(e) => setFollow(e.target.checked)} /> Auto-scroll</label>
        <button className={`btn ghost ${paused ? "active" : ""}`} onClick={() => setPaused((p) => !p)}>
          <Icon name={paused ? "play" : "pause"} /> {paused ? "Resume" : "Pause"}
        </button>
        <button className="btn ghost" onClick={clear}><Icon name="trash" /> Clear</button>
      </div>
      <div className="console" ref={box} onScroll={(e) => {
        const el = e.currentTarget;
        const atBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 30;
        if (atBottom !== follow) setFollow(atBottom);
      }}>
        {shown.length === 0 && <div className="console-empty">Waiting for events… start a migration to see logs here.</div>}
        {shown.map((l) => (
          <div key={l.id} className={`line line-${l.level.toLowerCase()} kind-${l.kind.toLowerCase()}`}>
            <span className="ts">{time(l.timestamp)}</span>
            <LevelTag level={l.level} />
            <span className="src">{l.kind === "LOG" ? (l.data?.logger ?? "log") : l.kind === "EVENT" ? `${l.version}/${l.job}` : "run"}</span>
            <span className="msg">{l.message}</span>
          </div>
        ))}
      </div>
      <div className="console-footer muted small">{shown.length} of {(frozen ?? lines).length} lines{paused ? " · paused" : ""}</div>
    </div>
  );
}
