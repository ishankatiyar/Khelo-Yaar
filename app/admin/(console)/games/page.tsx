"use client";
import { useState } from "react";
import { BarChart3, Save, Star } from "lucide-react";
import { adminFetch, AdminApiError, query, useAdminQuery } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Badge, Card, DataTable, Drawer, EmptyState, PageHeader, RefreshStamp, Select, StatusBadge, Tip } from "../../components/ui";
import { BarList, ChartFrame, numColumn } from "../../components/viz";
import { dateTime, duration, GAMES, label, number, percent, relative } from "../../lib/format";

type Spec = { key: string; label: string; help: string; multiple: boolean; options: (number | string)[] };
type Game = { gameType: string; name: string; slug: string; status: string; featured: boolean; displayOrder: number; maintenanceMessage: string | null; activePlayers: number; activeRooms: number; playingRooms: number;
  matchesStartedToday: number | null; matchesCompletedToday: number; totalCompletedMatches: number; averageDurationSeconds: number | null; completionRate30d: number | null; rematchRate30d: number | null; lastActivity: string | null;
  settings: Record<string, number | string | (number | string)[]>; settingSpecs: Spec[]; capacityLimit: number };
const STATUSES: [string, string][] = [["ENABLED", "Enabled"], ["DISABLED", "Disabled"], ["MAINTENANCE", "Maintenance"], ["COMING_SOON", "Coming soon"]];
const STATUS_HELP: Record<string, string> = {
  ENABLED: "New rooms and matches are allowed.", DISABLED: "New rooms, joins and match starts are refused. Matches already running finish normally.",
  MAINTENANCE: "Like disabled, but players see your maintenance message.", COMING_SOON: "Shown as coming soon; nothing can be created.",
};

export default function GamesPage() {
  const { timezone } = useAdmin();
  const games = useAdminQuery<Game[]>(`/games${query({ tz: timezone })}`, 30000);
  const [stats, setStats] = useState<Game | null>(null);
  return <>
    <PageHeader title="Games" description="Every game registered in the platform catalog appears here automatically. Availability is enforced by the backend; running matches are never interrupted by a status change." actions={<RefreshStamp at={games.updatedAt} onRefresh={games.refresh} live="30s" />} />
    <Async state={games} rows={8}>{list => <div className="a-grid" style={{ gap: 18 }}>{list.map(g => <GameCard key={`${g.gameType}:${g.status}:${g.displayOrder}:${g.maintenanceMessage}:${JSON.stringify(g.settings)}`} game={g} onChanged={games.refresh} onStats={() => setStats(g)} />)}</div>}</Async>
    <Drawer open={!!stats} title={stats ? `${stats.name} — question statistics` : ""} onClose={() => setStats(null)}>{stats && <QuestionStats game={stats} />}</Drawer>
  </>;
}

