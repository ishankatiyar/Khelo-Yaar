"use client";
import { useState } from "react";
import Link from "next/link";
import { query, useAdminQuery } from "../lib/api";
import { useAdmin } from "../components/admin-context";
import { Async, Badge, Card, EmptyState, Kpi, PageHeader, RangeFilter, rangeQuery, RefreshStamp, Section, StatusBadge, type RangeValue } from "../components/ui";
import { BarList, ChartFrame, dateColumn, Donut, Heatmap, numColumn, TrendChart } from "../components/viz";
import { dateTime, duration, GAMES, gameName, isUnavailable, label, money, number, percent, relative } from "../lib/format";
import type { Dashboard, Live } from "../lib/types";

const KPI_TIPS: Record<string, string> = {
  gamesStartedToday: "Matches that started since local midnight (server-recorded MATCH_STARTED events).",
  gamesCompletedToday: "Matches that reached their normal end since local midnight.",
  dailyActivePlayers: "Distinct guest identities with any recorded activity today. Identities are anonymous browser credentials, not unique people.",
  newIdentitiesToday: "Guest identities created today.",
  returningIdentitiesToday: "Identities active today that were created before today.",
  averageSessionSeconds: "Average browser-tab session today, from first to last client event (heartbeats every minute while visible).",
  completionRate: "Of matches started today, the share that reached their normal end so far.",
};

