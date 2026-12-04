package com.kheloyaar.battle.admin.service;

import com.kheloyaar.battle.admin.dto.PageResult;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.platform.GameCatalog;
import com.kheloyaar.battle.platform.LiveRoomService;
import com.kheloyaar.battle.platform.moderation.BanService;
import com.kheloyaar.battle.platform.reports.ReportService;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Player management over anonymous guest identities. A guest identity is a browser credential, not a person: one
 * human may hold several (devices, cleared storage) and statistics only cover matches played since identity linkage
 * was recorded. No personal data beyond the chosen display name and avatar is stored.
 */
@Service
public class AdminPlayerService {
    /** Completed = reached the game's normal end. A "win" is a first-place finish, including a shared first place. */
    static final String COMPLETED = "('GAME_COMPLETED','COMPLETED')";

    public record PlayerRow(UUID guestId, String displayName, String avatar, Instant firstSeen, Instant lastActive, boolean online,
            long gamesPlayed, long gamesCompleted, long gamesWon, String currentRoom, String moderation, long reportsReceived) {}
    public record MatchRow(UUID matchId, String gameType, String roomCode, String status, Instant startedAt, Instant completedAt,
            String displayName, int score, int rank, int players) {}
    public record ActivityRow(String type, Instant occurredAt, String gameType, String roomCode, UUID matchId) {}
    public record Detail(PlayerRow profile, Instant identityExpiresAt, List<LiveRoomService.RoomSummary> currentRooms, List<MatchRow> matches,
            Map<String,Long> gamesByType, List<ActivityRow> activity, List<ReportService.Report> reports, List<BanService.Ban> moderationHistory) {}

    private final JdbcTemplate jdbc;
    private final LiveRoomService live;
    private final BanService bans;
    private final ReportService reports;
    private final Clock clock;

    public AdminPlayerService(JdbcTemplate jdbc, LiveRoomService live, BanService bans, ReportService reports, Clock clock) {
        this.jdbc = jdbc; this.live = live; this.bans = bans; this.reports = reports; this.clock = clock;
    }

    private static String uuidArray(Collection<UUID> ids) { return ids.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}")); }

    public PageResult<PlayerRow> search(String query, Boolean onlineOnly, Boolean bannedOnly, Integer activeWithinDays, String sort, int page, int size) {
        var online = live.onlineGuestIds();
        var banned = bans.activeGuestIds();
        var where = new StringBuilder(" WHERE 1=1"); var args = new ArrayList<Object>();
        if (query != null && !query.isBlank()) {
            String q = query.strip();
            try { var id = UUID.fromString(q); where.append(" AND g.id=?"); args.add(id); }
            catch (IllegalArgumentException notUuid) {
                where.append(" AND (lower(g.latest_display_name) LIKE ? OR CAST(g.id AS text) LIKE ?)");
                String like = "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                args.add(like); args.add(q.toLowerCase(Locale.ROOT).replaceAll("[^0-9a-f-]", "") + "%");
            }
        }
        if (Boolean.TRUE.equals(onlineOnly)) { where.append(" AND g.id = ANY(CAST(? AS uuid[]))"); args.add(uuidArray(online)); }
        if (Boolean.TRUE.equals(bannedOnly)) { where.append(" AND g.id = ANY(CAST(? AS uuid[]))"); args.add(uuidArray(banned)); }
        if (activeWithinDays != null) {
            if (activeWithinDays < 1 || activeWithinDays > 365) throw GameException.bad("INVALID_FILTER", "Activity window must be 1–365 days.");
            where.append(" AND g.last_seen_at>=?"); args.add(Timestamp.from(clock.instant().minus(Duration.ofDays(activeWithinDays))));
        }
        String order = switch (sort == null ? "" : sort) {
            case "first_seen" -> " ORDER BY g.created_at DESC";
            case "games" -> " ORDER BY games DESC, g.last_seen_at DESC";
            case "reports" -> " ORDER BY reports DESC, g.last_seen_at DESC";
            default -> " ORDER BY g.last_seen_at DESC";
        };
        long total = jdbc.queryForObject("SELECT count(*) FROM guest_identities g" + where, Long.class, args.toArray());
        var pageArgs = new ArrayList<>(args); pageArgs.add(size); pageArgs.add((long) page * size);
        var rows = jdbc.query("""
                SELECT g.id,g.latest_display_name,g.latest_avatar,g.created_at,g.last_seen_at,
                 (SELECT count(*) FROM game_session_players p WHERE p.guest_id=g.id) games,
                 (SELECT count(*) FROM game_session_players p JOIN game_sessions s ON s.id=p.game_session_id WHERE p.guest_id=g.id AND s.status IN %s) completed,
                 (SELECT count(*) FROM game_session_players p JOIN game_sessions s ON s.id=p.game_session_id WHERE p.guest_id=g.id AND s.status IN %s AND p.final_rank=1) wins,
                 (SELECT count(*) FROM player_reports r WHERE r.related_guest_id=g.id) reports
                FROM guest_identities g""".formatted(COMPLETED, COMPLETED) + where + order + " LIMIT ? OFFSET ?",
                (rs, i) -> row(rs, online, banned), pageArgs.toArray());
        var withRooms = rows.stream().map(r -> r.online() || banned.contains(r.guestId()) ? withRoom(r) : r).toList();
        return new PageResult<>(withRooms, page, size, total);
    }