function GameCard({ game: g, onChanged, onStats }: { game: Game; onChanged: () => void; onStats: () => void }) {
  const { confirm, toast, timezone } = useAdmin();
  const [status, setStatus] = useState(g.status), [message, setMessage] = useState(g.maintenanceMessage ?? ""), [order, setOrder] = useState(String(g.displayOrder));
  const [settings, setSettings] = useState(g.settings), [busy, setBusy] = useState(false);
  const statusDirty = status !== g.status || order !== String(g.displayOrder) || (status === "MAINTENANCE" && message !== (g.maintenanceMessage ?? ""));
  const settingsDirty = JSON.stringify(settings) !== JSON.stringify(g.settings);

  async function saveStatus() {
    const disabling = status !== "ENABLED" && g.status === "ENABLED";
    const reason = await confirm({ title: `Update ${g.name}`, description: `${STATUS_HELP[status]}${disabling ? ` ${g.activeRooms} live room(s) will keep running.` : ""}`, confirmLabel: "Apply", danger: disabling, requireReason: disabling, reasonLabel: "Reason (recorded in the audit log)" });
    if (reason === null) return;
    setBusy(true);
    try { await adminFetch(`/games/${g.gameType}/status`, { method: "PATCH", body: { status, displayOrder: +order, maintenanceMessage: message, reason: reason || undefined } }); toast(`${g.name} updated.`); onChanged(); }
    catch (e) { toast((e as AdminApiError).message, "bad"); }
    finally { setBusy(false); }
  }
  async function toggleFeatured() {
    setBusy(true);
    try { await adminFetch(`/games/${g.gameType}/status`, { method: "PATCH", body: { featured: !g.featured } }); toast(g.featured ? `${g.name} is no longer featured.` : `${g.name} is now featured.`); onChanged(); }
    catch (e) { toast((e as AdminApiError).message, "bad"); }
    finally { setBusy(false); }
  }
  async function saveSettings() {
    const changes = Object.fromEntries(Object.entries(settings).filter(([k, v]) => JSON.stringify(v) !== JSON.stringify(g.settings[k])));
    const reason = await confirm({ title: `Save ${g.name} settings`, description: "New defaults apply to rooms created from now on. Restrictions are enforced by the server for new rooms and settings changes; rooms already open keep their settings.", confirmLabel: "Save settings" });
    if (reason === null) return;
    setBusy(true);
    try { await adminFetch(`/games/${g.gameType}/settings`, { method: "PATCH", body: { settings: changes } }); toast("Settings saved."); onChanged(); }
    catch (e) { toast((e as AdminApiError).message, "bad"); }
    finally { setBusy(false); }
  }

  return <Card>
    <div className="a-card-head">
      <div style={{ display: "flex", gap: 12, alignItems: "center" }}>
        <span className="a-swatch" style={{ width: 14, height: 14, background: GAMES[g.gameType]?.color }} />
        <div><h2 style={{ fontSize: 20 }}>{g.name}</h2><p className="a-mono">{g.gameType}</p></div>
        <StatusBadge value={g.status} />{g.featured && <Badge tone="accent"><Star size={11} />Featured</Badge>}
      </div>
      <div className="a-toolbar">
        <button className="a-btn small" onClick={toggleFeatured} disabled={busy} aria-pressed={g.featured}><Star size={14} />{g.featured ? "Unfeature" : "Feature"}</button>
        {!["DOTS_AND_BOXES","CODE_BREAKER","ULTIMATE_TIC_TAC_TOE"].includes(g.gameType) && <button className="a-btn small" onClick={onStats}><BarChart3 size={14} />{g.gameType === "MATHS_MAYHEM" ? "Generator stats" : "Question stats"}</button>}
      </div>
    </div>
    <dl className="a-dl" style={{ gridTemplateColumns: "repeat(auto-fill,minmax(150px,1fr))", gap: 12 }}>
      {[["Live players", number(g.activePlayers)], ["Live rooms", `${number(g.activeRooms)} (${g.playingRooms} playing)`], ["Started today", number(g.matchesStartedToday)], ["Completed today", number(g.matchesCompletedToday)],
        ["Completed (all time)", number(g.totalCompletedMatches)], ["Avg. match", duration(g.averageDurationSeconds)], ["Completion (30d)", percent(g.completionRate30d)], ["Rematch (30d)", percent(g.rematchRate30d)],
        ["Last activity", g.lastActivity ? <span title={dateTime(g.lastActivity, timezone)}>{relative(g.lastActivity)}</span> : "—"]].map(([k, v]) =>
        <div key={String(k)}><dt style={{ fontSize: 12 }}>{k}</dt><dd style={{ fontSize: 16, fontWeight: 600 }}>{v}</dd></div>)}
    </dl>
    <div className="a-grid two" style={{ marginTop: 16 }}>
      <fieldset className="a-card" style={{ background: "var(--a-bg)", margin: 0 }}>
        <legend className="a-muted" style={{ padding: "0 6px" }}>Availability & homepage</legend>
        <div className="a-grid" style={{ gap: 10 }}>
          <Select label="Status" value={status} onChange={setStatus} options={STATUSES} />
          <p className="a-faint" style={{ margin: 0, fontSize: 12 }}>{STATUS_HELP[status]}</p>
          {status === "MAINTENANCE" && <label className="a-field"><span>Public maintenance message</span><input className="a-input" maxLength={240} value={message} onChange={e => setMessage(e.target.value)} placeholder="Back in 30 minutes with a new question pack." /></label>}
          <Select label="Homepage display order (lower appears first)" value={order} onChange={setOrder} options={Array.from({ length: 10 }, (_, i) => [String(i), `Position ${i + 1}`])} />
          <button className="a-btn primary" disabled={!statusDirty || busy} onClick={saveStatus}><Save size={15} />Apply availability</button>
        </div>
      </fieldset>
      <fieldset className="a-card" style={{ background: "var(--a-bg)", margin: 0 }}>
        <legend className="a-muted" style={{ padding: "0 6px" }}>Default settings & limits <Tip text="Only settings this game's engine supports are listed. Values come from fixed option lists." /></legend>
        <div className="a-grid" style={{ gap: 10 }}>
          {g.settingSpecs.map(spec => spec.multiple
            ? <fieldset key={spec.key} style={{ border: 0, padding: 0, margin: 0 }}><legend className="a-field" style={{ marginBottom: 5 }}><span>{spec.label}</span></legend>
              <div className="a-toolbar">{spec.options.map(o => { const current = (settings[spec.key] as (number | string)[]) ?? []; const on = current.map(String).includes(String(o));
                return <label key={String(o)} className="a-check"><input type="checkbox" checked={on} onChange={e => setSettings(s => ({ ...s, [spec.key]: e.target.checked ? [...current, o] : current.filter(x => String(x) !== String(o)) }))} />{optionLabel(spec.key, o)}</label>; })}</div>
              <span className="a-faint" style={{ fontSize: 12 }}>{spec.help}</span></fieldset>
            : <label key={spec.key} className="a-field"><span>{spec.label}</span>
              <select className="a-select" value={String(settings[spec.key])} onChange={e => setSettings(s => ({ ...s, [spec.key]: typeof spec.options[0] === "number" ? +e.target.value : e.target.value }))}>
                {spec.options.map(o => <option key={String(o)} value={String(o)}>{optionLabel(spec.key, o)}</option>)}</select>
              <span className="a-faint" style={{ fontSize: 12 }}>{spec.help}</span></label>)}
          {!["DOTS_AND_BOXES","CODE_BREAKER","ULTIMATE_TIC_TAC_TOE"].includes(g.gameType) && <p className="a-faint" style={{ margin: 0, fontSize: 12 }}>Effective capacity limit right now: {g.capacityLimit} players (also capped by the platform-wide limit in Settings).</p>}
          <div className="a-toolbar"><button className="a-btn primary" disabled={!settingsDirty || busy} onClick={saveSettings}><Save size={15} />Save settings</button>
            {settingsDirty && <button className="a-btn ghost" onClick={() => setSettings(g.settings)}>Reset</button>}</div>
        </div>
      </fieldset>
    </div>
  </Card>;
}

