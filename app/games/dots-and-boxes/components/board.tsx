"use client";
import type { Edge, LastMove, Player } from "../lib/types";

interface Props { rows: number; columns: number; horizontal?: number[][] | null; vertical?: number[][] | null; owners?: number[][] | null; players?: Player[]; activeSeat?: number; enabled?: boolean; pending?: Edge | null; lastMove?: LastMove | null; onMove?: (edge: Edge) => void; preview?: boolean }
const symbol = (seat: number) => seat === 1 ? "×" : "+";
export function Board({ rows, columns, horizontal, vertical, owners, players = [], activeSeat = 1, enabled = false, pending, lastMove, onMove, preview = false }: Props) {
  const width = (columns - 1) * 48 + 40, height = (rows - 1) * 48 + 40;
  function edge(orientation: Edge["orientation"], row: number, column: number) {
    const h = orientation === "HORIZONTAL", owner = (h ? horizontal : vertical)?.[row]?.[column] || 0;
    const x = 20 + column * 48, y = 20 + row * 48;
    const selected = pending?.orientation === orientation && pending.row === row && pending.column === column;
    const last = lastMove?.orientation === orientation && lastMove.row === row && lastMove.column === column;
    const available = enabled && !owner;
    const label = `${h ? "Horizontal" : "Vertical"} edge row ${row + 1} column ${column + 1}${owner ? `, claimed by player ${owner}` : ""}`;
    return <g key={`${orientation}-${row}-${column}`} className={`db-edge seat-${owner || activeSeat} ${owner ? "claimed" : "unclaimed"} ${available ? "available" : ""} ${selected ? "pending" : ""} ${last ? "last" : ""}`} role={preview ? undefined : "button"} aria-label={preview ? undefined : label} aria-disabled={!available} tabIndex={available ? 0 : -1} data-edge={`${h ? "H" : "V"}-${row}-${column}`} onClick={() => { if (available) onMove?.({ orientation, row, column }); }} onKeyDown={event => { if (available && ["Enter", " "].includes(event.key)) { event.preventDefault(); onMove?.({ orientation, row, column }); } }}>
      <rect className="db-edge-hit" x={h ? x + 8 : x - 15} y={h ? y - 15 : y + 8} width={h ? 32 : 30} height={h ? 30 : 32} rx={4}/>
      <line className="db-edge-line" x1={x} y1={y} x2={x + (h ? 48 : 0)} y2={y + (h ? 0 : 48)}/>
    </g>;
  }
  return <svg className={`db-board ${preview ? "is-preview" : ""}`} viewBox={`0 0 ${width} ${height}`} role={preview ? "img" : "group"} aria-label={preview ? `${rows} by ${columns} dots board preview` : "Dots and Boxes board. Tab to an available edge; Enter or Space draws a line."}>
    {Array.from({ length: rows - 1 }, (_, r) => Array.from({ length: columns - 1 }, (_, c) => {
      const owner = owners?.[r]?.[c] || 0; if (!owner) return null;
      const p = players.find(p => p.seat === owner);
      return <g key={`box-${r}-${c}`} className={`db-box seat-${owner}`} aria-label={`Box row ${r + 1} column ${c + 1}: ${p?.name || `player ${owner}`}`}><rect x={24 + c * 48} y={24 + r * 48} width={40} height={40}/><text x={44 + c * 48} y={49 + r * 48} textAnchor="middle">{symbol(owner)}</text></g>;
    }))}
    {Array.from({ length: rows }, (_, r) => Array.from({ length: columns - 1 }, (_, c) => edge("HORIZONTAL", r, c)))}
    {Array.from({ length: rows - 1 }, (_, r) => Array.from({ length: columns }, (_, c) => edge("VERTICAL", r, c)))}
    <g className="db-dots" aria-hidden="true">{Array.from({ length: rows }, (_, r) => Array.from({ length: columns }, (_, c) => <circle key={`${r}-${c}`} cx={20 + c * 48} cy={20 + r * 48} r={4.5}/>))}</g>
  </svg>;
}
