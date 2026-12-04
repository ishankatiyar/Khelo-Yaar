"use client";
import { useState, type FormEvent } from "react";
import { Archive, Eye, Pencil, Plus } from "lucide-react";
import { adminFetch, AdminApiError, query, useAdminQuery } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Card, DataTable, EmptyState, PageHeader, Pager, RefreshStamp, Select, StatusBadge } from "../../components/ui";
import { dateTime, GAMES, gameName, label } from "../../lib/format";
import type { Page } from "../../lib/types";

type Announcement = { id: string; title: string; message: string; type: string; priority: string; targetGame: string | null; startsAt: string; expiresAt: string | null; active: boolean; archivedAt: string | null; state: string };

/** datetime-local works in the browser's local time; values are converted to UTC instants before sending. */
const toLocalInput = (iso: string | null) => { if (!iso) return ""; const d = new Date(iso); return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16); };

export default function AnnouncementsPage() {
  const { timezone, confirm, toast } = useAdmin();
  const [state, setState] = useState(""), [page, setPage] = useState(0), [editing, setEditing] = useState<Announcement | "new" | null>(null);
  const list = useAdminQuery<Page<Announcement>>(`/announcements${query({ state, page, size: 20 })}`);
  async function toggle(a: Announcement) {
    try { await adminFetch(`/announcements/${a.id}`, { method: "PATCH", body: { active: !a.active } }); toast(a.active ? "Deactivated." : "Activated."); list.refresh(); }
    catch (e) { toast((e as AdminApiError).message, "bad"); }
  }
  async function archive(a: Announcement) {
    if (await confirm({ title: "Archive this announcement?", description: "It disappears from the public site and can no longer be edited.", confirmLabel: "Archive" }) === null) return;
    try { await adminFetch(`/announcements/${a.id}/archive`, { method: "POST" }); toast("Archived."); list.refresh(); } catch (e) { toast((e as AdminApiError).message, "bad"); }
  }
  return <>
    <PageHeader title="Announcements" description="Banners shown on the public site. Content is plain text only — no HTML, links or scripts are interpreted." actions={<><RefreshStamp at={list.updatedAt} onRefresh={list.refresh} /><button className="a-btn primary" onClick={() => setEditing("new")}><Plus size={15} />New announcement</button></>} />
    {editing && <AnnouncementForm value={editing === "new" ? null : editing} onDone={() => { setEditing(null); list.refresh(); }} onCancel={() => setEditing(null)} />}
    <div className="a-segmented" style={{ margin: "8px 0 14px" }} role="group" aria-label="Filter">{[["", "All current"], ["LIVE", "Live"], ["SCHEDULED", "Scheduled"], ["INACTIVE", "Inactive"], ["EXPIRED", "Expired"], ["ARCHIVED", "Archived"]].map(([k, l]) =>
      <button key={k} aria-pressed={state === k} onClick={() => { setState(k); setPage(0); }}>{l}</button>)}</div>
    <Async state={list} rows={6} isEmpty={d => d.total === 0} empty={<EmptyState title="No announcements">Create one to show a banner across the site or on one game.</EmptyState>}>{d => <>
      <DataTable caption="Announcements" rowKey={a => a.id} rows={d.items} columns={[
        { key: "title", header: "Title", wrap: true, render: a => <><strong>{a.title}</strong><br /><span className="a-faint" style={{ fontSize: 12 }}>{a.message.length > 90 ? a.message.slice(0, 90) + "…" : a.message}</span></> },
        { key: "state", header: "State", render: a => <StatusBadge value={a.state} /> },
        { key: "type", header: "Type", render: a => label(a.type) }, { key: "pri", header: "Priority", render: a => <StatusBadge value={a.priority} /> },
        { key: "target", header: "Shown on", render: a => a.targetGame ? gameName(a.targetGame) : "Whole platform" },
        { key: "when", header: "Window", render: a => <>{dateTime(a.startsAt, timezone)}<br /><span className="a-faint">→ {a.expiresAt ? dateTime(a.expiresAt, timezone) : "no expiry"}</span></> },
        { key: "x", header: <span className="a-sr">Actions</span>, render: a => a.archivedAt ? null : <span className="a-toolbar">
          <button className="a-btn small ghost" onClick={() => setEditing(a)}><Pencil size={14} />Edit</button>
          <button className="a-btn small ghost" onClick={() => toggle(a)}><Eye size={14} />{a.active ? "Deactivate" : "Activate"}</button>
          <button className="a-btn small ghost" onClick={() => archive(a)}><Archive size={14} />Archive</button></span> },
      ]} />
      <Pager page={d.page} size={d.size} total={d.total} onPage={setPage} />
    </>}</Async>
  </>;
}

