package com.kheloyaar.battle.admin.service;

import com.kheloyaar.battle.admin.audit.AuditService;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.platform.*;
import com.kheloyaar.battle.platform.PlatformConfigService.GameStatus;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Game management driven by the {@link GameCatalog} registry: every registered game is listed automatically along
 * with only the settings its engine supports. Status and settings changes are persisted, enforced by the backend
 * for new rooms and matches (running matches finish normally) and audited.
 */
@Service
public class AdminGameService {
    private final PlatformConfigService config;
    private final LiveRoomService live;
    private final AdminAnalyticsService analytics;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public AdminGameService(PlatformConfigService config, LiveRoomService live, AdminAnalyticsService analytics, AuditService audit, JdbcTemplate jdbc, Clock clock) {
        this.config = config; this.live = live; this.analytics = analytics; this.audit = audit; this.jdbc = jdbc; this.clock = clock;
    }

    public List<Map<String,Object>> list(String tz) {
        var zone = analytics.zone(tz);
        var snapshot = live.snapshot();
        var todayStart = LocalDate.now(clock.withZone(zone)).atStartOfDay(zone).toInstant();
        var now = clock.instant();
        boolean instrumented = analytics.instrumentedAt() != null;
        var result = new ArrayList<Map<String,Object>>();
        for (var c : config.games()) {
            var def = GameCatalog.require(c.gameType());
            var row = new LinkedHashMap<String,Object>();
            row.put("gameType", c.gameType()); row.put("name", def.name()); row.put("slug", def.slug());
            row.put("status", c.status()); row.put("featured", c.featured()); row.put("displayOrder", c.displayOrder());
            row.put("maintenanceMessage", c.maintenanceMessage());
            var g = snapshot.perGame().get(c.gameType());
            row.put("activePlayers", g == null ? 0 : g.onlinePlayers());
            row.put("activeRooms", g == null ? 0 : g.rooms());
            row.put("playingRooms", g == null ? 0 : g.playingRooms());
            row.put("matchesStartedToday", instrumented ? jdbc.queryForObject("SELECT count(*) FROM analytics_events WHERE event_type='MATCH_STARTED' AND game_type=? AND occurred_at>=?", Long.class, c.gameType(), Timestamp.from(todayStart)) : null);
            row.put("matchesCompletedToday", jdbc.queryForObject("SELECT count(*) FROM game_sessions WHERE game_type=? AND status IN ('GAME_COMPLETED','COMPLETED') AND completed_at>=?", Long.class, c.gameType(), Timestamp.from(todayStart)));
            row.put("totalCompletedMatches", jdbc.queryForObject("SELECT count(*) FROM game_sessions WHERE game_type=? AND status IN ('GAME_COMPLETED','COMPLETED')", Long.class, c.gameType()));
            row.put("averageDurationSeconds", jdbc.queryForObject("SELECT avg(extract(epoch FROM completed_at-started_at)) FROM game_sessions WHERE game_type=? AND status IN ('GAME_COMPLETED','COMPLETED')", Double.class, c.gameType()));
            var stats = analytics.gameStats(c.gameType(), now.minus(Duration.ofDays(30)), now, instrumented);
            row.put("completionRate30d", stats.get("completionRate"));
            row.put("rematchRate30d", stats.get("rematchRate"));
            var lastEvent = jdbc.queryForObject("SELECT max(occurred_at) FROM analytics_events WHERE game_type=?", Timestamp.class, c.gameType());
            var lastMatch = jdbc.queryForObject("SELECT max(COALESCE(completed_at,started_at)) FROM game_sessions WHERE game_type=?", Timestamp.class, c.gameType());
            Instant last = null;
            for (var t : new Timestamp[]{lastEvent, lastMatch}) if (t != null && (last == null || t.toInstant().isAfter(last))) last = t.toInstant();
            for (var r : live.list()) if (r.gameType().equals(c.gameType()) && r.lastActivity() != null && (last == null || r.lastActivity().isAfter(last))) last = r.lastActivity();
            row.put("lastActivity", last);
            row.put("settings", c.settings());
            row.put("settingSpecs", def.settings());
            row.put("capacityLimit", def.quiz() ? config.capacityLimit(c.gameType()) : def.maxPlayers());
            result.add(row);
        }
        return result;
    }

    public PlatformConfigService.GameConfig updateStatus(String type, String status, Boolean featured, Integer order, String message, String reason) {
        GameCatalog.require(type);
        GameStatus next = null;
        if (status != null) {
            try { next = GameStatus.valueOf(status); } catch (IllegalArgumentException e) { throw GameException.bad("INVALID_STATUS", "Choose a supported availability status."); }
        }
        var before = config.game(type);
        try {
            var after = config.updateStatus(type, next, featured, order, message);
            String action = before.status() != after.status() ? switch (after.status()) {
                case ENABLED -> "GAME_ENABLED"; case DISABLED -> "GAME_DISABLED"; case MAINTENANCE -> "GAME_MAINTENANCE_ENABLED"; case COMING_SOON -> "GAME_MARKED_COMING_SOON";
            } : "GAME_DISPLAY_CHANGED";
            audit.success(action, "GAME", type, reason, view(before), view(after));
            return after;
        } catch (GameException e) {
            audit.record("GAME_STATUS_CHANGE", AuditService.currentActor(), "GAME", type, "FAILURE", e.getMessage(), view(before), null);
            throw e;
        }
    }

    public PlatformConfigService.GameConfig updateSettings(String type, Map<String,Object> changes, String reason) {
        GameCatalog.require(type);
        var before = config.game(type);
        try {
            var after = config.updateSettings(type, changes);
            audit.success("GAME_SETTINGS_CHANGED", "GAME", type, reason, before.settings(), after.settings());
            return after;
        } catch (GameException e) {
            audit.record("GAME_SETTINGS_CHANGED", AuditService.currentActor(), "GAME", type, "FAILURE", e.getMessage(), before.settings(), changes);
            throw e;
        }
    }

    private static Map<String,Object> view(PlatformConfigService.GameConfig c) {
        var m = new LinkedHashMap<String,Object>();
        m.put("status", c.status()); m.put("featured", c.featured()); m.put("displayOrder", c.displayOrder()); m.put("maintenanceMessage", c.maintenanceMessage());
        return m;
    }
}
