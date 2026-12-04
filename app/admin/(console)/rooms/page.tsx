"use client";
import { useState } from "react";
import { Ban, DoorClosed, UserMinus } from "lucide-react";
import { adminFetch, AdminApiError, query, useAdminQuery, useDebounced } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Badge, Card, DataTable, Drawer, EmptyState, PageHeader, Pager, RefreshStamp, SearchInput, Select, StatusBadge } from "../../components/ui";
import { dateTime, duration, GAMES, gameName, relative } from "../../lib/format";
import type { Page, RoomSummary } from "../../lib/types";

type PlayerSummary = { playerId: string; guestId: string | null; name: string; avatar: string; host: boolean; connected: boolean; ready: boolean; left: boolean; connections: number; joinedAt: string; disconnectedAt: string | null; reconnectDeadline: string | null };
type RoomDetail = { room: RoomSummary; players: PlayerSummary[]; settings: Record<string, unknown> | null };

export default function RoomsPage() {
  const { timezone } = useAdmin();
  const [q, setQ] = useState(""), [game, setGame] = useState(""), [phase, setPhase] = useState(""), [minPlayers, setMinPlayers] = useState(""), [sort, setSort] = useState("created_desc");
  const [page, setPage] = useState(0), [size, setSize] = useState(25), [open, setOpen] = useState<string | null>(null);
  const search = useDebounced(q);
  const rooms = useAdminQuery<Page<RoomSummary>>(`/rooms${query({ q: search, game, phase, minPlayers, sort, page, size })}`, 8000);
  const reset = (f: () => void) => { f(); setPage(0); };
  return <>
    <PageHeader title="Live rooms" description="Rooms currently held by the room service across every game. Monitoring is read-only and never exposes session tokens or unrevealed answers." actions={<RefreshStamp at={rooms.updatedAt} onRefresh={rooms.refresh} live="8s" />} />
    <div className="a-filters">
      <SearchInput label="Room code" value={q} onChange={v => reset(() => setQ(v.toUpperCase()))} placeholder="AB23CD" />
      <Select label="Game" value={game} onChange={v => reset(() => setGame(v))} options={[["", "All games"], ...Object.entries(GAMES).map(([k, g]) => [k, g.name] as [string, string])]} />
      <Select label="Status" value={phase} onChange={v => reset(() => setPhase(v))} options={[["", "Any"], ["LOBBY", "Lobby"], ["PLAYING", "Playing"], ["FINISHED", "Finished"]]} />
      <Select label="Players" value={minPlayers} onChange={v => reset(() => setMinPlayers(v))} options={[["", "Any"], ["2", "2 or more"], ["4", "4 or more"], ["8", "8 or more"]]} />
      <Select label="Sort" value={sort} onChange={setSort} options={[["created_desc", "Newest first"], ["created_asc", "Oldest first"], ["activity_desc", "Most recent activity"], ["activity_asc", "Least recent activity"], ["players_desc", "Most players"]]} />
    </div>
    <Async state={rooms} rows={8} isEmpty={d => d.total === 0} empty={<EmptyState title="No rooms match">Rooms appear here while players are in them; empty and idle rooms expire automatically.</EmptyState>}>{d => <>
      <DataTable caption="Live rooms" rowKey={r => r.roomCode} rows={d.items} onRowClick={r => setOpen(r.roomCode)} columns={[
        { key: "code", header: "Room", render: r => <span className="a-mono">{r.roomCode}</span> },
        { key: "game", header: "Game", render: r => <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}><span className="a-swatch" style={{ background: GAMES[r.gameType]?.color }} />{r.gameName}</span> },
        { key: "host", header: "Host", render: r => r.hostName ?? <span className="a-faint">—</span> },
        { key: "connected", header: "Connected", numeric: true, render: r => r.connectedPlayers },
        { key: "members", header: "Members", numeric: true, render: r => `${r.members} / ${r.capacity}` },
        { key: "status", header: "Status", render: r => <><StatusBadge value={r.phase} /> <span className="a-faint" style={{ fontSize: 12 }}>{r.status.toLowerCase().replace(/_/g, " ")}</span></> },
        { key: "created", header: "Created", render: r => dateTime(r.createdAt, timezone) },
        { key: "activity", header: "Last activity", render: r => relative(r.lastActivity) },
        { key: "duration", header: "Match time", numeric: true, render: r => r.matchDurationSeconds === null ? "—" : duration(r.matchDurationSeconds) },
      ]} />
      <Pager page={d.page} size={d.size} total={d.total} onPage={setPage} onSize={s => { setSize(s); setPage(0); }} />
    </>}</Async>
    <Drawer open={!!open} title={open ? `Room ${open}` : ""} onClose={() => setOpen(null)}>{open && <RoomDrawer code={open} onGone={() => { setOpen(null); rooms.refresh(); }} />}</Drawer>
  </>;
}