function AnnouncementForm({ value, onDone, onCancel }: { value: Announcement | null; onDone: () => void; onCancel: () => void }) {
  const { toast } = useAdmin();
  const [title, setTitle] = useState(value?.title ?? ""), [message, setMessage] = useState(value?.message ?? ""), [type, setType] = useState(value?.type ?? "GENERAL"), [priority, setPriority] = useState(value?.priority ?? "NORMAL");
  const [target, setTarget] = useState(value?.targetGame ?? ""), [starts, setStarts] = useState(toLocalInput(value?.startsAt ?? null)), [expires, setExpires] = useState(toLocalInput(value?.expiresAt ?? null)), [active, setActive] = useState(value?.active ?? true);
  const [busy, setBusy] = useState(false);
  async function submit(e: FormEvent) {
    e.preventDefault(); setBusy(true);
    const body = { title, message, type, priority, targetGame: target, active, startsAt: starts ? new Date(starts).toISOString() : undefined, expiresAt: expires ? new Date(expires).toISOString() : undefined, clearExpiry: !!value?.expiresAt && !expires };
    try { await adminFetch(value ? `/announcements/${value.id}` : "/announcements", { method: value ? "PATCH" : "POST", body }); toast(value ? "Announcement updated." : starts && new Date(starts) > new Date() ? "Announcement scheduled." : "Announcement published."); onDone(); }
    catch (err) { toast((err as AdminApiError).message, "bad"); } finally { setBusy(false); }
  }
  return <Card title={value ? "Edit announcement" : "New announcement"} className="a-section">
    <form onSubmit={submit} className="a-grid" style={{ gap: 12 }}>
      <label className="a-field"><span>Title</span><input className="a-input" required maxLength={120} value={title} onChange={e => setTitle(e.target.value)} /></label>
      <label className="a-field"><span>Message ({message.length}/1000)</span><textarea className="a-textarea" required maxLength={1000} value={message} onChange={e => setMessage(e.target.value)} /></label>
      <div className="a-grid three">
        <Select label="Type" value={type} onChange={setType} options={[["GENERAL", "General"], ["NEW_GAME", "New game"], ["MAINTENANCE", "Maintenance notice"], ["SERVICE_UPDATE", "Service update"]]} />
        <Select label="Priority" value={priority} onChange={setPriority} options={[["LOW", "Low"], ["NORMAL", "Normal"], ["HIGH", "High"], ["CRITICAL", "Critical"]]} />
        <Select label="Shown on" value={target} onChange={setTarget} options={[["", "Whole platform"], ...Object.entries(GAMES).map(([k, g]) => [k, `${g.name} only`] as [string, string])]} />
        <label className="a-field"><span>Starts (your local time; blank = now)</span><input className="a-input" type="datetime-local" value={starts} onChange={e => setStarts(e.target.value)} /></label>
        <label className="a-field"><span>Expires (blank = no expiry)</span><input className="a-input" type="datetime-local" value={expires} min={starts || undefined} onChange={e => setExpires(e.target.value)} /></label>
        <label className="a-check" style={{ alignSelf: "end", paddingBottom: 8 }}><input type="checkbox" checked={active} onChange={e => setActive(e.target.checked)} />Active</label>
      </div>
      <div className="a-toolbar"><button className="a-btn primary" disabled={busy || !title.trim() || !message.trim()}>{value ? "Save" : "Publish"}</button><button type="button" className="a-btn ghost" onClick={onCancel}>Cancel</button></div>
    </form>
  </Card>;
}
