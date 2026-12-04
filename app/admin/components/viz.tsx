"use client";
import dynamic from "next/dynamic";
import { useState, type ReactNode } from "react";
import { Table2, BarChart3 } from "lucide-react";
import { Skeleton, Tip } from "./ui";
import { number, percent, shortDate } from "../lib/format";
import type { Series } from "./charts";

/** Recharts loads only when a chart scrolls onto a page that needs it. */
export const TrendChart = dynamic(() => import("./charts").then(m => m.TrendChart), { ssr: false, loading: () => <Skeleton height={240} /> });
export const Donut = dynamic(() => import("./charts").then(m => m.Donut), { ssr: false, loading: () => <Skeleton height={200} /> });
export type { Series };

/** Chart wrapper: title, definition, legend (for ≥2 series), and a table view so data is never colour-only. */
export function ChartFrame({ title, tip, series, rows, columns, children, note, badge }: { title: string; tip?: string; series?: Series[]; rows?: Record<string, unknown>[]; columns?: { key: string; label: string; format?: (v: unknown) => string }[]; children: ReactNode; note?: ReactNode; badge?: ReactNode }) {
  const [table, setTable] = useState(false);
  return <section className="a-card">
    <div className="a-card-head"><div><h2 style={{ display: "flex", gap: 6, alignItems: "center", flexWrap: "wrap" }}>{title}{tip && <Tip text={tip} />}{badge}</h2></div>
      {rows && columns && <button className="a-btn small ghost" onClick={() => setTable(t => !t)} aria-pressed={table}>{table ? <><BarChart3 size={14} />Chart</> : <><Table2 size={14} />Table</>}</button>}</div>
    {series && series.length > 1 && !table && <div className="a-chart-legend">{series.map(s => <span key={s.key}><span className="a-swatch" style={{ background: s.color }} />{s.label}</span>)}</div>}
    {table && rows && columns ? <div className="a-table-wrap" style={{ maxHeight: 320, overflow: "auto" }}><table className="a-table"><caption className="a-sr">{title}</caption>
      <thead><tr>{columns.map(c => <th key={c.key} scope="col">{c.label}</th>)}</tr></thead>
      <tbody>{rows.map((r, i) => <tr key={i}>{columns.map(c => <td key={c.key}>{c.format ? c.format(r[c.key]) : r[c.key] === null || r[c.key] === undefined ? "Not measured" : String(r[c.key])}</td>)}</tr>)}</tbody></table></div> : children}
    {note && <p className="a-note">{note}</p>}
  </section>;
}

export const dateColumn = { key: "date", label: "Date", format: (v: unknown) => shortDate(String(v)) };
export const numColumn = (key: string, label: string) => ({ key, label, format: (v: unknown) => v === null || v === undefined ? "Not measured" : number(v as number, 2) });

/** Horizontal bars for ranked categories (one fixed colour per entity). */
export function BarList({ items, max, valueFormat = v => number(v) }: { items: { label: string; value: number | null; color?: string; sub?: string }[]; max?: number; valueFormat?: (v: number) => string }) {
  const top = max ?? Math.max(1, ...items.map(i => i.value ?? 0));
  return <div className="a-bars">{items.map(i => <div className="a-bar-row" key={i.label} title={`${i.label}: ${i.value === null ? "not measured" : valueFormat(i.value)}`}>
    <span style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{i.label}</span>
    <span className="a-bar-track" aria-hidden><span className="a-bar-fill" style={{ display: "block", width: `${i.value === null ? 0 : Math.max(i.value > 0 ? 2 : 0, (i.value / top) * 100)}%`, background: i.color }} /></span>
    <span style={{ textAlign: "right", fontVariantNumeric: "tabular-nums" }}>{i.value === null ? <span className="a-faint">n/a</span> : valueFormat(i.value)}{i.sub && <span className="a-faint"> {i.sub}</span>}</span>
  </div>)}</div>;
}

/** Weekday × hour heatmap on a single-hue (purple) sequential ramp. */
export function Heatmap({ cells }: { cells: { day: string; hour: number; events: number }[] }) {
  const max = Math.max(1, ...cells.map(c => c.events));
  const days = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
  const shade = (n: number) => n === 0 ? "#231d36" : `color-mix(in oklab, #9b5cff ${Math.round(18 + (n / max) * 82)}%, #231d36)`;
  return <div>
    <div className="a-heat" role="img" aria-label="Activity by weekday and hour; use the table view for exact values">
      <span />{Array.from({ length: 24 }, (_, h) => <span key={h} style={{ textAlign: "center" }}>{h % 3 === 0 ? h : ""}</span>)}
      {days.map(d => <HeatRow key={d} day={d} cells={cells.filter(c => c.day === d)} shade={shade} />)}
    </div>
    <div className="a-kpi-foot" style={{ marginTop: 8 }}>Fewer <span className="a-swatch" style={{ background: shade(0) }} /><span className="a-swatch" style={{ background: shade(max / 3) }} /><span className="a-swatch" style={{ background: shade((2 * max) / 3) }} /><span className="a-swatch" style={{ background: shade(max) }} /> More</div>
  </div>;
}
function HeatRow({ day, cells, shade }: { day: string; cells: { hour: number; events: number }[]; shade: (n: number) => string }) {
  return <><span style={{ alignSelf: "center" }}>{day}</span>{Array.from({ length: 24 }, (_, h) => { const n = cells.find(c => c.hour === h)?.events ?? 0;
    return <span key={h} className="a-heat-cell" style={{ background: shade(n) }} title={`${day} ${String(h).padStart(2, "0")}:00 — ${number(n)} events`} />; })}</>;
}

/** Funnel with explicit segments: conversion is shown only between stages that are correlated. */
export function Funnel({ stages }: { stages: { stage: string; definition: string; value: number; conversionFromPrevious: number | null; segment: string }[] }) {
  return <div className="a-funnel">{stages.map((s, i) => {
    const segmentStart = stages.filter(x => x.segment === s.segment)[0];
    const width = segmentStart.value ? (s.value / segmentStart.value) * 100 : 0;
    const breaks = i > 0 && stages[i - 1].segment !== s.segment;
    return <div key={s.stage}>
      {breaks && <p className="a-funnel-break">Different unit below (guest identities, not browser sessions) — no conversion rate across this line.</p>}
      <div className="a-funnel-row">
        <span><strong>{s.stage}</strong><br /><span className="a-faint" style={{ fontSize: 12 }}>{s.definition}</span></span>
        <span className="a-funnel-bar" aria-hidden><span style={{ width: `${Math.max(s.value ? 1.5 : 0, width)}%`, background: s.segment === "sessions" ? "var(--series-2)" : "var(--series-1)" }} /></span>
        <span style={{ textAlign: "right" }}><strong>{number(s.value)}</strong><br /><span className="a-faint" style={{ fontSize: 12 }}>{s.conversionFromPrevious === null ? "—" : `${percent(s.conversionFromPrevious)} of previous`}</span></span>
      </div></div>;
  })}</div>;
}
