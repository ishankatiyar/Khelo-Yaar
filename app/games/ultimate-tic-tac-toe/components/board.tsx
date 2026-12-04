"use client";
import { useState } from "react";
import type { LastMove, Move } from "../lib/types";
import { DRAW, OPEN, WON_SEAT1 } from "../lib/types";

interface Props {
  cells?: number[][] | null; microStatus?: number[] | null; forcedBoard?: number | null; winningLine?: number[] | null;
  mySeat?: number; enabled?: boolean; pending?: Move | null; lastMove?: LastMove | null; onMove?: (move: Move) => void; preview?: boolean;
}
const symbol = (seat: number) => seat === 1 ? "×" : seat === 2 ? "+" : "";

export function Board({ cells, microStatus, forcedBoard = null, winningLine, mySeat = 1, enabled = false, pending, lastMove, onMove, preview = false }: Props) {
  const [previewTarget, setPreviewTarget] = useState<number | null>(null);
  const free = forcedBoard === null;
  return <div className={`ut-board ${preview ? "is-preview" : ""}`} role={preview ? "img" : "group"} aria-label={preview ? "Ultimate tic-tac-toe board preview" : "Ultimate tic-tac-toe board. Tab to a legal cell; Enter or Space plays it."}>
    {Array.from({ length: 9 }, (_, board) => {
      const status = microStatus?.[board] ?? OPEN;
      const closed = status !== OPEN;
      const isForced = forcedBoard === board;
      const legalBoard = enabled && !closed && (isForced || free);
      const inWinningLine = winningLine?.includes(board) ?? false;
      return <div key={board} className={`ut-micro status-${status} ${legalBoard ? "legal" : ""} ${isForced ? "forced" : free && !closed ? "free" : ""} ${inWinningLine ? "winning" : ""} ${previewTarget === board && !closed ? "preview-target" : ""}`}
          aria-label={preview ? undefined : `Board ${board + 1}${closed ? (status === DRAW ? ", drawn" : `, won by ${status === WON_SEAT1 ? "X" : "O"}`) : legalBoard ? ", your move" : ""}`}>
        {closed && <div className="ut-micro-overlay" aria-hidden="true"><span className={`seat-${status}`}>{status === DRAW ? "–" : symbol(status)}</span></div>}
        <div className="ut-cells">
          {Array.from({ length: 9 }, (_, cell) => {
            const owner = cells?.[board]?.[cell] ?? 0;
            const legal = legalBoard && owner === 0;
            const isPending = pending?.microBoard === board && pending?.cell === cell;
            const isLast = lastMove?.microBoard === board && lastMove?.cell === cell;
            const label = `Board ${board + 1}, cell ${cell + 1}${owner ? `, ${symbol(owner)}` : ""}`;
            return <button key={cell} type="button" className={`ut-cell seat-${owner || mySeat} ${owner ? "filled" : ""} ${isPending ? "pending" : ""} ${isLast ? "last" : ""}`}
                disabled={!legal} tabIndex={preview ? -1 : legal ? 0 : -1} aria-label={preview ? undefined : label}
                onMouseEnter={() => legal && setPreviewTarget(cell)} onMouseLeave={() => setPreviewTarget(null)}
                onFocus={() => legal && setPreviewTarget(cell)} onBlur={() => setPreviewTarget(null)}
                onClick={() => { if (legal) onMove?.({ microBoard: board, cell }); }}>
              {symbol(owner)}
            </button>;
          })}
        </div>
      </div>;
    })}
  </div>;
}
