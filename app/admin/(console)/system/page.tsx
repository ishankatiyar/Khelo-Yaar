"use client";
import { useState } from "react";
import { query, useAdminQuery } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Badge, Banner, Card, DataTable, EmptyState, Kpi, PageHeader, RefreshStamp, Section, Select, StatusBadge } from "../../components/ui";
import { bytes, dateTime, duration, number, percent, relative } from "../../lib/format";
import type { ErrorGroup } from "../../lib/types";

type Stats = { sampled: number; requestsPerSecond: number; averageMs: number | null; p95Ms: number | null; p99Ms: number | null; clientErrorRate: number | null; serverErrorRate: number | null; totalRequests: number; total4xx: number; total5xx: number; windowFull: boolean };
type Metrics = {
  sampledAt: string;
  application: { version: string | null; buildTime: string | null; environment: string; startedAt: string; uptimeSeconds: number; javaVersion: number; heapUsedBytes: number | null; heapMaxBytes: number | null; nonHeapUsedBytes: number | null; processCpu: number | null; systemCpu: number | null; availableProcessors: number; liveThreads: number | null; peakThreads: number | null; gcPauses: number | null; gcPauseTotalMs: number | null; gcPauseRecentMaxMs: number | null };
  database: { up: boolean; activeConnections: number | null; idleConnections: number | null; pendingThreads: number | null; maxConnections: number | null; utilization: number | null; acquisitionTimeouts: number | null };
  api: { window: string; last5Minutes: Stats; last1Minute: Stats };
  websocket: { activeSessions: number; playerConnections: number; uniqueConnectedPlayers: number; acceptedConnections: number; rejectedConnections: number; disconnects: number | null; reconnects: number | null; rejectedCommands: number; failedCommands: number; countersSince: string };
  games: { activeRooms: number; lobbyRooms: number; playingRooms: number; finishedRooms: number; pendingScheduledTasks: number; completedScheduledTasks: number; failedScheduledSteps: number | null; roomsClosedEmpty: number | null; roomsClosedIdle: number | null; roomsClosedByAdmin: number | null; matchesAbandoned: number | null; gameProcessingErrors: number; analyticsPipeline: { queued: number; capacity: number; written: number; dropped: number; writeFailures: number } };
  hosting: { note: string };
};
const ms = (v: number | null) => v === null ? "No requests" : `${v.toFixed(1)} ms`;

