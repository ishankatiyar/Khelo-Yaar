"use client";
import { useState, type FormEvent } from "react";
import { Pencil, Plus, Trash2 } from "lucide-react";
import Link from "next/link";
import { adminFetch, AdminApiError, query, useAdminQuery } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Badge, Banner, Card, DataTable, EmptyState, Kpi, PageHeader, Pager, RefreshStamp, Select } from "../../components/ui";
import { ChartFrame, dateColumn, TrendChart } from "../../components/viz";
import { label, money } from "../../lib/format";
import type { Page } from "../../lib/types";

type AdSense = { configured: boolean; note?: string; error?: string; currency?: string; today?: number; yesterday?: number; monthToDate?: number; monthImpressions?: number; monthPageViews?: number; pageRpm?: number | null; impressionRpm?: number | null; trend?: { date: string; earnings: number }[] };
type Revenue = { adsense: AdSense; expenses: { byCurrency: { currency: string; monthToDate: number; last12Months: number; allTime: number }[]; monthly: { month: string; currency: string; category: string; total: number }[] }; placements: unknown[]; placementsNote: string };
type Expense = { id: string; category: string; amount: number; currency: string; billingDate: string; description: string | null };
const CATEGORIES: [string, string][] = [["HOSTING", "Hosting (e.g. Railway)"], ["DATABASE", "Database hosting"], ["DOMAIN", "Domain registration"], ["MONITORING", "Monitoring"], ["INFRASTRUCTURE", "Other infrastructure"], ["OTHER", "Other"]];

export default function RevenuePage() {
  const { timezone } = useAdmin();
  const revenue = useAdminQuery<Revenue>(`/revenue${query({ tz: timezone })}`);
  const [page, setPage] = useState(0), [category, setCategory] = useState("");
  const expenses = useAdminQuery<Page<Expense>>(`/expenses${query({ page, size: 25, category })}`);
  const [editing, setEditing] = useState<Expense | "new" | null>(null);
  const refresh = () => { revenue.refresh(); expenses.refresh(); };
  return <>
    <PageHeader title="Revenue & ads" description="Advertising revenue from the official AdSense Management API (when configured) and operating expenses you record. Figures are never estimated by the dashboard." actions={<RefreshStamp at={revenue.updatedAt} onRefresh={refresh} />} />
    <Async state={revenue} rows={4}>{r => <>
      {!r.adsense.configured ? <Banner>{r.adsense.note}</Banner> : r.adsense.error ? <Banner tone="bad">{r.adsense.error}</Banner> : <>
        <div className="a-grid kpis">
          <Kpi label="Today (estimated)" value={r.adsense.today ?? null} format={v => money(v, r.adsense.currency)} />
          <Kpi label="Yesterday (estimated)" value={r.adsense.yesterday ?? null} format={v => money(v, r.adsense.currency)} />
          <Kpi label="Month to date" value={r.adsense.monthToDate ?? null} format={v => money(v, r.adsense.currency)} foot="Estimated until finalised" />
          <Kpi label="Impressions (month)" value={r.adsense.monthImpressions ?? null} />
          <Kpi label="Page views (month)" value={r.adsense.monthPageViews ?? null} />
          <Kpi label="Page RPM" value={r.adsense.pageRpm ?? null} format={v => money(v, r.adsense.currency)} />
          <Kpi label="Impression RPM" value={r.adsense.impressionRpm ?? null} format={v => money(v, r.adsense.currency)} />
        </div>
        {r.adsense.trend && <div className="a-section"><ChartFrame title="Estimated earnings (90 days)" rows={r.adsense.trend} columns={[dateColumn, { key: "earnings", label: "Earnings", format: v => money(v as number, r.adsense.currency) }]} note={r.adsense.note}>
          <TrendChart kind="area" data={r.adsense.trend} series={[{ key: "earnings", label: "Estimated earnings", color: "var(--series-1)" }]} /></ChartFrame></div>}
      </>}
      <div className="a-grid two a-section">
        <Card title="Operating expenses" description="Totals per currency (currencies are never converted or mixed).">
          {r.expenses.byCurrency.length ? <DataTable caption="Expenses by currency" rowKey={c => c.currency} rows={r.expenses.byCurrency} columns={[
            { key: "c", header: "Currency", render: c => c.currency }, { key: "m", header: "This month", numeric: true, render: c => money(c.monthToDate, c.currency) },
            { key: "y", header: "Last 12 months", numeric: true, render: c => money(c.last12Months, c.currency) }, { key: "a", header: "All time", numeric: true, render: c => money(c.allTime, c.currency) }]} />
            : <EmptyState title="No expenses recorded">Add hosting, database and domain costs below.</EmptyState>}
        </Card>
        <Card title="Revenue minus expenses">
          {r.adsense.configured && !r.adsense.error && r.adsense.currency ? (() => { const exp = r.expenses.byCurrency.find(c => c.currency === r.adsense.currency);
            return <><div className="a-kpi-value">{money((r.adsense.monthToDate ?? 0) - (exp?.monthToDate ?? 0), r.adsense.currency)}</div>
              <p className="a-faint" style={{ fontSize: 12 }}>This month, {r.adsense.currency} only: estimated revenue minus recorded {r.adsense.currency} expenses. Expenses in other currencies are excluded.</p></>; })()
            : <EmptyState title="Unavailable">Needs AdSense reporting to be configured.</EmptyState>}
        </Card>
      </div>
      <Card title="Advertisement placements" className="a-section"><p className="a-muted" style={{ margin: 0 }}>{r.placementsNote} The global switch is under <Link href="/admin/settings">Settings</Link>.</p></Card>
    </>}</Async>

    <div className="a-section">
      <div className="a-toolbar" style={{ justifyContent: "space-between", marginBottom: 12 }}>
        <h2 style={{ fontSize: 18 }}>Expense records</h2>
        <div className="a-toolbar"><Select label="Category" value={category} onChange={v => { setCategory(v); setPage(0); }} options={[["", "All"], ...CATEGORIES]} />
          <button className="a-btn primary" style={{ alignSelf: "flex-end" }} onClick={() => setEditing("new")}><Plus size={15} />Add expense</button></div>
      </div>
      {editing && <ExpenseForm expense={editing === "new" ? null : editing} onDone={() => { setEditing(null); refresh(); }} onCancel={() => setEditing(null)} />}
      <Async state={expenses} rows={5} isEmpty={d => d.total === 0} empty={<EmptyState title="No expenses yet" />}>{d => <>
        <ExpenseTable rows={d.items} onEdit={setEditing} onDeleted={refresh} />
        <Pager page={d.page} size={d.size} total={d.total} onPage={setPage} />
      </>}</Async>
    </div>
  </>;
}