export default function DashboardPage() {
  const { timezone } = useAdmin();
  const [range, setRange] = useState<RangeValue>({ preset: "7d", from: "", to: "" });
  const dash = useAdminQuery<Dashboard>(`/dashboard${query({ ...rangeQuery(range), tz: timezone })}`, 60000);
  const live = useAdminQuery<Live>("/dashboard/live", 10000);
  const liveData = live.data ?? dash.data?.live;

  return <>
    <PageHeader title="Dashboard" description="Real-time operations and recent history for Khelo Yaar." actions={<RefreshStamp at={dash.updatedAt} onRefresh={() => { dash.refresh(); live.refresh(); }} />} />

    <Section title="Live now">
      <div className="a-grid kpis">
        <Kpi live label="Players online" value={liveData?.onlinePlayers ?? null} tip="Distinct guest identities with at least one open game connection." />
        <Kpi live label="WebSocket connections" value={liveData?.websocketConnections ?? null} tip="Authenticated STOMP sessions currently open." />
        <Kpi live label="Active rooms" value={liveData?.activeRooms ?? null} tip="Rooms currently held in memory by the room service (not yet expired)." />
        <Kpi live label="Rooms in lobby" value={liveData?.lobbyRooms ?? null} />
        <Kpi live label="Rooms playing" value={liveData?.playingRooms ?? null} />
      </div>
      <p className="a-stamp" style={{ marginTop: 8 }}>{live.updatedAt ? <>Live counters refresh every 10 seconds · last {relative(live.updatedAt.toISOString())}</> : "Connecting…"}</p>
    </Section>

    <Section title="Today">
      <Async state={dash} rows={3}>{d => <>
        <div className="a-grid kpis">
          <Kpi label="Games started" value={d.kpis.gamesStartedToday.value} change={d.kpis.gamesStartedToday.change} tip={KPI_TIPS.gamesStartedToday} />
          <Kpi label="Games completed" value={d.kpis.gamesCompletedToday.value} change={d.kpis.gamesCompletedToday.change} tip={KPI_TIPS.gamesCompletedToday} />
          <Kpi label="Daily active identities" value={d.kpis.dailyActivePlayers.value} change={d.kpis.dailyActivePlayers.change} tip={KPI_TIPS.dailyActivePlayers} />
          <Kpi label="New identities" value={d.kpis.newIdentitiesToday.value} change={d.kpis.newIdentitiesToday.change} tip={KPI_TIPS.newIdentitiesToday} />
          <Kpi label="Returning identities" value={d.kpis.returningIdentitiesToday.value} change={d.kpis.returningIdentitiesToday.change} tip={KPI_TIPS.returningIdentitiesToday} />
          <Kpi label="Avg. session" value={d.kpis.averageSessionSeconds.value} format={duration} change={d.kpis.averageSessionSeconds.change} tip={KPI_TIPS.averageSessionSeconds} />
          <Kpi label="Completion rate" value={d.kpis.completionRate.value} format="percent" change={d.kpis.completionRate.change} tip={KPI_TIPS.completionRate} />
          <Kpi label="Est. ad revenue" value={d.kpis.estimatedAdRevenueToday.value} format={v => money(v, d.kpis.estimatedAdRevenueToday.currency)}
            foot={isUnavailable(d.kpis.estimatedAdRevenueToday.value) ? <Link href="/admin/revenue">Not configured</Link> : "Estimated"} />
        </div>
        <p className="a-stamp" style={{ marginTop: 8 }}>{d.comparisonBasis.startsWith("No comparison") ? `${d.comparisonBasis}, so no percentage changes are shown.` : `Changes compare with ${d.comparisonBasis.toLowerCase()}.`}</p>
      </>}</Async>
    </Section>

    <Section title="History">
      <div className="a-toolbar" style={{ marginBottom: 14, justifyContent: "space-between" }}><RangeFilter value={range} onChange={setRange} />
        {dash.data?.charts.instrumentedSince && <span className="a-stamp">Activity analytics recorded since {dash.data.charts.instrumentedSince}</span>}</div>
      <Async state={dash} rows={6}>{d => <Charts d={d} />}</Async>
    </Section>

    <Section title="Recent activity">
      <Async state={dash} rows={5}>{d => <div className="a-grid two">
        <Card title="Recently completed matches" actions={<Link className="a-btn small ghost" href="/admin/matches">View all</Link>}>
          {d.recentMatches.length ? <ul className="a-list">{d.recentMatches.map(m => <li key={m.matchId}><span className="a-list-main"><span className="a-swatch" style={{ background: GAMES[m.gameType]?.color, marginRight: 8 }} />{gameName(m.gameType)} · <span className="a-mono">{m.roomCode}</span> · {m.winners.length ? `won by ${m.winners.join(", ")}` : label(m.completionReason)}</span><span className="a-faint">{relative(m.completedAt ?? m.startedAt)}</span></li>)}</ul>
            : <EmptyState title="No matches recorded yet">Completed matches appear here once players finish a game.</EmptyState>}
        </Card>
        <Card title="Recently created rooms" actions={<Link className="a-btn small ghost" href="/admin/rooms">Live rooms</Link>}>
          {d.recentRooms.length ? <ul className="a-list">{d.recentRooms.map(r => <li key={r.roomCode}><span className="a-list-main"><span className="a-mono">{r.roomCode}</span> · {r.gameName} · {r.members}/{r.capacity} players</span><StatusBadge value={r.phase} /></li>)}</ul>
            : <EmptyState title="No live rooms">Rooms are listed while they exist in the room service.</EmptyState>}
        </Card>
        <Card title="Recent player reports" description={`${d.reportCounts.OPEN ?? 0} open · ${d.reportCounts.IN_PROGRESS ?? 0} in progress`} actions={<Link className="a-btn small ghost" href="/admin/reports">Triage</Link>}>
          {d.recentReports.length ? <ul className="a-list">{d.recentReports.map(r => <li key={r.id}><span className="a-list-main">{label(r.type)} — {r.description}</span><StatusBadge value={r.status} /></li>)}</ul>
            : <EmptyState title="No reports">Player reports and feedback will appear here.</EmptyState>}
        </Card>
        <Card title="Recent administrative actions" actions={<Link className="a-btn small ghost" href="/admin/audit-logs">Audit log</Link>}>
          <ul className="a-list">{d.recentAdminActions.map(a => <li key={a.id}><span className="a-list-main">{label(a.action)}{a.targetId ? <span className="a-faint"> · {a.targetId}</span> : null}</span><span className="a-faint">{dateTime(a.occurredAt, timezone)}</span></li>)}</ul>
        </Card>
        <Card title="System health" actions={<Link className="a-btn small ghost" href="/admin/system">Details</Link>}>
          <dl className="a-dl">
            <dt>Backend</dt><dd><StatusBadge value={d.system.status} /></dd>
            <dt>Database</dt><dd><StatusBadge value={d.system.database ? "UP" : "DOWN"} /></dd>
            <dt>Uptime</dt><dd>{duration(d.system.uptimeSeconds)}</dd>
            <dt>Heap in use</dt><dd>{percent(d.system.heapUsedRatio)}</dd>
            <dt>API p95 (5 min)</dt><dd>{d.system.p95Ms === null ? "No requests" : `${number(d.system.p95Ms, 1)} ms`}</dd>
            <dt>5xx rate (5 min)</dt><dd>{percent(d.system.serverErrorRate, 2)}</dd>
          </dl>
        </Card>
        <Card title="Recent critical errors" description="Last 24 hours, since the last backend restart">
          {d.recentErrors.length ? <ul className="a-list">{d.recentErrors.map(e => <li key={e.fingerprint}><span className="a-list-main"><Badge tone="bad">{e.category}</Badge> {e.message}</span><span className="a-faint">×{e.occurrences}</span></li>)}</ul>
            : <EmptyState title="No errors">No error-level events were logged in the last 24 hours.</EmptyState>}
        </Card>
      </div>}</Async>
    </Section>
  </>;
}

