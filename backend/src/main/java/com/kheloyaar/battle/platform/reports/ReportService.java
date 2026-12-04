package com.kheloyaar.battle.platform.reports;

import com.kheloyaar.battle.admin.dto.PageResult;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.platform.GameCatalog;
import com.kheloyaar.battle.platform.PlatformHooksImpl;
import com.kheloyaar.battle.platform.analytics.AnalyticsRecorder;
import com.kheloyaar.battle.room.RoomSupport;
import com.kheloyaar.battle.security.RateLimiter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Player reports and feedback: public submission plus administrator triage. */
@Service
public class ReportService {
    public static final List<String> TYPES = List.of("INCORRECT_QUESTION", "AMBIGUOUS_QUESTION", "OFFENSIVE_NAME", "ABUSIVE_BEHAVIOUR",
            "GAMEPLAY_BUG", "CONNECTION_PROBLEM", "UI_ISSUE", "GENERAL_FEEDBACK", "GAME_SUGGESTION");
    public static final List<String> STATUSES = List.of("OPEN", "IN_PROGRESS", "RESOLVED", "DISMISSED");
    public static final List<String> PRIORITIES = List.of("LOW", "NORMAL", "HIGH", "URGENT");

    public record Submission(String type, String description, String gameType, String roomCode, UUID matchId, UUID questionId, UUID playerId) {}
    public record Report(UUID id, String type, String description, UUID reporterGuestId, UUID relatedPlayerId, UUID relatedGuestId,
            String relatedPlayerName, String relatedRoomCode, UUID relatedMatchId, UUID relatedQuestionId, String relatedGameType,
            String status, String priority, String adminNotes, Instant createdAt, Instant updatedAt, Instant resolvedAt) {}

    private final JdbcTemplate jdbc;
    private final RoomSupport rooms;
    private final RateLimiter limiter;
    private final AnalyticsRecorder analytics;
    private final Clock clock;

    public ReportService(JdbcTemplate jdbc, RoomSupport rooms, RateLimiter limiter, AnalyticsRecorder analytics, Clock clock) {
        this.jdbc = jdbc; this.rooms = rooms; this.limiter = limiter; this.analytics = analytics; this.clock = clock;
    }

