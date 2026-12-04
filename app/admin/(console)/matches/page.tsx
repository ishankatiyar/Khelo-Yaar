"use client";
import { useState } from "react";
import { query, useAdminQuery, useDebounced } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Badge, Card, DataTable, Drawer, EmptyState, PageHeader, Pager, RefreshStamp, SearchInput, Select, StatusBadge } from "../../components/ui";
import { dateTime, duration, GAMES, gameName, label, number } from "../../lib/format";
import type { MatchRow, Page } from "../../lib/types";

type Detail = {
  match: MatchRow; leaderboard: { playerId: string; guestId: string | null; displayName: string; score: number; rank: number; correctAnswers: number; questionsWon: number }[];
  rounds: { round: number; number: number; question: string | null; winner: string | null; points: number; openedAt: string | null; closedAt: string | null; attempts: number | null; correctAttempts: number | null }[];
  gameDetails: Record<string, unknown>; connectionEvents: { type: string; occurredAt: string; displayName: string }[]; connectionEventsRecorded: boolean;
};

export default function MatchesPage() {
  const { timezone } = useAdmin();
  const [q, setQ] = useState(""), [game, setGame] = useState(""), [status, setStatus] = useState(""), [from, setFrom] = useState(""), [to, setTo] = useState("");
  const [sort, setSort] = useState("started_desc"), [page, setPage] = useState(0), [size, setSize] = useState(25), [open, setOpen] = useState<string | null>(null);
  const search = useDebounced(q);
  const matches = useAdminQuery<Page<MatchRow>>(`/matches${query({ q: search, game, status, from, to, tz: timezone, sort, page, size })}`);
  const reset = (f: () => void) => { f(); setPage(0); };
  return <>
    <PageHeader title="Match history" description="Completed, cancelled and abandoned matches from the persisted result tables. Running matches are under Live rooms." actions={<RefreshStamp at={matches.updatedAt} onRefresh={matches.refresh} />} />
    <div className="a-filters">
      <SearchInput label="Search" value={q} onChange={v => reset(() => setQ(v))} placeholder="Room code, match ID or player" />
      <Select label="Game" value={game} onChange={v => reset(() => setGame(v))} options={[["", "All games"], ...Object.entries(GAMES).map(([k, g]) => [k, g.name] as [string, string])]} />
      <Select label="Outcome" value={status} onChange={v => reset(() => setStatus(v))} options={[["", "Any"], ["COMPLETED", "Completed"], ["CANCELLED", "Cancelled"], ["ABANDONED", "Abandoned"]]} />
      <label className="a-field"><span>Started from</span><input className="a-input" type="date" value={from} onChange={e => reset(() => setFrom(e.target.value))} /></label>
      <label className="a-field"><span>to</span><input className="a-input" type="date" value={to} min={from || undefined} onChange={e => reset(() => setTo(e.target.value))} /></label>
      <Select label="Sort" value={sort} onChange={setSort} options={[["started_desc", "Newest first"], ["started_asc", "Oldest first"], ["completed_desc", "Recently finished"], ["duration_desc", "Longest"]]} />
    </div>
    <Async state={matches} rows={8} isEmpty={d => d.total === 0} empty={<EmptyState title="No matches found">No persisted matches match these filters. History starts from the first completed game.</EmptyState>}>{d => <>
      <DataTable caption="Match history" rowKey={m => m.matchId} rows={d.items} onRowClick={m => setOpen(m.matchId)} columns={[
        { key: "id", header: "Match", render: m => <span className="a-mono">{m.matchId.slice(0, 8)}</span> },
        { key: "game", header: "Game", render: m => <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}><span className="a-swatch" style={{ background: GAMES[m.gameType]?.color }} />{gameName(m.gameType)}</span> },
        { key: "room", header: "Room", render: m => <span className="a-mono">{m.roomCode}</span> },
        { key: "players", header: "Players", numeric: true, render: m => m.participants },
        { key: "winners", header: "Winner(s)", render: m => m.winners.length ? m.winners.join(", ") : <span className="a-faint">—</span> },
        { key: "start", header: "Started", render: m => dateTime(m.startedAt, timezone) },
        { key: "end", header: "Finished", render: m => dateTime(m.completedAt, timezone) },
        { key: "dur", header: "Duration", numeric: true, render: m => duration(m.durationSeconds) },
        { key: "status", header: "Outcome", render: m => <StatusBadge value={m.status} /> },
        { key: "reason", header: "Reason", render: m => m.completionReason ? label(m.completionReason) : <span className="a-faint">Not recorded</span> },
      ]} />
      <Pager page={d.page} size={d.size} total={d.total} onPage={setPage} onSize={s => { setSize(s); setPage(0); }} />
    </>}</Async>
    <Drawer open={!!open} title="Match details" onClose={() => setOpen(null)}>{open && <MatchDetail id={open} />}</Drawer>
  </>;
}

