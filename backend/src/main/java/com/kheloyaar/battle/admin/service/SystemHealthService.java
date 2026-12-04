package com.kheloyaar.battle.admin.service;

import com.kheloyaar.battle.game.GameScheduler;
import com.kheloyaar.battle.platform.LiveRoomService;
import com.kheloyaar.battle.platform.analytics.AnalyticsRecorder;
import com.kheloyaar.battle.platform.observability.ErrorSummaryService;
import com.kheloyaar.battle.platform.observability.RequestObservabilityFilter;
import com.kheloyaar.battle.websocket.GameSocketController;
import com.kheloyaar.battle.websocket.RoomChannelInterceptor;
import io.micrometer.core.instrument.MeterRegistry;
import java.lang.management.ManagementFactory;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.info.BuildProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Operational metrics read in-process from Micrometer and the application's own counters. Nothing here exposes
 * environment variables, configuration values, credentials, heap dumps or tokens. Metrics that are not available in
 * this deployment are returned as null and labelled as such by the dashboard.
 */
@Service
public class SystemHealthService {
    private final MeterRegistry meters;
    private final JdbcTemplate jdbc;
    private final LiveRoomService live;
    private final GameScheduler scheduler;
    private final RoomChannelInterceptor sockets;
    private final GameSocketController commands;
    private final RequestObservabilityFilter requests;
    private final AnalyticsRecorder analytics;
    private final ErrorSummaryService errors;
    private final ObjectProvider<HealthEndpoint> health;
    private final ObjectProvider<BuildProperties> build;
    private final String environment;
    private final Clock clock;

    public SystemHealthService(MeterRegistry meters, JdbcTemplate jdbc, LiveRoomService live, GameScheduler scheduler, RoomChannelInterceptor sockets,
            GameSocketController commands, RequestObservabilityFilter requests, AnalyticsRecorder analytics, ErrorSummaryService errors,
            ObjectProvider<HealthEndpoint> health, ObjectProvider<BuildProperties> build, @Value("${app.environment:local}") String environment, Clock clock) {
        this.meters = meters; this.jdbc = jdbc; this.live = live; this.scheduler = scheduler; this.sockets = sockets; this.commands = commands;
        this.requests = requests; this.analytics = analytics; this.errors = errors; this.health = health; this.build = build; this.environment = environment; this.clock = clock;
    }

    private Double gauge(String name, String... tags) {
        var g = meters.find(name).tags(tags).gauges();
        if (g.isEmpty()) return null;
        double sum = 0; for (var x : g) { double v = x.value(); if (!Double.isNaN(v)) sum += v; }
        return sum;
    }
    private Double counter(String name, String... tags) {
        var c = meters.find(name).tags(tags).counters();
        var f = meters.find(name).tags(tags).functionCounters();
        if (c.isEmpty() && f.isEmpty()) return null;
        double sum = 0; for (var x : c) sum += x.count(); for (var x : f) sum += x.count();
        return sum;
    }

