package com.kheloyaar.battle.platform;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.dots.model.DotsSettings;
import com.kheloyaar.battle.platform.PlatformConfigService.GameStatus;
import com.kheloyaar.battle.platform.analytics.AnalyticsRecorder;
import com.kheloyaar.battle.platform.moderation.BanService;
import com.kheloyaar.battle.player.Player;
import com.kheloyaar.battle.room.ManagedRoom;
import com.kheloyaar.battle.room.RoomSettings;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Production implementation of {@link PlatformHooks}: availability, bans, limits, analytics and counters. */
@Component
public class PlatformHooksImpl implements PlatformHooks {
    private final PlatformConfigService config;
    private final BanService bans;
    private final AnalyticsRecorder analytics;
    private final MeterRegistry meters;
    private final Clock clock;

    public PlatformHooksImpl(PlatformConfigService config, BanService bans, AnalyticsRecorder analytics, MeterRegistry meters, Clock clock) {
        this.config = config; this.bans = bans; this.analytics = analytics; this.meters = meters; this.clock = clock;
    }

    /** Players created without a guest identity reuse their room-member id; that is not a real identity. */
    public static UUID identity(Player p) { return p == null || p.guestId == null || p.guestId.equals(p.id) ? null : p.guestId; }

    // ---------------------------------------------------------------- enforcement
    public void requireAvailable(String gameType) {
        var platform = config.settings();
        if (platform.maintenanceMode())
            throw new GameException(HttpStatus.SERVICE_UNAVAILABLE, "PLATFORM_MAINTENANCE", platform.maintenanceMessage());
        if (GameCatalog.find(gameType).isEmpty()) return;
        var game = config.game(gameType);
        String name = GameCatalog.name(gameType);
        switch (game.status()) {
            case ENABLED -> {}
            case DISABLED -> throw new GameException(HttpStatus.SERVICE_UNAVAILABLE, "GAME_DISABLED", name + " is currently unavailable. Please try another game.");
            case COMING_SOON -> throw new GameException(HttpStatus.SERVICE_UNAVAILABLE, "GAME_COMING_SOON", name + " is coming soon.");
            case MAINTENANCE -> throw new GameException(HttpStatus.SERVICE_UNAVAILABLE, "GAME_MAINTENANCE",
                    game.maintenanceMessage() != null ? game.maintenanceMessage() : name + " is under maintenance. Matches already in progress can finish.");
        }
    }

    @Override public void beforeCreate(String gameType, UUID guestId, Object settings) {
        requireAvailable(gameType);
        bans.requireNotBanned(guestId);
        beforeSettings(gameType, settings);
    }

    @Override public void beforeJoin(String gameType, UUID guestId) {
        requireAvailable(gameType);
        bans.requireNotBanned(guestId);
    }

    @Override public void beforeStart(String gameType, Collection<Player> players) {
        requireAvailable(gameType);
        for (var p : players) if (!p.left && bans.isBanned(identity(p)))
            throw GameException.bad("PLAYER_RESTRICTED", "A player in this room is restricted and must leave before the match can start.");
    }

    @Override public void beforeConnect(String gameType, Player player) { bans.requireNotBanned(identity(player)); }

    @Override public void beforeSettings(String gameType, Object settings) {
        if (GameCatalog.find(gameType).isEmpty() || settings == null) return;
        if(settings instanceof com.kheloyaar.battle.codebreaker.model.CodeSettings c){
            var difficulties=config.allowed(gameType,"allowedDifficulties");var timers=config.allowed(gameType,"allowedTurnSeconds");
            if((!difficulties.isEmpty()&&!difficulties.contains(c.difficulty().name()))||(!timers.isEmpty()&&!timers.contains(c.turnSeconds())))throw GameException.bad("SETTING_UNAVAILABLE","Choose an available difficulty and timer.");return;
        }
        if (settings instanceof DotsSettings d) {
            var sizes = config.allowed(gameType, "allowedBoardSizes");
            var timers = config.allowed(gameType, "allowedTurnSeconds");
            if (!sizes.isEmpty() && (!sizes.contains(d.rows()) || !sizes.contains(d.columns())))
                throw GameException.bad("SETTING_UNAVAILABLE", "That board size is not available right now. Choose one of the offered sizes.");
            if (!timers.isEmpty() && !timers.contains(d.turnSeconds()))
                throw GameException.bad("SETTING_UNAVAILABLE", "That turn timer is not available right now.");
            return;
        }
        if (settings instanceof com.kheloyaar.battle.uttt.model.UtttSettings u) {
            var timers = config.allowed(gameType, "allowedTurnSeconds");
            if (!timers.isEmpty() && !timers.contains(u.turnSeconds()))
                throw GameException.bad("SETTING_UNAVAILABLE", "That turn timer is not available right now.");
            return;
        }
        Integer maxPlayers = null; String difficulty = null;
        if (settings instanceof RoomSettings s) maxPlayers = s.maxPlayers();
        else if (settings instanceof com.kheloyaar.battle.maths.model.MathsSettings m) { maxPlayers = m.maxPlayers(); difficulty = m.difficulty().name(); }
        else if (settings instanceof com.kheloyaar.battle.rapidfire.model.RapidFireSettings r) { maxPlayers = r.maxPlayers(); difficulty = r.difficulty().name(); }
        if (maxPlayers != null && maxPlayers > config.capacityLimit(gameType))
            throw GameException.bad("CAPACITY_LIMIT", "Rooms for this game currently allow at most " + config.capacityLimit(gameType) + " players.");
        var difficulties = config.allowed(gameType, "allowedDifficulties");
        if (difficulty != null && !difficulties.isEmpty() && !difficulties.contains(difficulty))
            throw GameException.bad("SETTING_UNAVAILABLE", "That difficulty is not available right now.");
    }

