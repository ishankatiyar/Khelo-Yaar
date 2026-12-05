"use client";
import { useState } from "react";
import { query, useAdminQuery } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Card, DataTable, EmptyState, Kpi, PageHeader, RangeFilter, rangeQuery, RefreshStamp, Section, type RangeValue } from "../../components/ui";
import { BarList, ChartFrame, dateColumn, Donut, Funnel, Heatmap, numColumn, TrendChart } from "../../components/viz";
import { dateTime, duration, GAMES, number, percent } from "../../lib/format";
import type { Overview } from "../../lib/types";

type Period = { activeIdentities: number | null; newIdentities: number; returningIdentities: number | null; matchesStarted: number | null; matchesCompleted: number; roomsCreated: number | null; completionRate: number | null; averageSessionSeconds: number | null; sessions: number | null };
type Retention = { day: number; cohort: number; retained: number; rate: number | null; note?: string; cohortRange?: { from: string; to: string } };
type Players = { instrumentedSince: string | null; period: Period; weeklyActive: number | null; monthlyActive: number | null; weeklyActiveFullyMeasured: boolean; monthlyActiveFullyMeasured: boolean; peakConcurrent: { players: number; at: string } | null; matchesPerActivePlayer: number | null; retention: Retention[] };
type GameStats = { averageGuesses?:number|null;drawRate?:number|null;forfeitRate?:number|null;difficultyDistribution?:{difficulty:string;matches:number}[]; gameType: string; game: string; roomsCreated: number | null; matchesStarted: number | null; matchesCompleted: number; completionRate: number | null; abandonmentRate: number | null; rematchRate: number | null; averageDurationSeconds: number | null; averagePlayersPerMatch: number | null; peakConcurrentPlayers: number | null };
type Breakdown = { label: string; value: number }[];
type Acquisition = { instrumentedSince: string | null; visits: number; pageViews: number; gamePageViews: number; roomsCreated: number; roomJoins: number; invitationsShared: number; invitationsOpened: number; invitationsJoined: number; gamePagesByGame: Breakdown; referrers: Breakdown; campaigns: Breakdown; devices: Breakdown; browsers: Breakdown; geography: { note: string } };
type FunnelData = { stages: { stage: string; definition: string; value: number; conversionFromPrevious: number | null; segment: string }[]; note: string };

const TABS = [["players", "Players"], ["games", "Games"], ["acquisition", "Acquisition"], ["funnel", "Conversion funnel"]] as const;

export default function AnalyticsPage() {
  const { timezone } = useAdmin();
  const [range, setRange] = useState<RangeValue>({ preset: "30d", from: "", to: "" });
  const [tab, setTab] = useState<(typeof TABS)[number][0]>("players");
  const q = query({ ...rangeQuery(range), tz: timezone });
  return <>
    <PageHeader title="Analytics & growth" description="Historical metrics from recorded events. Guest identities are anonymous browser credentials, not unique people; nothing before instrumentation is estimated." />
    <div className="a-toolbar" style={{ justifyContent: "space-between", marginBottom: 16 }}>
      <div className="a-segmented" role="tablist">{TABS.map(([k, l]) => <button key={k} role="tab" aria-selected={tab === k} onClick={() => setTab(k)}>{l}</button>)}</div>
      <RangeFilter value={range} onChange={setRange} />
    </div>
    {tab === "players" && <PlayersTab q={q} />}
    {tab === "games" && <GamesTab q={q} />}
    {tab === "acquisition" && <AcquisitionTab q={q} />}
    {tab === "funnel" && <FunnelTab q={q} />}
  </>;
}