function MatchDetail({ id }: { id: string }) {
  const { timezone } = useAdmin();
  const d = useAdminQuery<Detail>(`/matches/${id}`);
  return <Async state={d} rows={10}>{m => <>
    <Card title={`${gameName(m.match.gameType)} · room ${m.match.roomCode}`}>
      <dl className="a-dl">
        <dt>Match ID</dt><dd className="a-mono">{m.match.matchId}</dd><dt>Outcome</dt><dd><StatusBadge value={m.match.status} /> {m.match.completionReason && label(m.match.completionReason)}</dd>
        <dt>Started</dt><dd>{dateTime(m.match.startedAt, timezone, true)}</dd><dt>Finished</dt><dd>{dateTime(m.match.completedAt, timezone, true)}</dd>
        <dt>Duration</dt><dd>{duration(m.match.durationSeconds)}</dd>
        {Object.entries(m.gameDetails).filter(([k]) => k !== "settings").map(([k, v]) => <Pair key={k} k={label(k.replace(/([A-Z])/g, "_$1"))} v={k === "durationSeconds" ? duration(v as number) : String(v)} />)}
      </dl>
    </Card>
    <Card title="Final leaderboard">
      <DataTable caption="Final leaderboard" rowKey={p => p.playerId} rows={m.leaderboard} columns={[
        { key: "rank", header: "Rank", numeric: true, render: p => p.rank }, { key: "name", header: "Player", render: p => p.displayName },
        { key: "score", header: "Score", numeric: true, render: p => number(p.score) },
        ...(m.match.gameType !== "DOTS_AND_BOXES" ? [{ key: "won", header: "Questions won", numeric: true, render: (p: Detail["leaderboard"][number]) => number(p.questionsWon) }] : []),
        { key: "guest", header: "Guest", render: p => p.guestId ? <a className="a-mono" href={`/admin/players?guest=${p.guestId}`}>{p.guestId.slice(0, 8)}…</a> : <span className="a-faint">unlinked</span> },
      ]} />
    </Card>
    {m.match.gameType !== "DOTS_AND_BOXES" && <Card title="Round results">
      {m.rounds.length ? <DataTable caption="Round results" rowKey={r => `${r.round}-${r.number}-${r.openedAt}`} rows={m.rounds} columns={[
        { key: "round", header: "Round", render: r => r.round === 3 ? "Tie-break" : `R${r.round}` }, { key: "n", header: "#", numeric: true, render: r => r.number },
        { key: "q", header: "Question", wrap: true, render: r => r.question ?? <span className="a-faint">Not available</span> },
        { key: "w", header: "Won by", render: r => r.winner ?? <span className="a-faint">No one</span> },
        { key: "a", header: "Answers", numeric: true, render: r => r.attempts === null ? "—" : `${r.correctAttempts}/${r.attempts} correct` },
      ]} /> : <EmptyState title="No round data recorded for this match" />}
    </Card>}
    <Card title="Connection events" description="Disconnects, reconnects and departures during the match.">
      {!m.connectionEventsRecorded ? <EmptyState title="Not recorded">This match predates connection-event instrumentation.</EmptyState>
        : m.connectionEvents.length ? <ul className="a-list">{m.connectionEvents.map((e, i) => <li key={i}><span>{e.displayName} <Badge tone={e.type === "PLAYER_RECONNECTED" ? "ok" : "warn"}>{label(e.type.replace("PLAYER_", ""))}</Badge></span><span className="a-faint">{dateTime(e.occurredAt, timezone, true)}</span></li>)}</ul>
        : <EmptyState title="No disconnects">Every player stayed connected.</EmptyState>}
    </Card>
  </>}</Async>;
}
function Pair({ k, v }: { k: string; v: string }) { return <><dt>{k}</dt><dd>{v}</dd></>; }