function Charts({ d }: { d: Dashboard }) {
  const c = d.charts;
  const outcomes = c.completionDistribution;
  const outcomeData = [
    { label: "Completed", value: outcomes.completed }, { label: "Cancelled", value: outcomes.cancelled },
    { label: "Abandoned", value: outcomes.abandoned }, { label: "In progress / unknown", value: outcomes.inProgressOrUnknown },
  ].filter(x => x.value > 0);
  const noEvents = !c.instrumentedSince;
  return <div className="a-grid two">
    <ChartFrame title="Daily active guest identities" tip="Distinct guest identities with any activity per local day. Gaps mean the day predates analytics." rows={c.dailyActive} columns={[dateColumn, numColumn("activeIdentities", "Active identities")]}>
      {noEvents ? <EmptyState title="No activity recorded yet">Analytics begin with the first game played after this release.</EmptyState> : <TrendChart data={c.dailyActive} series={[{ key: "activeIdentities", label: "Active identities", color: "var(--series-1)" }]} />}
    </ChartFrame>
    <ChartFrame title="Games played" tip="Started: MATCH_STARTED events (since instrumentation). Completed: matches that reached their normal end (full history)."
      series={[{ key: "started", label: "Started", color: "var(--series-1)" }, { key: "completed", label: "Completed", color: "var(--series-2)" }]}
      rows={c.matches} columns={[dateColumn, numColumn("started", "Started"), numColumn("completed", "Completed")]}>
      <TrendChart data={c.matches} series={[{ key: "started", label: "Started", color: "var(--series-1)" }, { key: "completed", label: "Completed", color: "var(--series-2)" }]} />
    </ChartFrame>
    <ChartFrame title="Rooms created" rows={c.roomsCreated} columns={[dateColumn, numColumn("roomsCreated", "Rooms")]}>
      {noEvents ? <EmptyState title="Not measured yet" /> : <TrendChart data={c.roomsCreated} series={[{ key: "roomsCreated", label: "Rooms created", color: "var(--series-1)" }]} />}
    </ChartFrame>
    <ChartFrame title="Peak concurrent players" tip="Highest number of online guest identities in any one-minute sample that day." rows={c.peakConcurrent} columns={[dateColumn, numColumn("peakOnline", "Peak online")]}>
      <TrendChart kind="area" data={c.peakConcurrent} series={[{ key: "peakOnline", label: "Peak online", color: "var(--series-2)" }]} />
    </ChartFrame>
    <ChartFrame title="Most popular games" tip="Completed matches in the range (bar), with matches started where measured." rows={c.popularGames} columns={[{ key: "game", label: "Game" }, numColumn("completed", "Completed"), numColumn("started", "Started")]}>
      <BarList items={c.popularGames.map(g => ({ label: g.game, value: g.completed, color: GAMES[g.gameType]?.color, sub: g.started === null ? undefined : `· ${number(g.started)} started` }))} />
    </ChartFrame>
    <ChartFrame title="Match outcomes" tip="Outcomes of matches started in the range." rows={outcomeData} columns={[{ key: "label", label: "Outcome" }, numColumn("value", "Matches")]}>
      {outcomeData.length ? <Donut data={outcomeData} colors={outcomeData.map(o => o.label === "Completed" ? "var(--series-1)" : o.label === "Cancelled" ? "var(--series-3)" : o.label === "Abandoned" ? "var(--series-4)" : "var(--series-2)")} />
        : <EmptyState title="No matches started in this range" />}
    </ChartFrame>
    <ChartFrame title="New vs returning identities" series={[{ key: "newIdentities", label: "New", color: "var(--series-1)" }, { key: "returningIdentities", label: "Returning", color: "var(--series-2)" }]}
      rows={c.newVsReturning} columns={[dateColumn, numColumn("newIdentities", "New"), numColumn("returningIdentities", "Returning")]}>
      <TrendChart data={c.newVsReturning} series={[{ key: "newIdentities", label: "New", color: "var(--series-1)" }, { key: "returningIdentities", label: "Returning", color: "var(--series-2)" }]} />
    </ChartFrame>
    <ChartFrame title="Hourly activity" tip={c.hourly.definition} rows={c.hourly.heatmap.filter(x => x.events > 0)} columns={[{ key: "day", label: "Day" }, { key: "hour", label: "Hour" }, numColumn("events", "Events")]}>
      {c.hourly.hasData ? <Heatmap cells={c.hourly.heatmap} /> : <EmptyState title="No activity in this range" />}
    </ChartFrame>
  </div>;
}