function PlayersTab({ q }: { q: string }) {
  const { timezone } = useAdmin();
  const players = useAdminQuery<Players>(`/analytics/players${q}`);
  const overview = useAdminQuery<Overview>(`/analytics/overview${q}`);
  return <>
    <div className="a-toolbar" style={{ justifyContent: "flex-end" }}><RefreshStamp at={players.updatedAt} onRefresh={() => { players.refresh(); overview.refresh(); }} /></div>
    <Async state={players} rows={3}>{p => <>
      {!p.instrumentedSince && <EmptyState title="No activity recorded yet">Player analytics start with the first game played after this release.</EmptyState>}
      <div className="a-grid kpis">
        <Kpi label="Active identities (range)" value={p.period.activeIdentities} tip="Distinct guest identities with any recorded activity in the selected range." />
        <Kpi label="Weekly active" value={p.weeklyActive} foot={p.weeklyActive !== null && !p.weeklyActiveFullyMeasured ? "Partially measured" : "Last 7 days of range"} />
        <Kpi label="Monthly active" value={p.monthlyActive} foot={p.monthlyActive !== null && !p.monthlyActiveFullyMeasured ? "Partially measured" : "Last 30 days of range"} />
        <Kpi label="New identities" value={p.period.newIdentities} />
        <Kpi label="Returning identities" value={p.period.returningIdentities} tip="Active in the range but created before it." />
        <Kpi label="Peak concurrent" value={p.peakConcurrent?.players ?? null} foot={p.peakConcurrent ? dateTime(p.peakConcurrent.at, timezone) : undefined} />
        <Kpi label="Avg. session" value={p.period.averageSessionSeconds} format={duration} foot={p.period.sessions !== null ? `${number(p.period.sessions)} sessions` : undefined} />
        <Kpi label="Matches per active player" value={p.matchesPerActivePlayer} format={v => v.toFixed(2)} tip="Match participations divided by distinct participating identities. Per-session counts are not available because sessions and identities cannot be reliably linked." />
      </div>
      <Section title="Retention">
        <div className="a-grid three">{p.retention.map(r => <Card key={r.day} title={`Day ${r.day} retention`} tip={`Identities created in the range that were active again exactly ${r.day} day(s) later (local days). Only cohorts whose day ${r.day} has fully passed are counted.`}>
          <div className="a-kpi-value">{r.rate === null ? <span className="a-kpi-value unavailable">Not enough data</span> : percent(r.rate)}</div>
          <p className="a-faint" style={{ margin: "6px 0 0", fontSize: 12 }}>{r.cohort ? `${number(r.retained)} of ${number(r.cohort)} identities` : r.note ?? "No identities in the eligible cohort."}</p>
        </Card>)}</div>
      </Section>
    </>}</Async>
    <Section title="Trends">
      <Async state={overview} rows={5}>{o => <div className="a-grid two">
        <ChartFrame title="Daily active identities" rows={o.dailyActive} columns={[dateColumn, numColumn("activeIdentities", "Active")]}><TrendChart data={o.dailyActive} series={[{ key: "activeIdentities", label: "Active identities", color: "var(--series-1)" }]} /></ChartFrame>
        <ChartFrame title="New vs returning" series={[{ key: "newIdentities", label: "New", color: "var(--series-1)" }, { key: "returningIdentities", label: "Returning", color: "var(--series-2)" }]} rows={o.newVsReturning} columns={[dateColumn, numColumn("newIdentities", "New"), numColumn("returningIdentities", "Returning")]}>
          <TrendChart data={o.newVsReturning} series={[{ key: "newIdentities", label: "New", color: "var(--series-1)" }, { key: "returningIdentities", label: "Returning", color: "var(--series-2)" }]} /></ChartFrame>
        <ChartFrame title="Peak concurrent players" rows={o.peakConcurrent} columns={[dateColumn, numColumn("peakOnline", "Peak")]}><TrendChart kind="area" data={o.peakConcurrent} series={[{ key: "peakOnline", label: "Peak online", color: "var(--series-2)" }]} /></ChartFrame>
        <ChartFrame title="Activity by weekday and hour" tip={o.hourly.definition} rows={o.hourly.heatmap.filter(c => c.events > 0)} columns={[{ key: "day", label: "Day" }, { key: "hour", label: "Hour" }, numColumn("events", "Events")]}>
          {o.hourly.hasData ? <Heatmap cells={o.hourly.heatmap} /> : <EmptyState title="No activity in this range" />}</ChartFrame>
      </div>}</Async>
    </Section>
  </>;
}

function GamesTab({ q }: { q: string }) {
  const games = useAdminQuery<GameStats[]>(`/analytics/games${q}`);
  return <Async state={games} rows={6}>{g => <>
    <DataTable caption="Per-game analytics" rowKey={r => r.gameType} rows={g} columns={[
      { key: "game", header: "Game", render: r => <span style={{ display: "inline-flex", gap: 8, alignItems: "center" }}><span className="a-swatch" style={{ background: GAMES[r.gameType]?.color }} />{r.game}</span> },
      { key: "rooms", header: "Rooms created", numeric: true, render: r => number(r.roomsCreated) },
      { key: "started", header: "Started", numeric: true, render: r => number(r.matchesStarted) },
      { key: "completed", header: "Completed", numeric: true, render: r => number(r.matchesCompleted) },
      { key: "completion", header: "Completion", numeric: true, render: r => percent(r.completionRate) },
      { key: "abandon", header: "Abandonment", numeric: true, render: r => percent(r.abandonmentRate) },
      { key: "rematch", header: "Rematch", numeric: true, render: r => percent(r.rematchRate) },
      { key: "duration", header: "Avg. duration", numeric: true, render: r => duration(r.averageDurationSeconds) },
      { key: "players", header: "Avg. players", numeric: true, render: r => number(r.averagePlayersPerMatch, 1) },
      { key: "peak", header: "Peak concurrent", numeric: true, render: r => number(r.peakConcurrentPlayers) },
    ]} />
    <p className="a-note">Completion, abandonment and rematch rates use matches started in the range (cohort); “Completed” counts every match that finished in the range, including history before instrumentation. Rematch rate: completed matches followed by a rematch in the same room within 30 minutes.</p>
    {g.filter(x=>x.gameType==="CODE_BREAKER").map(x=><Card key={x.gameType} title="Code Breaker / deduction outcomes"><div className="a-grid kpis"><Kpi label="Average guesses / completed match" value={x.averageGuesses??null}/><Kpi label="Draw rate" value={percent(x.drawRate)}/><Kpi label="Forfeit rate" value={percent(x.forfeitRate)}/></div><p className="a-note">{x.difficultyDistribution?.map(d=>`${d.difficulty}: ${d.matches} matches`).join(" / ")||"No completed Code Breaker matches in this period."}</p></Card>)}
    <div className="a-grid two a-section">
      <ChartFrame title="Matches started by game" rows={g} columns={[{ key: "game", label: "Game" }, numColumn("matchesStarted", "Started")]}><BarList items={g.map(x => ({ label: x.game, value: x.matchesStarted, color: GAMES[x.gameType]?.color }))} /></ChartFrame>
      <ChartFrame title="Completion rate by game" rows={g} columns={[{ key: "game", label: "Game" }, { key: "completionRate", label: "Completion", format: v => percent(v as number | null) }]}>
        <BarList max={1} valueFormat={v => percent(v)} items={g.map(x => ({ label: x.game, value: x.completionRate, color: GAMES[x.gameType]?.color }))} /></ChartFrame>
    </div>
  </>}</Async>;
}