function ExpenseTable({ rows, onEdit, onDeleted }: { rows: Expense[]; onEdit: (e: Expense) => void; onDeleted: () => void }) {
  const { confirm, toast } = useAdmin();
  async function remove(e: Expense) {
    if (await confirm({ title: "Delete this expense?", description: `${money(e.amount, e.currency)} on ${e.billingDate}. The deletion is recorded in the audit log.`, confirmLabel: "Delete", danger: true }) === null) return;
    try { await adminFetch(`/expenses/${e.id}`, { method: "DELETE" }); toast("Expense deleted."); onDeleted(); } catch (err) { toast((err as AdminApiError).message, "bad"); }
  }
  return <DataTable caption="Expense records" rowKey={e => e.id} rows={rows} columns={[
    { key: "d", header: "Billing date", render: e => e.billingDate }, { key: "c", header: "Category", render: e => <Badge>{label(e.category)}</Badge> },
    { key: "a", header: "Amount", numeric: true, render: e => money(e.amount, e.currency) }, { key: "n", header: "Description", wrap: true, render: e => e.description ?? "—" },
    { key: "x", header: <span className="a-sr">Actions</span>, render: e => <span className="a-toolbar"><button className="a-btn small ghost" onClick={() => onEdit(e)} aria-label="Edit expense"><Pencil size={14} /></button><button className="a-btn small ghost" onClick={() => remove(e)} aria-label="Delete expense"><Trash2 size={14} /></button></span> }]} />;
}

function ExpenseForm({ expense, onDone, onCancel }: { expense: Expense | null; onDone: () => void; onCancel: () => void }) {
  const { toast } = useAdmin();
  const [category, setCategory] = useState(expense?.category ?? "HOSTING"), [amount, setAmount] = useState(expense ? String(expense.amount) : "");
  const [currency, setCurrency] = useState(expense?.currency ?? "INR"), [date, setDate] = useState(expense?.billingDate ?? new Date().toISOString().slice(0, 10)), [description, setDescription] = useState(expense?.description ?? "");
  const [busy, setBusy] = useState(false);
  async function submit(e: FormEvent) {
    e.preventDefault(); setBusy(true);
    try { await adminFetch(expense ? `/expenses/${expense.id}` : "/expenses", { method: expense ? "PATCH" : "POST", body: { category, amount: Number(amount), currency, billingDate: date, description } }); toast(expense ? "Expense updated." : "Expense recorded."); onDone(); }
    catch (err) { toast((err as AdminApiError).message, "bad"); } finally { setBusy(false); }
  }
  return <Card title={expense ? "Edit expense" : "New expense"} className="a-section">
    <form onSubmit={submit} className="a-grid three" style={{ alignItems: "end" }}>
      <Select label="Category" value={category} onChange={setCategory} options={CATEGORIES} />
      <label className="a-field"><span>Amount</span><input className="a-input" type="number" min="0.01" step="0.01" required value={amount} onChange={e => setAmount(e.target.value)} /></label>
      <Select label="Currency" value={currency} onChange={setCurrency} options={[["INR", "INR"], ["USD", "USD"], ["EUR", "EUR"], ["GBP", "GBP"]]} />
      <label className="a-field"><span>Billing date</span><input className="a-input" type="date" required value={date} onChange={e => setDate(e.target.value)} /></label>
      <label className="a-field" style={{ gridColumn: "span 2" }}><span>Description</span><input className="a-input" maxLength={240} value={description} onChange={e => setDescription(e.target.value)} placeholder="Railway — November usage" /></label>
      <div className="a-toolbar"><button className="a-btn primary" disabled={busy || !amount}>{expense ? "Save" : "Record expense"}</button><button type="button" className="a-btn ghost" onClick={onCancel}>Cancel</button></div>
    </form>
  </Card>;
}
