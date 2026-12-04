package com.kheloyaar.battle.platform;

import com.kheloyaar.battle.player.Player;
import com.kheloyaar.battle.room.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;

/**
 * Read-only view over every live room in every game (via the shared {@link RoomSupport} registry). Each room is
 * read under its own monitor, one at a time, so monitoring never holds more than one game lock and never mutates.
 * Responses deliberately omit session tokens, guest tokens and any question/answer content.
 */
@Service
public class LiveRoomService {
    public record PlayerSummary(UUID playerId, UUID guestId, String name, String avatar, boolean host, boolean connected, boolean ready,
            boolean left, int connections, Instant joinedAt, Instant disconnectedAt, Instant reconnectDeadline) {}
    public record RoomSummary(String roomCode, UUID roomId, String gameType, String gameName, String phase, String status,
            String hostName, int connectedPlayers, int members, int capacity, Instant createdAt, Instant lastActivity,
            UUID matchId, Instant matchStartedAt, Long matchDurationSeconds, String progress) {}
    public record RoomDetail(RoomSummary room, List<PlayerSummary> players, Object settings) {}
    public record GameLive(int rooms, int lobbyRooms, int playingRooms, int onlinePlayers) {}
    public record Snapshot(Instant at, int onlinePlayers, int playerConnections, int rooms, int lobbyRooms, int playingRooms, int finishedRooms,
            Map<String,GameLive> perGame) {}

    private final RoomSupport rooms;
    private final PlatformConfigService config;
    private final Clock clock;

    public LiveRoomService(RoomSupport rooms, PlatformConfigService config, Clock clock) { this.rooms = rooms; this.config = config; this.clock = clock; }

    private static Object identityKey(Player p) { var id = PlatformHooksImpl.identity(p); return id != null ? id : p.id; }

    public Snapshot snapshot() {
        var now = clock.instant();
        var online = new HashSet<Object>();
        int connections = 0, lobby = 0, playing = 0, finished = 0;
        var perGameOnline = new HashMap<String,Set<Object>>();
        var perGameRooms = new HashMap<String,int[]>();
        var entries = rooms.entries();
        for (var entry : entries) {
            var r = entry.room();
            synchronized (r) {
                if (!rooms.current(entry)) continue;
                String phase = r.phase();
                var counts = perGameRooms.computeIfAbsent(r.gameType(), k -> new int[3]);
                counts[0]++;
                if (phase.equals("LOBBY")) { lobby++; counts[1]++; } else if (phase.equals("PLAYING")) { playing++; counts[2]++; } else finished++;
                for (var p : r.members().values()) if (p.connected()) {
                    online.add(identityKey(p)); connections += p.sockets.size();
                    perGameOnline.computeIfAbsent(r.gameType(), k -> new HashSet<>()).add(identityKey(p));
                }
            }
        }
        var perGame = new TreeMap<String,GameLive>();
        for (var g : GameCatalog.all()) {
            var c = perGameRooms.getOrDefault(g.type(), new int[3]);
            perGame.put(g.type(), new GameLive(c[0], c[1], c[2], perGameOnline.getOrDefault(g.type(), Set.of()).size()));
        }
        int total = lobby + playing + finished;
        return new Snapshot(now, online.size(), connections, total, lobby, playing, finished, perGame);
    }

    private RoomSummary summarize(ManagedRoom r, Instant now) {
        var host = r.host() == null ? null : r.members().get(r.host());
        int connected = (int) r.members().values().stream().filter(Player::connected).count();
        int members = (int) r.members().values().stream().filter(p -> !p.left).count();
        var started = r.matchStartedAt();
        Long duration = started != null && r.phase().equals("PLAYING") ? Duration.between(started, now).toSeconds() : null;
        return new RoomSummary(r.roomCode(), r.access().roomId, r.gameType(), GameCatalog.name(r.gameType()), r.phase(), r.statusName(),
                host == null ? null : host.name, connected, members, r.capacity(), r.createdAt(), r.lastActivityAt(),
                r.currentMatchId(), started, duration, r.progress());
    }

    public List<RoomSummary> list() {
        var now = clock.instant();
        var result = new ArrayList<RoomSummary>();
        for (var entry : rooms.entries()) {
            var r = entry.room();
            synchronized (r) { if (rooms.current(entry)) result.add(summarize(r, now)); }
        }
        return result;
    }

    public Optional<RoomDetail> detail(String code) {
        var entry = rooms.find(code);
        if (entry.isEmpty()) return Optional.empty();
        var r = entry.get().room();
        var now = clock.instant();
        int grace = config.settings().reconnectGraceSeconds();
        synchronized (r) {
            if (!rooms.current(entry.get())) return Optional.empty();
            var players = r.members().values().stream().map(p -> new PlayerSummary(p.id, PlatformHooksImpl.identity(p), p.name, p.avatar,
                    p.id.equals(r.host()), p.connected(), p.ready, p.left, p.sockets.size(), p.joinedAt,
                    p.connected() || p.left ? null : p.disconnectedAt,
                    !p.connected() && !p.left && p.everConnected && p.disconnectedAt != null ? p.disconnectedAt.plusSeconds(grace) : null)).toList();
            return Optional.of(new RoomDetail(summarize(r, now), players, r.settingsSnapshot()));
        }
    }

    /** Rooms in which the given guest identity currently holds a seat. */
    public List<RoomSummary> roomsFor(UUID guestId) {
        var now = clock.instant();
        var result = new ArrayList<RoomSummary>();
        for (var entry : rooms.entries()) {
            var r = entry.room();
            synchronized (r) {
                if (rooms.current(entry) && r.members().values().stream().anyMatch(p -> !p.left && guestId.equals(PlatformHooksImpl.identity(p))))
                    result.add(summarize(r, now));
            }
        }
        return result;
    }

    public Set<UUID> onlineGuestIds() {
        var result = new HashSet<UUID>();
        for (var entry : rooms.entries()) {
            var r = entry.room();
            synchronized (r) { for (var p : r.members().values()) if (p.connected() && PlatformHooksImpl.identity(p) != null) result.add(p.guestId); }
        }
        return result;
    }

    /** Member ids (room-player ids) currently seated for a guest identity, keyed by room code. */
    public Map<String,List<UUID>> seatsFor(UUID guestId) {
        var result = new LinkedHashMap<String,List<UUID>>();
        for (var entry : rooms.entries()) {
            var r = entry.room();
            synchronized (r) {
                var ids = r.members().values().stream().filter(p -> !p.left && guestId.equals(PlatformHooksImpl.identity(p))).map(p -> p.id).toList();
                if (rooms.current(entry) && !ids.isEmpty()) result.put(r.roomCode(), ids);
            }
        }
        return result;
    }
}
