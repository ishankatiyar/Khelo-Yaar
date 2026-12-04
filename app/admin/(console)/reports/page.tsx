"use client";
import { useEffect, useState } from "react";
import { Save } from "lucide-react";
import { adminFetch, AdminApiError, query, useAdminQuery, useDebounced } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Card, DataTable, Drawer, EmptyState, PageHeader, Pager, RefreshStamp, SearchInput, Select, StatusBadge } from "../../components/ui";
import { dateTime, GAMES, gameName, label, relative } from "../../lib/format";
import type { Page, Report } from "../../lib/types";

const TYPES = ["INCORRECT_QUESTION", "AMBIGUOUS_QUESTION", "OFFENSIVE_NAME", "ABUSIVE_BEHAVIOUR", "GAMEPLAY_BUG", "CONNECTION_PROBLEM", "UI_ISSUE", "GENERAL_FEEDBACK", "GAME_SUGGESTION"];

export default function ReportsPage() {
  const { timezone } = useAdmin();
  const [status, setStatus] = useState("OPEN"), [type, setType] = useState(""), [priority, setPriority] = useState(""), [game, setGame] = useState(""), [q, setQ] = useState("");
  const [sort, setSort] = useState("newest"), [page, setPage] = useState(0), [size, setSize] = useState(25), [open, setOpen] = useState<string | null>(null);
  useEffect(() => { const id = new URLSearchParams(window.location.search).get("id"); if (id) Promise.resolve().then(() => { setOpen(id); setStatus(""); }); }, []);
  const search = useDebounced(q);
  const counts = useAdminQuery<Record<string, number>>("/reports/summary", 60000);
  const reports = useAdminQuery<Page<Report>>(`/reports${query({ status, type, priority, game, q: search, sort, page, size, tz: timezone })}`, 60000);
  const reset = (f: () => void) => { f(); setPage(0); };
  return <>
    <PageHeader title="Reports & feedback" description="Player reports and feedback submitted from the games. Question reports link to read-only question details; questions are never edited here." actions={<RefreshStamp at={reports.updatedAt} onRefresh={() => { reports.refresh(); counts.refresh(); }} />} />
    <div className="a-segmented" style={{ marginBottom: 14 }} role="group" aria-label="Status">{[["", "All"], ["OPEN", "Open"], ["IN_PROGRESS", "In progress"], ["RESOLVED", "Resolved"], ["DISMISSED", "Dismissed"]].map(([k, l]) =>
      <button key={k} aria-pressed={status === k} onClick={() => reset(() => setStatus(k))}>{l}{k && counts.data ? ` (${counts.data[k] ?? 0})` : ""}</button>)}</div>
    <div className="a-filters">
      <SearchInput label="Search" value={q} onChange={v => reset(() => setQ(v))} placeholder="Text, room code, player name" />
      <Select label="Type" value={type} onChange={v => reset(() => setType(v))} options={[["", "All types"], ...TYPES.map(t => [t, label(t)] as [string, string])]} />
      <Select label="Priority" value={priority} onChange={v => reset(() => setPriority(v))} options={[["", "Any"], ["URGENT", "Urgent"], ["HIGH", "High"], ["NORMAL", "Normal"], ["LOW", "Low"]]} />
      <Select label="Game" value={game} onChange={v => reset(() => setGame(v))} options={[["", "All games"], ...Object.entries(GAMES).map(([k, g]) => [k, g.name] as [string, string])]} />
      <Select label="Sort" value={sort} onChange={setSort} options={[["newest", "Newest"], ["oldest", "Oldest"], ["priority", "Priority"]]} />
    </div>
    <Async state={reports} rows={8} isEmpty={d => d.total === 0} empty={<EmptyState title="No reports here">Nothing matches these filters.</EmptyState>}>{d => <>
      <DataTable caption="Reports" rowKey={r => r.id} rows={d.items} onRowClick={r => setOpen(r.id)} columns={[
        { key: "type", header: "Type", render: r => label(r.type) },
        { key: "desc", header: "Description", wrap: true, render: r => r.description.length > 120 ? r.description.slice(0, 120) + "…" : r.description },
        { key: "game", header: "Game", render: r => gameName(r.relatedGameType) },
        { key: "pri", header: "Priority", render: r => <StatusBadge value={r.priority} /> },
        { key: "status", header: "Status", render: r => <StatusBadge value={r.status} /> },
        { key: "created", header: "Received", render: r => <span title={dateTime(r.createdAt, timezone)}>{relative(r.createdAt)}</span> },
      ]} />
      <Pager page={d.page} size={d.size} total={d.total} onPage={setPage} onSize={s => { setSize(s); setPage(0); }} />
    </>}</Async>
    <Drawer open={!!open} title="Report" onClose={() => setOpen(null)}>{open && <ReportDetail id={open} onChanged={() => { reports.refresh(); counts.refresh(); }} />}</Drawer>
  </>;
}

