"use client";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { AlertOctagon, ArrowDown, ArrowUp, ChevronLeft, ChevronRight, Clock, Info, Inbox, Minus, RefreshCw, Search, X } from "lucide-react";
import { isUnavailable, number, percent, timeOnly, type Metric } from "../lib/format";
import { useAdmin } from "./admin-context";
import type { AdminApiError } from "../lib/api";

export function PageHeader({ title, description, actions }: { title: string; description?: ReactNode; actions?: ReactNode }) {
  return <header className="a-page-head"><div><h1>{title}</h1>{description && <p>{description}</p>}</div>{actions && <div className="a-toolbar">{actions}</div>}</header>;
}

export function Tip({ text, label = "More information" }: { text: string; label?: string }) {
  return <span className="a-tip" tabIndex={0} role="note" aria-label={`${label}: ${text}`}><Info size={13} aria-hidden /><span className="a-tip-text" aria-hidden>{text}</span></span>;
}

export function Card({ title, description, actions, children, className = "", tip }: { title?: string; description?: ReactNode; actions?: ReactNode; children: ReactNode; className?: string; tip?: string }) {
  return <section className={`a-card ${className}`}>
    {(title || actions) && <div className="a-card-head"><div>{title && <h2 style={{ display: "flex", gap: 6, alignItems: "center" }}>{title}{tip && <Tip text={tip} />}</h2>}{description && <p>{description}</p>}</div>{actions}</div>}
    {children}
  </section>;
}

export function Section({ title, children }: { title: string; children: ReactNode }) {
  return <div className="a-section"><h2 className="a-section-title">{title}</h2>{children}</div>;
}

export function Skeleton({ height = 16, width = "100%", count = 1 }: { height?: number; width?: number | string; count?: number }) {
  return <>{Array.from({ length: count }, (_, i) => <span key={i} className="a-skel" style={{ height, width, marginBottom: count > 1 ? 8 : 0 }} aria-hidden />)}</>;
}
export function Loading({ rows = 4 }: { rows?: number }) { return <div role="status" aria-label="Loading"><Skeleton height={18} count={rows} /></div>; }

export function EmptyState({ title, children, icon }: { title: string; children?: ReactNode; icon?: ReactNode }) {
  return <div className="a-empty">{icon ?? <Inbox size={28} />}<strong>{title}</strong>{children && <span style={{ maxWidth: 460 }}>{children}</span>}</div>;
}
export function ErrorState({ error, retry }: { error: AdminApiError | Error; retry?: () => void }) {
  return <div className="a-error" role="alert"><AlertOctagon size={26} /><strong>Could not load this data</strong><span>{error.message}</span>{retry && <button className="a-btn small" onClick={retry}><RefreshCw size={14} />Try again</button>}</div>;
}

/** Renders loading / error / empty / content consistently for a query. */
export function Async<T>({ state, children, empty, isEmpty, rows }: { state: { data: T | null; error: AdminApiError | null; loading: boolean; refresh: () => void }; children: (data: T) => ReactNode; empty?: ReactNode; isEmpty?: (data: T) => boolean; rows?: number }) {
  if (state.error && !state.data) return <ErrorState error={state.error} retry={state.refresh} />;
  if (!state.data) return <Loading rows={rows} />;
  if (isEmpty?.(state.data)) return <>{empty ?? <EmptyState title="Nothing here yet" />}</>;
  return <>{children(state.data)}</>;
}

export type Tone = "ok" | "warn" | "bad" | "info" | "accent" | "";
export function Badge({ tone = "", children }: { tone?: Tone; children: ReactNode }) { return <span className={`a-badge ${tone}`}>{children}</span>; }

const TONES: Record<string, Tone> = {
  ENABLED: "ok", LIVE: "ok", COMPLETED: "ok", RESOLVED: "ok", SUCCESS: "ok", UP: "ok", CLEAR: "",
  MAINTENANCE: "warn", IN_PROGRESS: "info", SCHEDULED: "info", PLAYING: "info", LOBBY: "accent", OPEN: "accent", HIGH: "warn", URGENT: "bad", WARN: "warn",
  DISABLED: "bad", BANNED: "bad", CANCELLED: "warn", ABANDONED: "bad", FAILURE: "bad", DENIED: "bad", ERROR: "bad", DOWN: "bad",
  COMING_SOON: "", INACTIVE: "", EXPIRED: "", ARCHIVED: "", DISMISSED: "", FINISHED: "", LOW: "", NORMAL: "",
};
export function StatusBadge({ value }: { value?: string | null }) {
  if (!value) return <span className="a-faint">—</span>;
  return <Badge tone={TONES[value] ?? ""}>{value.toLowerCase().replace(/_/g, " ")}</Badge>;
}

