package com.kheloyaar.battle.platform.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.platform.LiveRoomService;
import com.kheloyaar.battle.platform.PlatformConfigService;
import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Once-a-minute live-load samples (for peak concurrency) and daily retention enforcement. */
@Component
public class AnalyticsMaintenance {
    private final JdbcTemplate jdbc;
    private final LiveRoomService live;
    private final PlatformConfigService config;
    private final ObjectMapper json;
    private final Clock clock;

    public AnalyticsMaintenance(JdbcTemplate jdbc, LiveRoomService live, PlatformConfigService config, ObjectMapper json, Clock clock) {
        this.jdbc = jdbc; this.live = live; this.config = config; this.json = json; this.clock = clock;
    }

    @Scheduled(fixedRate = 60_000, initialDelay = 30_000)
    public void sample() {
        try {
            var s = live.snapshot();
            var perGame = new java.util.LinkedHashMap<String,Object>();
            s.perGame().forEach((k, v) -> perGame.put(k, Map.of("rooms", v.rooms(), "playing", v.playingRooms(), "players", v.onlinePlayers())));
            jdbc.update("INSERT INTO platform_load_samples(sampled_at,online_players,websocket_connections,active_rooms,lobby_rooms,playing_rooms,per_game) VALUES(?,?,?,?,?,?,?::jsonb) ON CONFLICT(sampled_at) DO NOTHING",
                    Timestamp.from(clock.instant().truncatedTo(ChronoUnit.SECONDS)), s.onlinePlayers(), s.playerConnections(), s.rooms(), s.lobbyRooms(), s.playingRooms(), json.writeValueAsString(perGame));
        } catch (Exception e) {
            LoggerFactory.getLogger(getClass()).warn("Live load sample could not be recorded", e);
        }
    }

    /** Deletes analytics older than the configured retention window. Runs daily at 03:17 server time. */
    @Scheduled(cron = "0 17 3 * * *")
    public void enforceRetention() {
        try {
            var cutoff = Timestamp.from(clock.instant().minus(Duration.ofDays(config.settings().analyticsRetentionDays())));
            jdbc.update("DELETE FROM code_breaker_private_results p USING game_sessions s WHERE p.game_session_id=s.id AND s.completed_at<?",cutoff);
            int events = jdbc.update("DELETE FROM analytics_events WHERE occurred_at<?", cutoff);
            int samples = jdbc.update("DELETE FROM platform_load_samples WHERE sampled_at<?", cutoff);
            // Identities that expired long ago are no longer usable; drop their stored display names too.
            int identities = jdbc.update("DELETE FROM guest_identities WHERE expires_at<?", cutoff);
            LoggerFactory.getLogger(getClass()).info("Retention removed {} events, {} samples, {} expired identities", events, samples, identities);
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(getClass()).error("Analytics retention run failed", e);
        }
    }
}