function ReportDetail({ id, onChanged }: { id: string; onChanged: () => void }) {
  const { timezone, toast } = useAdmin();
  const r = useAdminQuery<Report>(`/reports/${id}`);
  return <Async state={r} rows={8}>{d => <ReportEditor key={d.updatedAt} report={d} timezone={timezone} onSaved={() => { r.refresh(); onChanged(); toast("Report updated."); }} />}</Async>;
}

function ReportEditor({ report: d, timezone, onSaved }: { report: Report; timezone: string; onSaved: () => void }) {
  const { toast } = useAdmin();
  const [status, setStatus] = useState(d.status), [priority, setPriority] = useState(d.priority), [notes, setNotes] = useState(d.adminNotes ?? ""), [busy, setBusy] = useState(false);
  const dirty = status !== d.status || priority !== d.priority || notes !== (d.adminNotes ?? "");
  async function save() {
    setBusy(true);
    try { await adminFetch(`/reports/${d.id}`, { method: "PATCH", body: { status, priority, adminNotes: notes } }); onSaved(); }
    catch (e) { toast((e as AdminApiError).message, "bad"); } finally { setBusy(false); }
  }
  return <>
    <Card title={label(d.type)} description={`Received ${dateTime(d.createdAt, timezone)}`}>
      <p style={{ whiteSpace: "pre-wrap", marginTop: 0 }}>{d.description}</p>
      <dl className="a-dl">
        <dt>Report ID</dt><dd className="a-mono">{d.id}</dd>
        <dt>Game</dt><dd>{gameName(d.relatedGameType)}</dd>
        <dt>Room</dt><dd>{d.relatedRoomCode ? <a href={`/admin/rooms`} className="a-mono">{d.relatedRoomCode}</a> : "—"}</dd>
        <dt>Match</dt><dd>{d.relatedMatchId ? <a href={`/admin/matches`} className="a-mono">{d.relatedMatchId}</a> : "—"}</dd>
        <dt>Reported player</dt><dd>{d.relatedPlayerName ?? "—"}{d.relatedGuestId && <> · <a className="a-mono" href={`/admin/players?guest=${d.relatedGuestId}`}>{d.relatedGuestId.slice(0, 8)}…</a></>}</dd>
        <dt>Question</dt><dd>{d.relatedQuestionId ? <><span className="a-mono">{d.relatedQuestionId}</span> <span className="a-faint">(see Games → Question stats → Most reported)</span></> : "—"}</dd>
        <dt>Reporter</dt><dd>{d.reporterGuestId ? <a className="a-mono" href={`/admin/players?guest=${d.reporterGuestId}`}>{d.reporterGuestId.slice(0, 8)}…</a> : "Anonymous"}</dd>
        {d.resolvedAt && <><dt>Closed</dt><dd>{dateTime(d.resolvedAt, timezone)}</dd></>}
      </dl>
    </Card>
    <Card title="Triage">
      <div className="a-grid two">
        <Select label="Status" value={status} onChange={setStatus} options={[["OPEN", "Open"], ["IN_PROGRESS", "In progress"], ["RESOLVED", "Resolved"], ["DISMISSED", "Dismissed"]]} />
        <Select label="Priority" value={priority} onChange={setPriority} options={[["LOW", "Low"], ["NORMAL", "Normal"], ["HIGH", "High"], ["URGENT", "Urgent"]]} />
      </div>
      <label className="a-field" style={{ marginTop: 12 }}><span>Internal notes (never shown to players)</span><textarea className="a-textarea" maxLength={4000} value={notes} onChange={e => setNotes(e.target.value)} /></label>
      <div className="a-toolbar" style={{ marginTop: 12 }}><button className="a-btn primary" disabled={!dirty || busy} onClick={save}><Save size={15} />Save</button></div>
    </Card>
  </>;
}