export function Delta({ change }: { change?: number | null }) {
  if (change === null || change === undefined) return null;
  const pct = Math.abs(change * 100);
  const dir = Math.abs(change) < 0.005 ? "flat" : change > 0 ? "up" : "down";
  const Icon = dir === "up" ? ArrowUp : dir === "down" ? ArrowDown : Minus;
  return <span className={`a-delta ${dir}`}><Icon size={12} aria-hidden /><span className="a-sr">{dir === "up" ? "Up" : dir === "down" ? "Down" : "No change"}</span>{pct.toFixed(pct < 10 ? 1 : 0)}%</span>;
}

export function Kpi({ label, value, format = "number", change, foot, live, tip }: { label: string; value: Metric; format?: "number" | "percent" | ((v: number) => string); change?: number | null; foot?: ReactNode; live?: boolean; tip?: string }) {
  const unavailable = isUnavailable(value);
  const text = unavailable ? "Unavailable" : typeof format === "function" ? format(Number(value)) : format === "percent" ? percent(value) : number(value);
  return <div className="a-card a-kpi">
    <span className="a-kpi-label">{live ? <span className="a-tag-live">Live</span> : null}{label}{tip && <Tip text={tip} />}</span>
    <span className={`a-kpi-value ${unavailable ? "unavailable" : ""}`}>{text}</span>
    {(change !== undefined || foot) && <span className="a-kpi-foot"><Delta change={change} />{foot}</span>}
  </div>;
}

export function RefreshStamp({ at, onRefresh, live }: { at: Date | null; onRefresh?: () => void; live?: string }) {
  const { timezone } = useAdmin();
  return <span className="a-stamp"><Clock size={13} aria-hidden />{at ? <>Updated {timeOnly(at, timezone)}</> : "Loading…"}{live && <span className="a-faint">· auto-refresh {live}</span>}
    {onRefresh && <button className="a-icon-btn" style={{ width: 28, height: 28 }} onClick={onRefresh} aria-label="Refresh now"><RefreshCw size={13} /></button>}</span>;
}

export type Column<T> = { key: string; header: ReactNode; render: (row: T) => ReactNode; numeric?: boolean; wrap?: boolean; sort?: string };
export function DataTable<T>({ columns, rows, rowKey, onRowClick, caption, sort, onSort }: { columns: Column<T>[]; rows: T[]; rowKey: (row: T) => string; onRowClick?: (row: T) => void; caption: string; sort?: string; onSort?: (key: string) => void }) {
  return <div className="a-table-wrap"><table className="a-table"><caption className="a-sr">{caption}</caption>
    <thead><tr>{columns.map(c => <th key={c.key} scope="col" className={c.numeric ? "num" : ""} aria-sort={c.sort && sort?.startsWith(c.sort) ? (sort.endsWith("asc") ? "ascending" : "descending") : undefined}>
      {c.sort && onSort ? <button onClick={() => onSort(c.sort!)}>{c.header}{sort?.startsWith(c.sort) ? sort.endsWith("asc") ? <ArrowUp size={12} /> : <ArrowDown size={12} /> : null}</button> : c.header}</th>)}</tr></thead>
    <tbody>{rows.map(row => <tr key={rowKey(row)} className={onRowClick ? "clickable" : ""} onClick={onRowClick ? () => onRowClick(row) : undefined}>
      {columns.map((c, i) => <td key={c.key} className={`${c.numeric ? "num" : ""} ${c.wrap ? "wrap" : ""}`}>
        {i === 0 && onRowClick ? <button className="a-link" onClick={e => { e.stopPropagation(); onRowClick(row); }}>{c.render(row)}</button> : c.render(row)}</td>)}</tr>)}</tbody>
  </table></div>;
}