function optionLabel(key: string, o: number | string) {
  if (key.toLowerCase().includes("seconds")) return o === 0 ? "No timer" : `${o} seconds`;
  if (key.toLowerCase().includes("boardsize")) return `${o} × ${o} dots`;
  if (key === "maxPlayers") return `${o} players`;
  if (key === "questionsPerRound") return `${o} questions`;
  return label(String(o));
}

type QStat = { id: string; text: string; category: string; difficulty: string; timesShown: number; attempts: number; correct: number; correctRate: number | null; reports: number };
type BankStats = { kind: "BANK"; totalQuestions: number; activeQuestions: number; byCategory: { label: string; questions: number }[]; byDifficulty: { label: string; questions: number }[]; neverShown: number; mostShown: QStat[]; leastShown: QStat[]; highIncorrect: QStat[]; highIncorrectMinimumAttempts: number; mostReported: QStat[]; usageDistribution: { timesShown: string; questions: number }[]; totalTimesShown: number };
type GenStats = { kind: "GENERATOR"; matches: number; generatorVersions: string[]; byCategoryAndDifficulty: { category: string; difficulty: string; generated: number; shown: number; attempts: number; correct: number; correctRate: number | null; avg_ms: number | null }[]; note: string };

function QuestionStats({ game }: { game: Game }) {
  const [days, setDays] = useState("90");
  const [selected, setSelected] = useState<string | null>(null);
  const stats = useAdminQuery<BankStats | GenStats>(`/games/${game.gameType}/question-statistics${query({ days })}`);
  return <>
    <p className="a-note" style={{ marginTop: 0 }}>Read-only. Questions are maintained through the backend seed migrations and importers, not this dashboard.</p>
    <Select label="Usage window" value={days} onChange={setDays} options={[["30", "Last 30 days"], ["90", "Last 90 days"], ["365", "Last year"], ["0", "All time"]]} />
    <Async state={stats} rows={8}>{s => s.kind === "GENERATOR" ? <>
      <p className="a-muted" style={{ margin: 0 }}>{s.note} {number(s.matches)} match audits · generator {s.generatorVersions.join(", ") || "—"}</p>
      {s.byCategoryAndDifficulty.length ? <DataTable caption="Generator statistics" rowKey={r => r.category + r.difficulty} rows={s.byCategoryAndDifficulty} columns={[
        { key: "c", header: "Category", render: r => label(r.category) }, { key: "d", header: "Difficulty", render: r => label(r.difficulty) },
        { key: "g", header: "Generated", numeric: true, render: r => number(r.generated) }, { key: "s", header: "Shown", numeric: true, render: r => number(r.shown) },
        { key: "a", header: "Answers", numeric: true, render: r => number(r.attempts) }, { key: "r", header: "Correct", numeric: true, render: r => percent(r.correctRate) },
        { key: "t", header: "Avg. response", numeric: true, render: r => r.avg_ms === null ? "—" : `${(r.avg_ms / 1000).toFixed(1)}s` }]} /> : <EmptyState title="No generated matches in this window" />}
    </> : <>
      <dl className="a-dl"><dt>Questions</dt><dd>{number(s.activeQuestions)} active of {number(s.totalQuestions)}</dd><dt>Never shown</dt><dd>{number(s.neverShown)}</dd><dt>Times shown</dt><dd>{number(s.totalTimesShown)}</dd></dl>
      <div className="a-grid two">
        <ChartFrame title="By category" rows={s.byCategory} columns={[{ key: "label", label: "Category" }, numColumn("questions", "Questions")]}><BarList items={s.byCategory.map(c => ({ label: label(c.label), value: c.questions, color: "var(--series-1)" }))} /></ChartFrame>
        <ChartFrame title="By difficulty" rows={s.byDifficulty} columns={[{ key: "label", label: "Difficulty" }, numColumn("questions", "Questions")]}><BarList items={s.byDifficulty.map(c => ({ label: label(c.label), value: c.questions, color: "var(--series-2)" }))} /></ChartFrame>
      </div>
      <ChartFrame title="Usage distribution" tip="How many questions were shown 0, 1, 2–3… times in the window." rows={s.usageDistribution} columns={[{ key: "timesShown", label: "Times shown" }, numColumn("questions", "Questions")]}>
        <BarList items={s.usageDistribution.map(u => ({ label: `${u.timesShown} times`, value: u.questions, color: "var(--series-1)" }))} /></ChartFrame>
      {([["Most frequently shown", s.mostShown], ["Least frequently shown", s.leastShown], [`High incorrect-answer rate (≥ ${s.highIncorrectMinimumAttempts} answers)`, s.highIncorrect], ["Most reported", s.mostReported]] as [string, QStat[]][]).map(([title, rows]) =>
        <Card key={title} title={title}>{rows.length ? <DataTable caption={title} rowKey={r => r.id} rows={rows} onRowClick={r => setSelected(r.id)} columns={[
          { key: "q", header: "Question", wrap: true, render: r => r.text }, { key: "c", header: "Category", render: r => label(r.category) },
          { key: "s", header: "Shown", numeric: true, render: r => number(r.timesShown) }, { key: "r", header: "Correct", numeric: true, render: r => percent(r.correctRate) },
          { key: "p", header: "Reports", numeric: true, render: r => number(r.reports) }]} /> : <EmptyState title="Nothing to show" />}</Card>)}
    </>}</Async>
    {selected && <QuestionDetail gameType={game.gameType} id={selected} days={days} onClose={() => setSelected(null)} />}
  </>;
}

