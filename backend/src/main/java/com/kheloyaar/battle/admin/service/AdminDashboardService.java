package com.kheloyaar.battle.admin.service;

import com.kheloyaar.battle.admin.audit.AuditService;
import com.kheloyaar.battle.platform.LiveRoomService;
import com.kheloyaar.battle.platform.observability.ErrorSummaryService;
import com.kheloyaar.battle.platform.reports.ReportService;
import com.kheloyaar.battle.websocket.RoomChannelInterceptor;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;

/**
 * The overview page. Live values come from in-memory room state; "today" values are measured from local midnight in
 * the selected timezone. Comparisons are against yesterday up to the same time of day, and only when analytics
 * instrumentation already covered that earlier period — otherwise no percentage change is shown.
 */
@Service
public class AdminDashboardService {
    private final LiveRoomService live;
    private final RoomChannelInterceptor sockets;
    private final AdminAnalyticsService analytics;
    private final AdminMatchService matches;
    private final AdminRoomService rooms;
    private final ReportService reports;
    private final AuditService audit;
    private final ErrorSummaryService errors;
    private final SystemHealthService system;
    private final RevenueService revenue;
    private final Clock clock;

    public AdminDashboardService(LiveRoomService live, RoomChannelInterceptor sockets, AdminAnalyticsService analytics, AdminMatchService matches,
            AdminRoomService rooms, ReportService reports, AuditService audit, ErrorSummaryService errors, SystemHealthService system, RevenueService revenue, Clock clock) {
        this.live = live; this.sockets = sockets; this.analytics = analytics; this.matches = matches; this.rooms = rooms; this.reports = reports;
        this.audit = audit; this.errors = errors; this.system = system; this.revenue = revenue; this.clock = clock;
    }

    /** Live counters only (cheap; polled every 10 seconds). */
    public Map<String,Object> live() {
        var s = live.snapshot();
        var map = new LinkedHashMap<String,Object>();
        map.put("at", s.at());
        map.put("onlinePlayers", s.onlinePlayers());
        map.put("websocketConnections", sockets.activeSessions());
        map.put("activeRooms", s.rooms());
        map.put("lobbyRooms", s.lobbyRooms());
        map.put("playingRooms", s.playingRooms());
        map.put("finishedRooms", s.finishedRooms());
        map.put("perGame", s.perGame());
        return map;
    }

    public Map<String,Object> overview(AdminAnalyticsService.Range range) {
        var zone = range.zone();
        var now = clock.instant();
        var todayStart = LocalDate.now(clock.withZone(zone)).atStartOfDay(zone).toInstant();
        var yesterdayStart = todayStart.minus(Duration.ofDays(1));
        var sameTimeYesterday = now.minus(Duration.ofDays(1));
        var today = analytics.period(todayStart, now);
        var yesterday = analytics.period(yesterdayStart, sameTimeYesterday);
        boolean comparable = analytics.coversPeriod(yesterdayStart);

        var kpis = new LinkedHashMap<String,Object>();
        kpis.put("gamesStartedToday", kpi(today.matchesStarted(), comparable ? yesterday.matchesStarted() : null));
        kpis.put("gamesCompletedToday", kpi(today.matchesCompleted(), yesterday.matchesCompleted()));
        kpis.put("dailyActivePlayers", kpi(today.activeIdentities(), comparable ? yesterday.activeIdentities() : null));
        kpis.put("newIdentitiesToday", kpi(today.newIdentities(), analytics.coversPeriod(yesterdayStart) ? yesterday.newIdentities() : null));
        kpis.put("returningIdentitiesToday", kpi(today.returningIdentities(), comparable ? yesterday.returningIdentities() : null));
        kpis.put("averageSessionSeconds", kpi(today.averageSessionSeconds(), comparable ? yesterday.averageSessionSeconds() : null));
        kpis.put("completionRate", kpi(today.completionRate(), comparable ? yesterday.completionRate() : null));
        var ads = revenue.summary(zone).get("adsense");
        kpis.put("estimatedAdRevenueToday", ads instanceof Map<?,?> m && Boolean.TRUE.equals(m.get("configured")) && m.get("today") != null
                ? Map.of("value", m.get("today"), "currency", String.valueOf(m.get("currency")), "estimated", true) : Map.of("value", "UNAVAILABLE", "note", "AdSense reporting is not configured."));

        var result = new LinkedHashMap<String,Object>();
        result.put("generatedAt", now);
        result.put("timezone", zone.getId());
        result.put("comparisonBasis", comparable ? "Yesterday up to the same time of day" : "No comparison: analytics did not cover yesterday yet");
        result.put("live", live());
        result.put("kpis", kpis);
        result.put("charts", analytics.overview(range));
        result.put("recentMatches", matches.search(null, null, null, null, null, "completed_desc", 0, 6).items());
        result.put("recentRooms", rooms.list(null, null, null, null, null, "created_desc", 0, 6).items());
        result.put("recentReports", reports.search(null, null, null, null, null, null, null, null, null, null, 0, 6).items());
        result.put("reportCounts", reports.counts());
        result.put("recentAdminActions", audit.search(null, null, null, null, null, null, null, false, 0, 6).items());
        result.put("system", system.summary());
        result.put("recentErrors", errors.recent("ERROR", null, now.minus(Duration.ofDays(1)), 6));
        return result;
    }

    /** value plus previous value and relative change; change is null when there is no valid comparison. */
    static Map<String,Object> kpi(Number value, Number previous) {
        var map = new LinkedHashMap<String,Object>();
        map.put("value", value == null ? "UNAVAILABLE" : value);
        map.put("previous", previous);
        Double change = null;
        if (value != null && previous != null && previous.doubleValue() != 0) change = (value.doubleValue() - previous.doubleValue()) / Math.abs(previous.doubleValue());
        map.put("change", change);
        return map;
    }
}