    private PlayerRow row(ResultSet rs, Set<UUID> online, Set<UUID> banned) throws SQLException {
        var id = rs.getObject("id", UUID.class);
        return new PlayerRow(id, rs.getString("latest_display_name"), rs.getString("latest_avatar"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("last_seen_at").toInstant(), online.contains(id), rs.getLong("games"), rs.getLong("completed"), rs.getLong("wins"),
                null, banned.contains(id) ? "BANNED" : "CLEAR", rs.getLong("reports"));
    }

    private PlayerRow withRoom(PlayerRow r) {
        var rooms = live.roomsFor(r.guestId());
        return rooms.isEmpty() ? r : new PlayerRow(r.guestId(), r.displayName(), r.avatar(), r.firstSeen(), r.lastActive(), r.online(), r.gamesPlayed(),
                r.gamesCompleted(), r.gamesWon(), rooms.getFirst().roomCode(), r.moderation(), r.reportsReceived());
    }

    public Detail detail(UUID guestId) {
        var online = live.onlineGuestIds();
        var banned = bans.activeGuestIds();
        var rows = jdbc.query("""
                SELECT g.id,g.latest_display_name,g.latest_avatar,g.created_at,g.last_seen_at,g.expires_at,
                 (SELECT count(*) FROM game_session_players p WHERE p.guest_id=g.id) games,
                 (SELECT count(*) FROM game_session_players p JOIN game_sessions s ON s.id=p.game_session_id WHERE p.guest_id=g.id AND s.status IN %s) completed,
                 (SELECT count(*) FROM game_session_players p JOIN game_sessions s ON s.id=p.game_session_id WHERE p.guest_id=g.id AND s.status IN %s AND p.final_rank=1) wins,
                 (SELECT count(*) FROM player_reports r WHERE r.related_guest_id=g.id) reports
                FROM guest_identities g WHERE g.id=?""".formatted(COMPLETED, COMPLETED),
                (rs, i) -> Map.entry(row(rs, online, banned), rs.getTimestamp("expires_at").toInstant()), guestId);
        if (rows.isEmpty()) throw new GameException(HttpStatus.NOT_FOUND, "PLAYER_NOT_FOUND", "No guest identity with that ID is known.");
        var profile = withRoom(rows.getFirst().getKey());
        var matches = jdbc.query("""
                SELECT s.id,s.game_type,s.room_code,s.status,s.started_at,s.completed_at,p.display_name,p.final_score,p.final_rank,
                 (SELECT count(*) FROM game_session_players x WHERE x.game_session_id=s.id) players
                FROM game_session_players p JOIN game_sessions s ON s.id=p.game_session_id WHERE p.guest_id=? ORDER BY s.started_at DESC LIMIT 50""",
                (rs, i) -> new MatchRow(rs.getObject("id", UUID.class), rs.getString("game_type"), rs.getString("room_code"), AdminMatchService.normalize(rs.getString("status")),
                        rs.getTimestamp("started_at").toInstant(), rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant(),
                        rs.getString("display_name"), rs.getInt("final_score"), rs.getInt("final_rank"), rs.getInt("players")), guestId);
        var byGame = new LinkedHashMap<String,Long>();
        jdbc.query("SELECT s.game_type,count(*) n FROM game_session_players p JOIN game_sessions s ON s.id=p.game_session_id WHERE p.guest_id=? GROUP BY s.game_type ORDER BY n DESC",
                rs -> { byGame.put(GameCatalog.name(rs.getString("game_type")), rs.getLong("n")); }, guestId);
        var activity = jdbc.query("SELECT event_type,occurred_at,game_type,room_code,match_id FROM analytics_events WHERE guest_id=? ORDER BY occurred_at DESC LIMIT 100",
                (rs, i) -> new ActivityRow(rs.getString("event_type"), rs.getTimestamp("occurred_at").toInstant(), rs.getString("game_type"), rs.getString("room_code"), rs.getObject("match_id", UUID.class)), guestId);
        var playerReports = reports.search(null, null, null, null, null, guestId, null, null, null, null, 0, 50).items();
        return new Detail(profile, rows.getFirst().getValue(), live.roomsFor(guestId), matches, byGame, activity, playerReports, bans.history(guestId));
    }
}