type QDetail = { id: string; text: string; options: { text: string; correct: boolean }[]; explanation: string | null; category: string; difficulty: string; sourceTitle: string; sourceAuthor: string; sourceReference: string; rightsStatus: string; active: boolean; timesShown: number; attempts: number; correct: number; correctRate: number | null; averageResponseMs: number | null; reports: number };
function QuestionDetail({ gameType, id, days, onClose }: { gameType: string; id: string; days: string; onClose: () => void }) {
  const q = useAdminQuery<QDetail>(`/games/${gameType}/questions/${id}${query({ days })}`);
  return <Card title="Question details" actions={<button className="a-btn small ghost" onClick={onClose}>Close</button>}>
    <Async state={q}>{d => <>
      <p style={{ marginTop: 0, fontWeight: 600 }}>{d.text}</p>
      <ol style={{ paddingLeft: 18, margin: "0 0 12px" }}>{d.options.map(o => <li key={o.text}>{o.text} {o.correct && <Badge tone="ok">Correct</Badge>}</li>)}</ol>
      <dl className="a-dl">
        <dt>Explanation</dt><dd>{d.explanation || "—"}</dd><dt>Category</dt><dd>{label(d.category)} · {label(d.difficulty)}</dd>
        <dt>Source</dt><dd>{d.sourceTitle} — {d.sourceAuthor} · <a href={d.sourceReference} target="_blank" rel="noopener noreferrer">{d.sourceReference}</a> · {label(d.rightsStatus)}</dd>
        <dt>Shown</dt><dd>{number(d.timesShown)}</dd><dt>Answer attempts</dt><dd>{number(d.attempts)} ({percent(d.correctRate)} correct)</dd>
        <dt>Avg. response</dt><dd>{d.averageResponseMs === null ? "—" : `${(d.averageResponseMs / 1000).toFixed(1)}s`}</dd><dt>Reports</dt><dd>{number(d.reports)}</dd>
        <dt>Status</dt><dd>{d.active ? "Active" : "Inactive"}</dd>
      </dl>
    </>}</Async>
  </Card>;
}
