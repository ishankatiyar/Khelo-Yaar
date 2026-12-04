"use client";
import { useEffect, useState } from "react";
import { ShieldBan, ShieldCheck } from "lucide-react";
import { adminFetch, AdminApiError, query, useAdminQuery, useDebounced } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Badge, Banner, Card, DataTable, Drawer, EmptyState, PageHeader, Pager, RefreshStamp, SearchInput, Select, StatusBadge } from "../../components/ui";
import { BarList } from "../../components/viz";
import { dateTime, gameName, label, number, relative } from "../../lib/format";
import type { Page, Report, RoomSummary } from "../../lib/types";

type PlayerRow = { guestId: string; displayName: string | null; avatar: string | null; firstSeen: string; lastActive: string; online: boolean; gamesPlayed: number; gamesCompleted: number; gamesWon: number; currentRoom: string | null; moderation: string; reportsReceived: number };
type Ban = { id: string; reason: string; createdAt: string; expiresAt: string | null; revokedAt: string | null; revokeReason: string | null };
type Detail = { profile: PlayerRow; identityExpiresAt: string; currentRooms: RoomSummary[]; matches: { matchId: string; gameType: string; roomCode: string; status: string; startedAt: string; displayName: string; score: number; rank: number; players: number }[];
  gamesByType: Record<string, number>; activity: { type: string; occurredAt: string; gameType: string | null; roomCode: string | null }[]; reports: Report[]; moderationHistory: Ban[] };

export default function PlayersPage() {
  const [q, setQ] = useState(""), [online, setOnline] = useState(""), [banned, setBanned] = useState(""), [active, setActive] = useState(""), [sort, setSort] = useState("last_seen");
  const [page, setPage] = useState(0), [size, setSize] = useState(25), [open, setOpen] = useState<string | null>(null);
  useEffect(() => { const g = new URLSearchParams(window.location.search).get("guest"); if (g) Promise.resolve().then(() => setOpen(g)); }, []);
  const search = useDebounced(q);
  const players = useAdminQuery<Page<PlayerRow>>(`/players${query({ q: search, online: online || undefined, banned: banned || undefined, activeWithinDays: active, sort, page, size })}`, 30000);
  const reset = (f: () => void) => { f(); setPage(0); };
  return <>
    <PageHeader title="Players" description="Anonymous guest identities. One person may hold several identities (devices, cleared browser data), so counts are identities, not people. Only a display name and avatar are stored." actions={<RefreshStamp at={players.updatedAt} onRefresh={players.refresh} />} />
    <div className="a-filters">
      <SearchInput label="Search" value={q} onChange={v => reset(() => setQ(v))} placeholder="Display name or guest ID" />
      <Select label="Online" value={online} onChange={v => reset(() => setOnline(v))} options={[["", "Everyone"], ["true", "Online now"]]} />
      <Select label="Moderation" value={banned} onChange={v => reset(() => setBanned(v))} options={[["", "Any"], ["true", "Banned"]]} />
      <Select label="Active within" value={active} onChange={v => reset(() => setActive(v))} options={[["", "Any time"], ["1", "24 hours"], ["7", "7 days"], ["30", "30 days"]]} />
      <Select label="Sort" value={sort} onChange={setSort} options={[["last_seen", "Last active"], ["first_seen", "Newest identities"], ["games", "Most games"], ["reports", "Most reported"]]} />
    </div>
    <Async state={players} rows={8} isEmpty={d => d.total === 0} empty={<EmptyState title="No players match">Guest identities are recorded when a browser first creates or joins a room.</EmptyState>}>{d => <>
      <DataTable caption="Players" rowKey={p => p.guestId} rows={d.items} onRowClick={p => setOpen(p.guestId)} columns={[
        { key: "name", header: "Player", render: p => <>{p.displayName ?? <span className="a-faint">No name yet</span>}</> },
        { key: "id", header: "Guest ID", render: p => <span className="a-mono">{p.guestId.slice(0, 8)}…</span> },
        { key: "online", header: "Status", render: p => p.online ? <Badge tone="ok">Online{p.currentRoom ? ` · ${p.currentRoom}` : ""}</Badge> : <span className="a-faint">Offline</span> },
        { key: "seen", header: "Last active", render: p => relative(p.lastActive) },
        { key: "first", header: "First seen", render: p => relative(p.firstSeen) },
        { key: "games", header: "Played", numeric: true, render: p => number(p.gamesPlayed) },
        { key: "done", header: "Completed", numeric: true, render: p => number(p.gamesCompleted) },
        { key: "won", header: "Won", numeric: true, render: p => number(p.gamesWon) },
        { key: "mod", header: "Moderation", render: p => <StatusBadge value={p.moderation} /> },
        { key: "rep", header: "Reports", numeric: true, render: p => p.reportsReceived ? <Badge tone="warn">{p.reportsReceived}</Badge> : "0" },
      ]} />
      <Pager page={d.page} size={d.size} total={d.total} onPage={setPage} onSize={s => { setSize(s); setPage(0); }} />
      <p className="a-note">“Won” counts first-place finishes in completed matches (shared first place included). Statistics cover matches recorded after identity linking was introduced.</p>
    </>}</Async>
    <Drawer open={!!open} title="Player" onClose={() => setOpen(null)}>{open && <PlayerDetail id={open} onChanged={players.refresh} />}</Drawer>
  </>;
}