function RoomDrawer({ code, onGone }: { code: string; onGone: () => void }) {
  const { timezone, confirm, toast } = useAdmin();
  const detail = useAdminQuery<RoomDetail>(`/rooms/${code}`, 5000);
  const [busy, setBusy] = useState(false);
  async function act(path: string, options: { title: string; description: string; label: string; ack?: string }, after?: () => void) {
    const reason = await confirm({ title: options.title, description: options.description, confirmLabel: options.label, danger: true, requireReason: true, acknowledgement: options.ack });
    if (reason === null) return;
    setBusy(true);
    try { await adminFetch(path, { method: "POST", body: { reason } }); toast("Done. The action was recorded in the audit log."); if (after) after(); else detail.refresh(); }
    catch (e) { toast((e as AdminApiError).message, "bad"); detail.refresh(); }
    finally { setBusy(false); }
  }
  if (detail.error?.status === 404) return <EmptyState title="This room no longer exists">It expired or was closed. <button className="a-link" onClick={onGone}>Back to the list</button></EmptyState>;
  return <Async state={detail} rows={8}>{d => { const r = d.room; const dots = r.gameType === "DOTS_AND_BOXES"; return <>
    <div className="a-toolbar">
      <StatusBadge value={r.phase} />{r.matchId && <Badge tone="info">Match running {r.matchDurationSeconds !== null ? duration(r.matchDurationSeconds) : ""}</Badge>}
      <span className="a-spacer" style={{ flex: 1 }} />
      {r.phase === "PLAYING" && <button className="a-btn small danger" disabled={busy} onClick={() => act(`/rooms/${code}/cancel-match`, { title: "Cancel the running match?", description: `The match is stopped and recorded as cancelled with no winner. Players stay in the room and the host can start again.`, label: "Cancel match" })}><Ban size={14} />Cancel match</button>}
      <button className="a-btn small danger" disabled={busy} onClick={() => act(`/rooms/${code}/close`, { title: `Close room ${code}?`, description: "All timers stop, any running match is recorded as cancelled, every player is notified and their room credentials are revoked. Match history is kept.", label: "Close room", ack: "I understand every player will be disconnected from this room." }, onGone)}><DoorClosed size={14} />Close room</button>
    </div>
    <Card title="Room">
      <dl className="a-dl">
        <dt>Room code</dt><dd className="a-mono">{r.roomCode}</dd><dt>Room ID</dt><dd className="a-mono">{r.roomId}</dd>
        <dt>Game</dt><dd>{gameName(r.gameType)}</dd><dt>State</dt><dd>{r.status.toLowerCase().replace(/_/g, " ")}</dd>
        <dt>Host</dt><dd>{r.hostName ?? "—"}</dd><dt>Players</dt><dd>{r.connectedPlayers} connected · {r.members} members · capacity {r.capacity}</dd>
        <dt>Progress</dt><dd>{r.progress ?? "Not started"}</dd><dt>Match ID</dt><dd className="a-mono">{r.matchId ?? "—"}</dd>
        <dt>Created</dt><dd>{dateTime(r.createdAt, timezone, true)}</dd><dt>Last activity</dt><dd>{dateTime(r.lastActivity, timezone, true)} ({relative(r.lastActivity)})</dd>
      </dl>
    </Card>
    <Card title="Players" description={dots && r.phase === "PLAYING" ? "Removing a player mid-match counts as a forfeit to the opponent." : r.phase === "PLAYING" ? "Removing a player mid-match records them as having left; the match continues." : undefined}>
      <DataTable caption="Players in room" rowKey={p => p.playerId} rows={d.players} columns={[
        { key: "name", header: "Player", render: p => <>{p.name}{p.host && <> <Badge tone="accent">Host</Badge></>}</> },
        { key: "conn", header: "Connection", render: p => p.left ? <Badge>Left</Badge> : p.connected ? <Badge tone="ok">Online ×{p.connections}</Badge> : <Badge tone="warn">Disconnected</Badge> },
        { key: "ready", header: "Ready", render: p => p.ready ? "Yes" : "No" },
        { key: "reconnect", header: "Reconnect window", render: p => p.reconnectDeadline ? `until ${dateTime(p.reconnectDeadline, timezone, true)}` : "—" },
        { key: "guest", header: "Guest ID", render: p => p.guestId ? <a className="a-mono" href={`/admin/players?guest=${p.guestId}`}>{p.guestId.slice(0, 8)}…</a> : <span className="a-faint">unlinked</span> },
        { key: "act", header: <span className="a-sr">Actions</span>, render: p => p.left ? null : <button className="a-btn small danger" disabled={busy} onClick={() => act(`/rooms/${code}/players/${p.playerId}/remove`, { title: `Remove ${p.name}?`, description: "They are notified privately and cannot rejoin this room with the same guest identity.", label: "Remove player" })}><UserMinus size={14} />Remove</button> },
      ]} />
    </Card>
    <Card title="Settings"><pre className="a-mono" style={{ margin: 0, whiteSpace: "pre-wrap" }}>{d.settings ? JSON.stringify(d.settings, null, 2) : "—"}</pre></Card>
  </>; }}</Async>;
}