    /** Quick status used by the dashboard header and overview widget. */
    public Map<String,Object> summary() {
        var map = new LinkedHashMap<String,Object>();
        String status = "UNKNOWN";
        try { var h = health.getIfAvailable(); if (h != null) status = h.health().getStatus().getCode(); } catch (RuntimeException ignored) {}
        map.put("status", status);
        map.put("database", databaseUp());
        map.put("uptimeSeconds", ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
        var heapUsed = gauge("jvm.memory.used", "area", "heap"); var heapMax = gauge("jvm.memory.max", "area", "heap");
        map.put("heapUsedRatio", heapUsed == null || heapMax == null || heapMax <= 0 ? null : heapUsed / heapMax);
        map.put("recentErrors", errors.recent("ERROR", null, clock.instant().minus(Duration.ofHours(24)), 200).size());
        var stats = requests.stats(300);
        map.put("serverErrorRate", stats.serverErrorRate());
        map.put("p95Ms", stats.p95Ms());
        return map;
    }

    private boolean databaseUp() {
        try { return Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class)); } catch (RuntimeException e) { return false; }
    }

    public Map<String,Object> metrics() {
        var result = new LinkedHashMap<String,Object>();
        result.put("sampledAt", clock.instant());
        var runtime = ManagementFactory.getRuntimeMXBean();
        var app = new LinkedHashMap<String,Object>();
        var b = build.getIfAvailable();
        app.put("version", b == null ? null : b.getVersion());
        app.put("buildTime", b == null ? null : b.getTime());
        app.put("environment", environment);
        app.put("startedAt", Instant.ofEpochMilli(runtime.getStartTime()));
        app.put("uptimeSeconds", runtime.getUptime() / 1000);
        app.put("javaVersion", Runtime.version().feature());
        app.put("heapUsedBytes", gauge("jvm.memory.used", "area", "heap"));
        app.put("heapMaxBytes", gauge("jvm.memory.max", "area", "heap"));
        app.put("nonHeapUsedBytes", gauge("jvm.memory.used", "area", "nonheap"));
        app.put("processCpu", gauge("process.cpu.usage"));
        app.put("systemCpu", gauge("system.cpu.usage"));
        app.put("availableProcessors", Runtime.getRuntime().availableProcessors());
        app.put("liveThreads", gauge("jvm.threads.live"));
        app.put("peakThreads", gauge("jvm.threads.peak"));
        var gc = meters.find("jvm.gc.pause").timers();
        long gcCount = 0; double gcMs = 0, gcMax = 0;
        for (var t : gc) { gcCount += t.count(); gcMs += t.totalTime(java.util.concurrent.TimeUnit.MILLISECONDS); gcMax = Math.max(gcMax, t.max(java.util.concurrent.TimeUnit.MILLISECONDS)); }
        app.put("gcPauses", gc.isEmpty() ? null : gcCount);
        app.put("gcPauseTotalMs", gc.isEmpty() ? null : gcMs);
        app.put("gcPauseRecentMaxMs", gc.isEmpty() ? null : gcMax);
        result.put("application", app);

        var db = new LinkedHashMap<String,Object>();
        db.put("up", databaseUp());
        db.put("activeConnections", gauge("hikaricp.connections.active"));
        db.put("idleConnections", gauge("hikaricp.connections.idle"));
        db.put("pendingThreads", gauge("hikaricp.connections.pending"));
        db.put("maxConnections", gauge("hikaricp.connections.max"));
        var active = gauge("hikaricp.connections.active"); var max = gauge("hikaricp.connections.max");
        db.put("utilization", active == null || max == null || max == 0 ? null : active / max);
        db.put("acquisitionTimeouts", counter("hikaricp.connections.timeout"));
        result.put("database", db);

        var api = new LinkedHashMap<String,Object>();
        var five = requests.stats(300);
        api.put("window", "Last 5 minutes (up to " + 8192 + " most recent requests)");
        api.put("last5Minutes", five);
        api.put("last1Minute", requests.stats(60));
        result.put("api", api);

        var ws = new LinkedHashMap<String,Object>();
        var snapshot = live.snapshot();
        ws.put("activeSessions", sockets.activeSessions());
        ws.put("playerConnections", snapshot.playerConnections());
        ws.put("uniqueConnectedPlayers", snapshot.onlinePlayers());
        ws.put("acceptedConnections", sockets.acceptedConnections());
        ws.put("rejectedConnections", sockets.rejectedConnections());
        ws.put("disconnects", counter("kheloyaar.websocket.disconnects"));
        ws.put("reconnects", counter("kheloyaar.websocket.joins", "kind", "reconnect"));
        ws.put("rejectedCommands", commands.rejectedCommands());
        ws.put("failedCommands", commands.failedCommands());
        ws.put("countersSince", Instant.ofEpochMilli(runtime.getStartTime()));
        result.put("websocket", ws);

        var games = new LinkedHashMap<String,Object>();
        games.put("activeRooms", snapshot.rooms());
        games.put("lobbyRooms", snapshot.lobbyRooms());
        games.put("playingRooms", snapshot.playingRooms());
        games.put("finishedRooms", snapshot.finishedRooms());
        games.put("pendingScheduledTasks", scheduler.pendingTasks());
        games.put("completedScheduledTasks", scheduler.completedTasks());
        games.put("failedScheduledSteps", counter("kheloyaar.scheduler.failures"));
        games.put("roomsClosedEmpty", counter("kheloyaar.rooms.closed", "reason", "EMPTY"));
        games.put("roomsClosedIdle", counter("kheloyaar.rooms.closed", "reason", "IDLE"));
        games.put("roomsClosedByAdmin", counter("kheloyaar.rooms.closed", "reason", "ADMIN_CLOSED"));
        games.put("matchesAbandoned", counter("kheloyaar.matches.ended", "outcome", "ABANDONED"));
        games.put("gameProcessingErrors", errors.recent("ERROR", "game", null, 200).stream().mapToLong(ErrorSummaryService.ErrorGroup::occurrences).sum()
                + errors.recent("ERROR", "dots", null, 200).stream().mapToLong(ErrorSummaryService.ErrorGroup::occurrences).sum());
        games.put("analyticsPipeline", analytics.health());
        result.put("games", games);

        result.put("hosting", Map.of("railwayMetrics", false, "note", "Railway platform metrics (container CPU/memory, egress) are not integrated; no Railway API credentials are configured. Use the Railway dashboard for host-level metrics and full logs."));
        return result;
    }
}