export default function SystemPage() {
  const { timezone } = useAdmin();
  const m = useAdminQuery<Metrics>("/system/metrics", 20000);
  const [severity, setSeverity] = useState("ERROR"), [component, setComponent] = useState(""), [hours, setHours] = useState("24");
  const errors = useAdminQuery<{ scope: string; items: ErrorGroup[] }>(`/system/errors${query({ severity, component, hours })}`, 30000);
  return <>
    <PageHeader title="System health" description="In-process metrics from Spring Boot Actuator / Micrometer and the platform's own counters. Counters reset when the backend restarts." actions={<RefreshStamp at={m.updatedAt} onRefresh={m.refresh} live="20s" />} />
    <Async state={m} rows={10}>{d => <>
      {!d.database.up && <Banner tone="bad">The database is not reachable. Gameplay continues in memory, but results cannot be saved.</Banner>}
      <Section title="Application">
        <div className="a-grid kpis">
          <Kpi label="Uptime" value={d.application.uptimeSeconds} format={duration} foot={`since ${dateTime(d.application.startedAt, timezone)}`} />
          <Kpi label="Heap used" value={d.application.heapUsedBytes} format={bytes} foot={d.application.heapMaxBytes ? `of ${bytes(d.application.heapMaxBytes)}` : undefined} />
          <Kpi label="Non-heap used" value={d.application.nonHeapUsedBytes} format={bytes} />
          <Kpi label="Process CPU" value={d.application.processCpu} format="percent" foot={`${d.application.availableProcessors} cores`} />
          <Kpi label="Live threads" value={d.application.liveThreads} foot={d.application.peakThreads ? `peak ${d.application.peakThreads}` : undefined} />
          <Kpi label="GC pauses" value={d.application.gcPauses} foot={d.application.gcPauseTotalMs !== null ? `${number(d.application.gcPauseTotalMs)} ms total` : undefined} />
        </div>
        <Card className="a-section"><dl className="a-dl"><dt>Version</dt><dd>{d.application.version ?? "Unavailable"}{d.application.buildTime && <span className="a-faint"> · built {dateTime(d.application.buildTime, timezone)}</span>}</dd>
          <dt>Environment</dt><dd>{d.application.environment}</dd><dt>Java</dt><dd>{d.application.javaVersion}</dd><dt>System CPU</dt><dd>{percent(d.application.systemCpu)}</dd></dl></Card>
      </Section>
      <Section title="Database">
        <div className="a-grid kpis">
          <Kpi label="Connectivity" value={d.database.up ? 1 : 0} format={v => v ? "Up" : "Down"} />
          <Kpi label="Active connections" value={d.database.activeConnections} foot={d.database.maxConnections !== null ? `of ${d.database.maxConnections}` : undefined} />
          <Kpi label="Idle connections" value={d.database.idleConnections} />
          <Kpi label="Pool utilisation" value={d.database.utilization} format="percent" />
          <Kpi label="Waiting threads" value={d.database.pendingThreads} />
          <Kpi label="Acquisition timeouts" value={d.database.acquisitionTimeouts} />
        </div>
      </Section>
      <Section title="API">
        <div className="a-grid kpis">
          <Kpi label="Requests / s (5 min)" value={d.api.last5Minutes.requestsPerSecond} format={v => v.toFixed(2)} />
          <Kpi label="Average" value={d.api.last5Minutes.averageMs} format={v => `${v.toFixed(1)} ms`} />
          <Kpi label="p95" value={d.api.last5Minutes.p95Ms} format={v => `${v.toFixed(1)} ms`} />
          <Kpi label="p99" value={d.api.last5Minutes.p99Ms} format={v => `${v.toFixed(1)} ms`} />
          <Kpi label="4xx rate" value={d.api.last5Minutes.clientErrorRate} format="percent" />
          <Kpi label="5xx rate" value={d.api.last5Minutes.serverErrorRate} format="percent" />
        </div>
        <p className="a-stamp" style={{ marginTop: 8 }}>{d.api.window}{d.api.last5Minutes.windowFull ? " — window full, so the effective period is shorter" : ""}. Last minute: {number(d.api.last1Minute.sampled)} requests, p95 {ms(d.api.last1Minute.p95Ms)}. Since start: {number(d.api.last5Minutes.totalRequests)} requests, {number(d.api.last5Minutes.total5xx)} 5xx.</p>
      </Section>
      <Section title="WebSocket">
        <div className="a-grid kpis">
          <Kpi live label="Open sessions" value={d.websocket.activeSessions} />
          <Kpi live label="Unique connected players" value={d.websocket.uniqueConnectedPlayers} />
          <Kpi label="Rejected connects" value={d.websocket.rejectedConnections} foot={`${number(d.websocket.acceptedConnections)} accepted`} />
          <Kpi label="Disconnects" value={d.websocket.disconnects ?? 0} />
          <Kpi label="Reconnections" value={d.websocket.reconnects ?? 0} />
          <Kpi label="Failed commands" value={d.websocket.failedCommands} foot={`${number(d.websocket.rejectedCommands)} refused by game rules`} tip="Failed: unexpected server errors while processing a message. Refused: normal rule rejections (e.g. answer after time-up)." />
        </div>
        <p className="a-stamp" style={{ marginTop: 8 }}>Counters since {dateTime(d.websocket.countersSince, timezone)}.</p>
      </Section>
      <Section title="Game infrastructure">
        <div className="a-grid kpis">
          <Kpi live label="Active rooms" value={d.games.activeRooms} foot={`${d.games.lobbyRooms} lobby · ${d.games.playingRooms} playing`} />
          <Kpi label="Pending timers" value={d.games.pendingScheduledTasks} tip="Scheduled game steps (question deadlines, turn timers) waiting to fire." />
          <Kpi label="Failed game steps" value={d.games.failedScheduledSteps ?? 0} />
          <Kpi label="Game-processing errors" value={d.games.gameProcessingErrors} />
          <Kpi label="Matches abandoned" value={d.games.matchesAbandoned ?? 0} />
          <Kpi label="Rooms cleaned up" value={(d.games.roomsClosedEmpty ?? 0) + (d.games.roomsClosedIdle ?? 0)} foot={`${number(d.games.roomsClosedEmpty ?? 0)} empty · ${number(d.games.roomsClosedIdle ?? 0)} idle · ${number(d.games.roomsClosedByAdmin ?? 0)} by admin`} />
        </div>
        <Card className="a-section" title="Analytics pipeline"><dl className="a-dl"><dt>Queued</dt><dd>{number(d.games.analyticsPipeline.queued)} / {number(d.games.analyticsPipeline.capacity)}</dd>
          <dt>Written</dt><dd>{number(d.games.analyticsPipeline.written)}</dd><dt>Dropped</dt><dd>{d.games.analyticsPipeline.dropped ? <Badge tone="warn">{number(d.games.analyticsPipeline.dropped)}</Badge> : "0"}</dd><dt>Write failures</dt><dd>{number(d.games.analyticsPipeline.writeFailures)}</dd></dl></Card>
      </Section>
      <p className="a-note">{d.hosting.note}</p>
    </>}</Async>

    <Section title="Application errors">
      <div className="a-filters">
        <Select label="Severity" value={severity} onChange={setSeverity} options={[["ERROR", "Errors"], ["WARN", "Warnings"], ["", "All"]]} />
        <Select label="Component" value={component} onChange={setComponent} options={[["", "All"], ["game", "Quiz engine"], ["dots", "Dots & Boxes"], ["websocket", "WebSocket"], ["admin", "Admin"], ["platform", "Platform"], ["database", "Database"], ["framework", "Framework"]]} />
        <Select label="Window" value={hours} onChange={setHours} options={[["1", "Last hour"], ["24", "Last 24 hours"], ["168", "Last 7 days"]]} />
      </div>
      <Async state={errors} rows={5} isEmpty={d => d.items.length === 0} empty={<EmptyState title="No matching errors">{errors.data?.scope}</EmptyState>}>{d => <>
        <DataTable caption="Recent application errors" rowKey={e => e.fingerprint} rows={d.items} columns={[
          { key: "last", header: "Last seen", render: e => <span title={dateTime(e.lastSeen, timezone, true)}>{relative(e.lastSeen)}</span> },
          { key: "sev", header: "Severity", render: e => <StatusBadge value={e.severity} /> },
          { key: "cat", header: "Category", render: e => e.category },
          { key: "comp", header: "Component", render: e => e.component },
          { key: "msg", header: "Message (sanitised)", wrap: true, render: e => <span className="a-mono">{e.message}</span> },
          { key: "ctx", header: "Game / room", render: e => e.gameType || e.roomCode ? `${e.gameType ?? ""} ${e.roomCode ?? ""}` : "—" },
          { key: "id", header: "Request ID", render: e => e.correlationId ? <span className="a-mono">{e.correlationId.slice(0, 8)}</span> : "—" },
          { key: "n", header: "Count", numeric: true, render: e => number(e.occurrences) },
        ]} />
        <p className="a-note">{d.scope}</p>
      </>}</Async>
    </Section>
  </>;
}