export function Pager({ page, size, total, onPage, onSize }: { page: number; size: number; total: number; onPage: (p: number) => void; onSize?: (s: number) => void }) {
  const pages = Math.max(1, Math.ceil(total / size));
  const from = total === 0 ? 0 : page * size + 1, to = Math.min(total, (page + 1) * size);
  return <nav className="a-pager" aria-label="Pagination"><span>{from}–{to} of {number(total)}</span>
    <span className="a-toolbar">
      {onSize && <label className="a-field" style={{ flexDirection: "row", alignItems: "center" }}><span>Rows</span><select className="a-select" value={size} onChange={e => onSize(+e.target.value)}>{[10, 25, 50, 100].map(n => <option key={n}>{n}</option>)}</select></label>}
      <button className="a-btn small" disabled={page === 0} onClick={() => onPage(page - 1)} aria-label="Previous page"><ChevronLeft size={15} /></button>
      <span>Page {page + 1} of {pages}</span>
      <button className="a-btn small" disabled={page + 1 >= pages} onClick={() => onPage(page + 1)} aria-label="Next page"><ChevronRight size={15} /></button>
    </span></nav>;
}

export function SearchInput({ value, onChange, placeholder, label }: { value: string; onChange: (v: string) => void; placeholder: string; label: string }) {
  return <label className="a-field"><span>{label}</span><span className="a-search"><Search size={15} /><input className="a-input" type="search" value={value} placeholder={placeholder} onChange={e => onChange(e.target.value)} /></span></label>;
}

export function Select({ label, value, onChange, options }: { label: string; value: string; onChange: (v: string) => void; options: [string, string][] }) {
  return <label className="a-field"><span>{label}</span><select className="a-select" value={value} onChange={e => onChange(e.target.value)}>{options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></label>;
}

export type RangeValue = { preset: string; from: string; to: string };
export const RANGE_PRESETS: [string, string][] = [["today", "Today"], ["yesterday", "Yesterday"], ["7d", "Last 7 days"], ["30d", "Last 30 days"], ["90d", "Last 90 days"], ["custom", "Custom"]];
export function rangeQuery(r: RangeValue) { return r.preset === "custom" ? { range: "custom", from: r.from, to: r.to } : { range: r.preset }; }
export function RangeFilter({ value, onChange }: { value: RangeValue; onChange: (v: RangeValue) => void }) {
  const [draft, setDraft] = useState({ from: value.from, to: value.to });
  return <div className="a-toolbar" role="group" aria-label="Date range">
    <div className="a-segmented">{RANGE_PRESETS.map(([k, l]) => <button key={k} aria-pressed={value.preset === k} onClick={() => onChange({ ...value, preset: k, ...(k === "custom" && !value.from ? defaultCustom() : {}) })}>{l}</button>)}</div>
    {value.preset === "custom" && <form className="a-toolbar" onSubmit={e => { e.preventDefault(); if (draft.from && draft.to && draft.from <= draft.to) onChange({ preset: "custom", ...draft }); }}>
      <label className="a-field"><span className="a-sr">From</span><input className="a-input" type="date" value={draft.from} max={draft.to || undefined} onChange={e => setDraft(d => ({ ...d, from: e.target.value }))} aria-label="From date" /></label>
      <label className="a-field"><span className="a-sr">To</span><input className="a-input" type="date" value={draft.to} min={draft.from || undefined} onChange={e => setDraft(d => ({ ...d, to: e.target.value }))} aria-label="To date" /></label>
      <button className="a-btn small" disabled={!draft.from || !draft.to || draft.from > draft.to}>Apply</button>
    </form>}
  </div>;
}
function defaultCustom() { const to = new Date(), from = new Date(Date.now() - 13 * 864e5); return { from: from.toISOString().slice(0, 10), to: to.toISOString().slice(0, 10) }; }

/** Side drawer built on <dialog> (focus trapping, Escape to close). */
export function Drawer({ open, title, onClose, children, actions }: { open: boolean; title: ReactNode; onClose: () => void; children: ReactNode; actions?: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => { const d = ref.current; if (!d) return; if (open && !d.open) d.showModal(); if (!open && d.open) d.close(); }, [open]);
  return <dialog ref={ref} className="a-drawer" onClose={onClose} onCancel={e => { e.preventDefault(); onClose(); }} aria-label={typeof title === "string" ? title : "Details"}>
    {open && <><div className="a-drawer-head"><h2>{title}</h2><span className="a-toolbar">{actions}<button className="a-icon-btn" onClick={onClose} aria-label="Close"><X size={16} /></button></span></div>
      <div className="a-drawer-body">{children}</div></>}
  </dialog>;
}

export function Banner({ tone = "", children, icon }: { tone?: "" | "warn" | "bad"; children: ReactNode; icon?: ReactNode }) {
  return <div className={`a-banner ${tone}`} role={tone ? "alert" : undefined}>{icon ?? <Info size={16} />}<div>{children}</div></div>;
}