function PlayerDetail({ id, onChanged }: { id: string; onChanged: () => void }) {
  const { timezone, confirm, toast } = useAdmin();
  const d = useAdminQuery<Detail>(`/players/${id}`);
  const [duration, setDuration] = useState("24h"), [custom, setCustom] = useState(""), [busy, setBusy] = useState(false);
  async function ban() {
    if (duration === "custom" && !custom) { toast("Choose a custom expiry first.", "bad"); return; }
    const reason = await confirm({ title: "Ban this guest identity?", description: "They cannot create, join, start or reconnect to rooms until the ban ends. Any current seat is removed now: lobby seats are freed, quiz matches record them as having left, and Dots & Boxes counts it as a forfeit. A guest identity can be replaced by clearing browser data, so bans deter rather than guarantee.", confirmLabel: "Ban player", danger: true, requireReason: true });
    if (reason === null) return;
    setBusy(true);
    try {
      const result = await adminFetch<{ removedFromRooms: string[] }>(`/players/${id}/ban`, { method: "POST", body: { duration, reason, ...(duration === "custom" ? { expiresAt: new Date(custom).toISOString() } : {}) } });
      toast(result.removedFromRooms.length ? `Banned and removed from ${result.removedFromRooms.join(", ")}.` : "Banned."); d.refresh(); onChanged();
    } catch (e) { toast((e as AdminApiError).message, "bad"); } finally { setBusy(false); }
  }
  async function unban() {
    const reason = await confirm({ title: "Remove the ban?", description: "The identity can play again immediately.", confirmLabel: "Unban", requireReason: true });
    if (reason === null) return;
    setBusy(true);
    try { await adminFetch(`/players/${id}/unban`, { method: "POST", body: { reason } }); toast("Ban removed."); d.refresh(); onChanged(); }
    catch (e) { toast((e as AdminApiError).message, "bad"); } finally { setBusy(false); }
  }
  if (d.error?.status === 404) return <EmptyState title="Unknown guest identity">This identity has no stored record (it may predate identity persistence or have expired).</EmptyState>;
  return <Async state={d} rows={10}>{p => { const pr = p.profile; const activeBan = p.moderationHistory.find(b => !b.revokedAt && (!b.expiresAt || new Date(b.expiresAt) > new Date())); return <>
    {activeBan && <Banner tone="bad" icon={<ShieldBan size={16} />}>Banned {activeBan.expiresAt ? `until ${dateTime(activeBan.expiresAt, timezone)}` : "indefinitely"} — {activeBan.reason}</Banner>}
    <Card title={pr.displayName ?? "Unnamed guest"} description="Guest identity — an anonymous browser credential, not a verified person.">
      <dl className="a-dl">
        <dt>Guest ID</dt><dd className="a-mono">{pr.guestId}</dd><dt>Avatar</dt><dd>{pr.avatar ?? "—"}</dd>
        <dt>First seen</dt><dd>{dateTime(pr.firstSeen, timezone)}</dd><dt>Last active</dt><dd>{dateTime(pr.lastActive, timezone)} ({relative(pr.lastActive)})</dd>
        <dt>Identity expires</dt><dd>{dateTime(p.identityExpiresAt, timezone)}</dd><dt>Online</dt><dd>{pr.online ? "Yes" : "No"}</dd>
        <dt>Games</dt><dd>{number(pr.gamesPlayed)} played · {number(pr.gamesCompleted)} completed · {number(pr.gamesWon)} won</dd>
        <dt>Reports received</dt><dd>{number(pr.reportsReceived)}</dd>
      </dl>
    </Card>
    <Card title="Moderation">
      {activeBan ? <button className="a-btn" disabled={busy} onClick={unban}><ShieldCheck size={15} />Remove ban</button>
        : <div className="a-toolbar" style={{ alignItems: "flex-end" }}>
          <Select label="Ban duration" value={duration} onChange={setDuration} options={[["15m", "15 minutes"], ["1h", "1 hour"], ["24h", "24 hours"], ["7d", "7 days"], ["custom", "Custom expiry"], ["indefinite", "Indefinite"]]} />
          {duration === "custom" && <label className="a-field"><span>Expires</span><input className="a-input" type="datetime-local" value={custom} onChange={e => setCustom(e.target.value)} /></label>}
          <button className="a-btn danger" disabled={busy} onClick={ban}><ShieldBan size={15} />Ban</button></div>}
      <h3 style={{ fontSize: 14, margin: "16px 0 8px" }}>History</h3>
      {p.moderationHistory.length ? <ul className="a-list">{p.moderationHistory.map(b => <li key={b.id}><span className="a-list-main" style={{ whiteSpace: "normal" }}>{b.reason}<br /><span className="a-faint" style={{ fontSize: 12 }}>{dateTime(b.createdAt, timezone)} → {b.expiresAt ? dateTime(b.expiresAt, timezone) : "indefinite"}{b.revokedAt ? ` · revoked ${dateTime(b.revokedAt, timezone)}${b.revokeReason ? ` (${b.revokeReason})` : ""}` : ""}</span></span></li>)}</ul>
        : <p className="a-faint" style={{ margin: 0 }}>No moderation history.</p>}
    </Card>
    {p.currentRooms.length > 0 && <Card title="Current rooms"><ul className="a-list">{p.currentRooms.map(r => <li key={r.roomCode}><span><span className="a-mono">{r.roomCode}</span> · {r.gameName}</span><StatusBadge value={r.phase} /></li>)}</ul></Card>}
    <Card title="Game preferences" description="From matches actually played.">{Object.keys(p.gamesByType).length ? <BarList items={Object.entries(p.gamesByType).map(([k, v]) => ({ label: k, value: v, color: "var(--series-1)" }))} /> : <EmptyState title="No recorded matches" />}</Card>
    <Card title="Match history">{p.matches.length ? <DataTable caption="Player match history" rowKey={m => m.matchId} rows={p.matches} columns={[
      { key: "g", header: "Game", render: m => gameName(m.gameType) }, { key: "r", header: "Room", render: m => <span className="a-mono">{m.roomCode}</span> },
      { key: "n", header: "As", render: m => m.displayName }, { key: "rank", header: "Rank", numeric: true, render: m => `${m.rank} / ${m.players}` },
      { key: "s", header: "Outcome", render: m => <StatusBadge value={m.status} /> }, { key: "t", header: "Started", render: m => dateTime(m.startedAt, timezone) }]} /> : <EmptyState title="No recorded matches" />}</Card>
    <Card title="Recent activity">{p.activity.length ? <ul className="a-list">{p.activity.slice(0, 30).map((a, i) => <li key={i}><span>{label(a.type)}{a.gameType ? ` · ${gameName(a.gameType)}` : ""}{a.roomCode ? ` · ${a.roomCode}` : ""}</span><span className="a-faint">{dateTime(a.occurredAt, timezone)}</span></li>)}</ul> : <EmptyState title="No recorded activity" />}</Card>
    <Card title="Reports">{p.reports.length ? <ul className="a-list">{p.reports.map(r => <li key={r.id}><a href={`/admin/reports?id=${r.id}`} className="a-list-main">{label(r.type)} — {r.description}</a><StatusBadge value={r.status} /></li>)}</ul> : <EmptyState title="No reports involve this identity" />}</Card>
  </>; }}</Async>;
}