    // ---------------------------------------------------------------- runtime limits
    @Override public int reconnectSeconds(int configured) { return config.settings().reconnectGraceSeconds(); }
    @Override public int emptyRoomSeconds(int configured) { return config.settings().emptyRoomSeconds(); }
    @Override public int roomIdleSeconds(int configured) { return config.settings().roomIdleSeconds(); }

    // ---------------------------------------------------------------- lifecycle analytics
    @Override public void roomCreated(ManagedRoom room, Player host) {
        analytics.touch(identity(host), host.name, host.avatar);
        analytics.server("ROOM_CREATED", identity(host), room.gameType(), room.roomCode(), null, Map.of());
        meters.counter("kheloyaar.rooms.created", "game", room.gameType()).increment();
    }
    @Override public void playerJoined(ManagedRoom room, Player p) {
        analytics.touch(identity(p), p.name, p.avatar);
        analytics.server("ROOM_JOINED", identity(p), room.gameType(), room.roomCode(), null, Map.of());
    }
    @Override public void playerLeft(ManagedRoom room, Player p) {
        analytics.server("ROOM_LEFT", identity(p), room.gameType(), room.roomCode(), room.currentMatchId(), Map.of());
    }
    @Override public void playerConnected(ManagedRoom room, Player p, boolean reconnect) {
        analytics.touch(identity(p), null, null);
        meters.counter("kheloyaar.websocket.joins", "kind", reconnect ? "reconnect" : "initial").increment();
        if (reconnect) analytics.server("PLAYER_RECONNECTED", identity(p), room.gameType(), room.roomCode(), room.currentMatchId(), Map.of());
    }
    @Override public void playerDisconnected(ManagedRoom room, Player p) {
        meters.counter("kheloyaar.websocket.disconnects").increment();
        analytics.server("PLAYER_DISCONNECTED", identity(p), room.gameType(), room.roomCode(), room.currentMatchId(), Map.of());
    }
    @Override public void matchStarted(ManagedRoom room, UUID matchId, boolean rematch) {
        long players = room.members().values().stream().filter(p -> !p.left).count();
        analytics.server("MATCH_STARTED", null, room.gameType(), room.roomCode(), matchId, Map.of("players", players, "rematch", rematch));
        if (rematch) analytics.server("REMATCH_STARTED", null, room.gameType(), room.roomCode(), matchId, Map.of());
        // One row per identified participant lets funnels and per-identity activity correlate reliably.
        for (var p : room.members().values()) if (!p.left && identity(p) != null)
            analytics.server("MATCH_PARTICIPANT", identity(p), room.gameType(), room.roomCode(), matchId, Map.of("rematch", rematch));
        meters.counter("kheloyaar.matches.started", "game", room.gameType()).increment();
    }
    @Override public void matchEnded(ManagedRoom room, UUID matchId, String outcome, String reason, Instant startedAt) {
        var meta = new HashMap<String,Object>();
        meta.put("reason", reason == null ? "UNKNOWN" : reason);
        if (startedAt != null) meta.put("durationSeconds", Duration.between(startedAt, clock.instant()).toSeconds());
        analytics.server("MATCH_" + outcome, null, room.gameType(), room.roomCode(), matchId, meta);
        meters.counter("kheloyaar.matches.ended", "game", room.gameType(), "outcome", outcome).increment();
    }
    @Override public void roomClosed(ManagedRoom room, String reason) {
        analytics.server("ROOM_CLOSED", null, room.gameType(), room.roomCode(), null, Map.of("reason", reason));
        meters.counter("kheloyaar.rooms.closed", "reason", reason).increment();
    }
    @Override public void scheduledStepFailed(ManagedRoom room) {
        meters.counter("kheloyaar.scheduler.failures", "game", room.gameType()).increment();
    }

    public GameStatus status(String gameType) { return GameCatalog.find(gameType).isPresent() ? config.game(gameType).status() : GameStatus.ENABLED; }
}