function AcquisitionTab({ q }: { q: string }) {
  const a = useAdminQuery<Acquisition>(`/analytics/acquisition${q}`);
  const deviceColors = ["var(--series-1)", "var(--series-2)", "var(--series-3)", "var(--series-4)"];
  return <Async state={a} rows={6}>{d => <>
    {!d.instrumentedSince && <EmptyState title="No visits recorded yet">Website analytics start once the updated frontend is deployed.</EmptyState>}
    <div className="a-grid kpis">
      <Kpi label="Visits" value={d.visits} tip="Distinct browser sessions with a page view." />
      <Kpi label="Page views" value={d.pageViews} />
      <Kpi label="Game page views" value={d.gamePageViews} />
      <Kpi label="Rooms created" value={d.roomsCreated} />
      <Kpi label="Room joins" value={d.roomJoins} />
      <Kpi label="Invites shared" value={d.invitationsShared} tip="Invite links copied or shared from a room." />
      <Kpi label="Invites opened" value={d.invitationsOpened} tip="Room links opened by a browser that had no seat in that room." />
      <Kpi label="Invites converted" value={d.invitationsJoined} tip="Opened invitations followed by joining that room in the same browser session." />
    </div>
    <div className="a-grid two a-section">
      <ChartFrame title="Traffic sources" tip="Referring site (host only) of sessions; direct visits have no referrer." rows={d.referrers} columns={[{ key: "label", label: "Source" }, numColumn("value", "Sessions")]}>
        {d.referrers.length ? <BarList items={d.referrers.map(r => ({ ...r, color: "var(--series-1)" }))} /> : <EmptyState title="No visits in this range" />}</ChartFrame>
      <ChartFrame title="Campaigns (utm_source)" rows={d.campaigns} columns={[{ key: "label", label: "Campaign" }, numColumn("value", "Sessions")]}>
        {d.campaigns.length ? <BarList items={d.campaigns.map(r => ({ ...r, color: "var(--series-2)" }))} /> : <EmptyState title="No tagged campaign traffic" />}</ChartFrame>
      <ChartFrame title="Devices" rows={d.devices} columns={[{ key: "label", label: "Device" }, numColumn("value", "Sessions")]}>
        {d.devices.length ? <Donut data={d.devices} colors={deviceColors} /> : <EmptyState title="No visits in this range" />}</ChartFrame>
      <ChartFrame title="Browsers" rows={d.browsers} columns={[{ key: "label", label: "Browser" }, numColumn("value", "Sessions")]}>
        {d.browsers.length ? <BarList items={d.browsers.map(r => ({ ...r, color: "var(--series-2)" }))} /> : <EmptyState title="No visits in this range" />}</ChartFrame>
      <ChartFrame title="Game page visits" rows={d.gamePagesByGame} columns={[{ key: "label", label: "Game" }, numColumn("value", "Views")]}>
        {d.gamePagesByGame.length ? <BarList items={d.gamePagesByGame.map(r => ({ ...r, color: Object.values(GAMES).find(g => g.name === r.label)?.color }))} /> : <EmptyState title="No game page views" />}</ChartFrame>
      <Card title="Geography"><EmptyState title="Not collected">{d.geography.note}</EmptyState></Card>
    </div>
  </>}</Async>;
}

function FunnelTab({ q }: { q: string }) {
  const f = useAdminQuery<FunnelData>(`/analytics/funnel${q}`);
  return <Async state={f} rows={6}>{d => <Card title="Conversion funnel" description="Website visit → game page → room → match started → completed → rematch">
    <Funnel stages={d.stages} />
    <p className="a-note">{d.note}</p>
  </Card>}</Async>;
}