    /** Returns the stored report id; a duplicate within 24 hours returns the existing id instead of a new row. */
    public UUID submit(Submission s, UUID reporterGuestId, String clientAddress) {
        limiter.check("report:" + clientAddress, 5, 600);
        if (reporterGuestId != null) limiter.check("report-guest:" + reporterGuestId, 5, 600);
        if (s == null || s.type() == null || !TYPES.contains(s.type())) throw GameException.bad("INVALID_REPORT", "Choose what you are reporting.");
        String description = s.description() == null ? "" : s.description().strip().replace("\r\n", "\n");
        if (description.length() < 5 || description.length() > 2000) throw GameException.bad("INVALID_REPORT", "Describe the issue in 5–2000 characters.");
        if (description.chars().anyMatch(c -> (c < 0x20 && c != '\n') || c == 0x7f)) throw GameException.bad("INVALID_REPORT", "Remove unsupported control characters from the description.");
        String game = s.gameType() == null || s.gameType().isBlank() ? null : s.gameType();
        if (game != null && GameCatalog.find(game).isEmpty()) game = null;
        String room = s.roomCode() != null && s.roomCode().matches("[A-Z2-9]{6}") ? s.roomCode() : null;
        boolean questionReport = s.type().endsWith("_QUESTION");
        UUID question = questionReport ? s.questionId() : null;
        if (questionReport && question == null) throw GameException.bad("INVALID_REPORT", "Question reports must be sent from the question screen.");

        // Resolve a reported player's identity from the live room (never trusting a client-supplied identity).
        UUID relatedGuest = null; String relatedName = null; UUID relatedPlayer = null;
        if (s.playerId() != null && room != null) {
            var entry = rooms.find(room);
            if (entry.isPresent()) {
                var r = entry.get().room();
                synchronized (r) {
                    var p = r.members().get(s.playerId());
                    if (p != null) { relatedPlayer = p.id; relatedGuest = PlatformHooksImpl.identity(p); relatedName = p.name; }
                }
            }
        }
        String dedupe = digest(s.type() + "|" + reporterGuestId + "|" + room + "|" + question + "|" + relatedPlayer + "|" + (questionReport || relatedPlayer != null ? "" : description.toLowerCase(Locale.ROOT)));
        var now = clock.instant();
        var existing = jdbc.queryForList("SELECT id FROM player_reports WHERE dedupe_key=? AND created_at>? LIMIT 1", UUID.class, dedupe, Timestamp.from(now.minus(Duration.ofHours(24))));
        if (!existing.isEmpty()) return existing.getFirst();
        var id = UUID.randomUUID();
        String priority = s.type().equals("ABUSIVE_BEHAVIOUR") || s.type().equals("OFFENSIVE_NAME") ? "HIGH" : "NORMAL";
        jdbc.update("INSERT INTO player_reports(id,report_type,description,reporter_guest_id,related_player_id,related_guest_id,related_player_name,related_room_code,related_match_id,related_question_id,related_game_type,priority,dedupe_key,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                id, s.type(), description, reporterGuestId, relatedPlayer, relatedGuest, relatedName, room, s.matchId(), question, game, priority, dedupe, Timestamp.from(now), Timestamp.from(now));
        analytics.server("REPORT_SUBMITTED", reporterGuestId, game, room, s.matchId(), Map.of("reportType", s.type()));
        return id;
    }

    private Report map(ResultSet rs, int i) throws SQLException {
        return new Report(rs.getObject("id", UUID.class), rs.getString("report_type"), rs.getString("description"), rs.getObject("reporter_guest_id", UUID.class),
                rs.getObject("related_player_id", UUID.class), rs.getObject("related_guest_id", UUID.class), rs.getString("related_player_name"),
                rs.getString("related_room_code"), rs.getObject("related_match_id", UUID.class), rs.getObject("related_question_id", UUID.class),
                rs.getString("related_game_type"), rs.getString("status"), rs.getString("priority"), rs.getString("admin_notes"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getTimestamp("resolved_at") == null ? null : rs.getTimestamp("resolved_at").toInstant());
    }

    public PageResult<Report> search(String status, String type, String priority, String game, String query, UUID guestId, UUID questionId,
            Instant from, Instant to, String sort, int page, int size) {
        var where = new StringBuilder(" WHERE 1=1"); var args = new ArrayList<Object>();
        if (status != null && !status.isBlank()) { where.append(" AND status=?"); args.add(status); }
        if (type != null && !type.isBlank()) { where.append(" AND report_type=?"); args.add(type); }
        if (priority != null && !priority.isBlank()) { where.append(" AND priority=?"); args.add(priority); }
        if (game != null && !game.isBlank()) { where.append(" AND related_game_type=?"); args.add(game); }
        if (guestId != null) { where.append(" AND (related_guest_id=? OR reporter_guest_id=?)"); args.add(guestId); args.add(guestId); }
        if (questionId != null) { where.append(" AND related_question_id=?"); args.add(questionId); }
        if (from != null) { where.append(" AND created_at>=?"); args.add(Timestamp.from(from)); }
        if (to != null) { where.append(" AND created_at<?"); args.add(Timestamp.from(to)); }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            where.append(" AND (description ILIKE ? OR related_room_code ILIKE ? OR related_player_name ILIKE ? OR CAST(id AS text) ILIKE ?)");
            args.add(like); args.add(like); args.add(like); args.add(like);
        }
        String order = switch (sort == null ? "" : sort) {
            case "oldest" -> " ORDER BY created_at ASC";
            case "priority" -> " ORDER BY CASE priority WHEN 'URGENT' THEN 0 WHEN 'HIGH' THEN 1 WHEN 'NORMAL' THEN 2 ELSE 3 END, created_at DESC";
            default -> " ORDER BY created_at DESC";
        };
        long total = jdbc.queryForObject("SELECT count(*) FROM player_reports" + where, Long.class, args.toArray());
        var pageArgs = new ArrayList<>(args); pageArgs.add(size); pageArgs.add((long) page * size);
        return new PageResult<>(jdbc.query("SELECT * FROM player_reports" + where + order + " LIMIT ? OFFSET ?", this::map, pageArgs.toArray()), page, size, total);
    }

    public Report get(UUID id) {
        var rows = jdbc.query("SELECT * FROM player_reports WHERE id=?", this::map, id);
        if (rows.isEmpty()) throw new GameException(HttpStatus.NOT_FOUND, "REPORT_NOT_FOUND", "Report not found.");
        return rows.getFirst();
    }

    public Report update(UUID id, String status, String priority, String notes) {
        var current = get(id);
        if (status != null && !STATUSES.contains(status)) throw GameException.bad("INVALID_STATUS", "Choose a supported status.");
        if (priority != null && !PRIORITIES.contains(priority)) throw GameException.bad("INVALID_PRIORITY", "Choose a supported priority.");
        String cleanNotes = notes == null ? current.adminNotes() : notes.strip();
        if (cleanNotes != null && cleanNotes.length() > 4000) throw GameException.bad("INVALID_NOTES", "Internal notes are limited to 4000 characters.");
        String nextStatus = status == null ? current.status() : status;
        boolean closing = (nextStatus.equals("RESOLVED") || nextStatus.equals("DISMISSED"));
        var now = Timestamp.from(clock.instant());
        jdbc.update("UPDATE player_reports SET status=?,priority=?,admin_notes=?,updated_at=?,resolved_at=? WHERE id=?",
                nextStatus, priority == null ? current.priority() : priority, cleanNotes == null || cleanNotes.isEmpty() ? null : cleanNotes, now,
                closing ? (current.resolvedAt() == null ? now : Timestamp.from(current.resolvedAt())) : null, id);
        return get(id);
    }

    public Map<String,Long> counts() {
        var map = new LinkedHashMap<String,Long>();
        for (var s : STATUSES) map.put(s, 0L);
        jdbc.query("SELECT status,count(*) n FROM player_reports GROUP BY status", rs -> { map.put(rs.getString("status"), rs.getLong("n")); });
        return map;
    }

    private static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
