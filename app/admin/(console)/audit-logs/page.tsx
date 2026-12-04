"use client";
import { useState } from "react";
import { query, useAdminQuery, useDebounced } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Card, DataTable, Drawer, EmptyState, PageHeader, Pager, RefreshStamp, SearchInput, Select, StatusBadge } from "../../components/ui";
import { dateTime, label } from "../../lib/format";
import type { AuditEntry, Page } from "../../lib/types";

export default function AuditLogsPage() {
  const { timezone } = useAdmin();
  const [action, setAction] = useState(""), [result, setResult] = useState(""), [targetType, setTargetType] = useState(""), [q, setQ] = useState(""), [from, setFrom] = useState(""), [to, setTo] = useState("");
  const [sort, setSort] = useState("desc"), [page, setPage] = useState(0), [size, setSize] = useState(25), [open, setOpen] = useState<AuditEntry | null>(null);
  const search = useDebounced(q);
  const actions = useAdminQuery<string[]>("/audit-logs/actions");
  const logs = useAdminQuery<Page<AuditEntry>>(`/audit-logs${query({ action, result, targetType, q: search, from, to, tz: timezone, sort, page, size })}`);
  const reset = (f: () => void) => { f(); setPage(0); };
  return <>
    <PageHeader title="Audit logs" description="Append-only record of every administrative action and sign-in attempt. Entries cannot be edited or deleted; credentials and tokens are never recorded." actions={<RefreshStamp at={logs.updatedAt} onRefresh={logs.refresh} />} />
    <div className="a-filters">
      <SearchInput label="Search" value={q} onChange={v => reset(() => setQ(v))} placeholder="Action, target or reason" />
      <Select label="Action" value={action} onChange={v => reset(() => setAction(v))} options={[["", "All actions"], ...(actions.data ?? []).map(a => [a, label(a)] as [string, string])]} />
      <Select label="Target" value={targetType} onChange={v => reset(() => setTargetType(v))} options={[["", "Any"], ["ADMIN", "Admin account"], ["GAME", "Game"], ["ROOM", "Room"], ["PLAYER", "Player"], ["REPORT", "Report"], ["ANNOUNCEMENT", "Announcement"], ["EXPENSE", "Expense"], ["SETTINGS", "Settings"]]} />
      <Select label="Result" value={result} onChange={v => reset(() => setResult(v))} options={[["", "Any"], ["SUCCESS", "Success"], ["FAILURE", "Failure"], ["DENIED", "Denied"]]} />
      <label className="a-field"><span>From</span><input className="a-input" type="date" value={from} onChange={e => reset(() => setFrom(e.target.value))} /></label>
      <label className="a-field"><span>To</span><input className="a-input" type="date" value={to} min={from || undefined} onChange={e => reset(() => setTo(e.target.value))} /></label>
      <Select label="Order" value={sort} onChange={setSort} options={[["desc", "Newest first"], ["asc", "Oldest first"]]} />
    </div>
    <Async state={logs} rows={10} isEmpty={d => d.total === 0} empty={<EmptyState title="No audit entries match" />}>{d => <>
      <DataTable caption="Audit log" rowKey={e => e.id} rows={d.items} onRowClick={setOpen} columns={[
        { key: "time", header: "Time", render: e => dateTime(e.occurredAt, timezone, true) },
        { key: "action", header: "Action", render: e => label(e.action) },
        { key: "actor", header: "Actor", render: e => e.actor },
        { key: "target", header: "Target", render: e => e.targetType ? <>{label(e.targetType)} <span className="a-mono a-faint">{e.targetId}</span></> : "—" },
        { key: "result", header: "Result", render: e => <StatusBadge value={e.result} /> },
        { key: "reason", header: "Reason", wrap: true, render: e => e.reason ?? <span className="a-faint">—</span> },
      ]} />
      <Pager page={d.page} size={d.size} total={d.total} onPage={setPage} onSize={s => { setSize(s); setPage(0); }} />
    </>}</Async>
    <Drawer open={!!open} title="Audit entry" onClose={() => setOpen(null)}>{open && <>
      <Card><dl className="a-dl">
        <dt>Audit ID</dt><dd className="a-mono">{open.id}</dd><dt>Time</dt><dd>{dateTime(open.occurredAt, timezone, true)}</dd>
        <dt>Action</dt><dd>{label(open.action)} <span className="a-mono a-faint">{open.action}</span></dd><dt>Actor</dt><dd>{open.actor}</dd>
        <dt>Target</dt><dd>{open.targetType ?? "—"} <span className="a-mono">{open.targetId}</span></dd><dt>Result</dt><dd><StatusBadge value={open.result} /></dd>
        <dt>Reason</dt><dd>{open.reason ?? "—"}</dd><dt>Correlation ID</dt><dd className="a-mono">{open.correlationId ?? "—"}</dd>
      </dl></Card>
      <div className="a-grid two">
        <Card title="Previous values"><pre className="a-mono" style={{ margin: 0, whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>{open.previousValues ? JSON.stringify(open.previousValues, null, 2) : "—"}</pre></Card>
        <Card title="Updated values"><pre className="a-mono" style={{ margin: 0, whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>{open.updatedValues ? JSON.stringify(open.updatedValues, null, 2) : "—"}</pre></Card>
      </div>
    </>}</Drawer>
  </>;
}
