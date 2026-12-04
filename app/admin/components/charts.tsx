"use client";
import { Area, AreaChart, CartesianGrid, Cell, Line, LineChart, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { number, shortDate } from "../lib/format";

/** Recharts-backed charts, loaded lazily (see lazy-charts.tsx) so they never weigh on pages without charts. */
export type Series = { key: string; label: string; color: string };
type Row = Record<string, string | number | null>;

const axis = { stroke: "#7d7894", fontSize: 11, tickLine: false, axisLine: false } as const;

function ChartTooltip({ active, payload, label, series, labelFormat }: { active?: boolean; payload?: { dataKey: string; value: number | null }[]; label?: string; series: Series[]; labelFormat?: (l: string) => string }) {
  if (!active || !payload?.length) return null;
  return <div className="a-chart-tooltip"><p>{labelFormat && label ? labelFormat(label) : label}</p>
    {series.map(s => { const p = payload.find(x => x.dataKey === s.key); return <div key={s.key}><span className="a-swatch" style={{ background: s.color }} />{s.label}: <strong>{p?.value === null || p?.value === undefined ? "not measured" : number(p.value, 2)}</strong></div>; })}
  </div>;
}

export function TrendChart({ data, series, kind = "line", height = 240, xKey = "date" }: { data: Row[]; series: Series[]; kind?: "line" | "area"; height?: number; xKey?: string }) {
  const fmt = xKey === "date" ? (v: string) => shortDate(v) : (v: string) => v;
  const common = { data, margin: { top: 8, right: 12, bottom: 0, left: -12 } };
  const grid = <CartesianGrid stroke="#2c2740" vertical={false} />;
  const x = <XAxis dataKey={xKey} {...axis} tickFormatter={fmt} minTickGap={18} />;
  const y = <YAxis {...axis} allowDecimals={false} width={44} />;
  const tip = <Tooltip cursor={{ stroke: "#a7a3bd", strokeDasharray: "3 3" }} content={(p) => <ChartTooltip {...(p as object)} series={series} labelFormat={fmt} />} />;
  return <div className="a-chart" style={{ height }}>
    <ResponsiveContainer width="100%" height="100%">
      {kind === "area"
        ? <AreaChart {...common}>{grid}{x}{y}{tip}{series.map(s => <Area key={s.key} type="monotone" dataKey={s.key} name={s.label} stroke={s.color} strokeWidth={2} fill={s.color} fillOpacity={0.14} connectNulls={false} isAnimationActive={false} activeDot={{ r: 4, stroke: "#1d1930", strokeWidth: 2 }} />)}</AreaChart>
        : <LineChart {...common}>{grid}{x}{y}{tip}{series.map(s => <Line key={s.key} type="monotone" dataKey={s.key} name={s.label} stroke={s.color} strokeWidth={2} dot={data.length <= 14 ? { r: 3, strokeWidth: 0, fill: s.color } : false} connectNulls={false} isAnimationActive={false} activeDot={{ r: 5, stroke: "#1d1930", strokeWidth: 2 }} />)}</LineChart>}
    </ResponsiveContainer>
  </div>;
}

export function Donut({ data, colors, height = 200 }: { data: { label: string; value: number }[]; colors: string[]; height?: number }) {
  const total = data.reduce((s, d) => s + d.value, 0);
  return <div style={{ display: "flex", gap: 16, alignItems: "center", flexWrap: "wrap" }}>
    <div style={{ width: height, height }}>
      <ResponsiveContainer width="100%" height="100%">
        <PieChart>
          <Pie data={data} dataKey="value" nameKey="label" innerRadius="62%" outerRadius="92%" paddingAngle={data.length > 1 ? 2 : 0} stroke="#1d1930" strokeWidth={2} isAnimationActive={false}>
            {data.map((d, i) => <Cell key={d.label} fill={colors[i] ?? "#7d7894"} />)}
          </Pie>
          <Tooltip content={({ active, payload }) => active && payload?.length ? <div className="a-chart-tooltip"><div><strong>{String(payload[0].name)}</strong>: {number(payload[0].value as number)} ({total ? ((Number(payload[0].value) / total) * 100).toFixed(1) : 0}%)</div></div> : null} />
        </PieChart>
      </ResponsiveContainer>
    </div>
    <ul className="a-list" style={{ flex: 1, minWidth: 160 }}>
      {data.map((d, i) => <li key={d.label}><span style={{ display: "inline-flex", gap: 8, alignItems: "center" }}><span className="a-swatch" style={{ background: colors[i] ?? "#7d7894" }} />{d.label}</span>
        <span>{number(d.value)} <span className="a-faint">({total ? ((d.value / total) * 100).toFixed(1) : 0}%)</span></span></li>)}
    </ul>
  </div>;
}
