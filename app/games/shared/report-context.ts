"use client";
/**
 * The room screen a player is looking at, so a report can reference it. Published by the room hooks; read by the
 * feedback dialog. Contains only public room data (never tokens, never unrevealed answers).
 */
export type ReportContext = { gameType: string; roomCode: string; matchId: string | null; questionId: string | null; questionText: string | null; players: { id: string; name: string }[]; selfId: string | null };
let current: ReportContext | null = null;
export function setReportContext(context: ReportContext | null) { current = context; }
export function getReportContext() { return current; }
