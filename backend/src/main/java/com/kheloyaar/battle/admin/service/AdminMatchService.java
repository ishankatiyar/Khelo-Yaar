package com.kheloyaar.battle.admin.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.admin.dto.PageResult;
import com.kheloyaar.battle.common.GameException;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Match history from the persisted result tables. Nothing is reconstructed: where a detail was never recorded
 * (for example disconnect events before instrumentation existed) the response says it is unavailable.
 */
@Service
public class AdminMatchService {
    public record MatchRow(UUID matchId, String gameType, String roomCode, int participants, List<String> winners, Instant startedAt,
            Instant completedAt, Long durationSeconds, String status, String completionReason) {}
    public record Participant(UUID playerId, UUID guestId, String displayName, String avatar, int score, int rank, int correctAnswers, int questionsWon) {}
    public record Round(int round, int number, String question, String winner, int points, Instant openedAt, Instant closedAt, Integer attempts, Integer correctAttempts) {}
    public record Event(String type, Instant occurredAt, String displayName) {}
    public record Detail(MatchRow match, List<Participant> leaderboard, List<Round> rounds, Map<String,Object> gameDetails, List<Event> connectionEvents,
            boolean connectionEventsRecorded) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public AdminMatchService(JdbcTemplate jdbc, ObjectMapper json) { this.jdbc = jdbc; this.json = json; }

    /** Normalizes engine-specific terminal states into COMPLETED / CANCELLED / ABANDONED. */
    static String normalize(String status) {
        return switch (status == null ? "" : status) {
            case "GAME_COMPLETED", "COMPLETED" -> "COMPLETED";
            case "ABANDONED" -> "ABANDONED";
            default -> "CANCELLED";
        };
    }

    private static final String STATUS_SQL = "CASE WHEN s.status IN ('GAME_COMPLETED','COMPLETED') THEN 'COMPLETED' WHEN s.status='ABANDONED' OR ev.outcome='MATCH_ABANDONED' THEN 'ABANDONED' ELSE 'CANCELLED' END";
    /** Outcome event recorded by instrumentation (absent for matches that predate it). */
    private static final String OUTCOME_JOIN = " LEFT JOIN LATERAL (SELECT e.event_type outcome, e.metadata->>'reason' reason FROM analytics_events e WHERE e.match_id=s.id AND e.event_type IN ('MATCH_COMPLETED','MATCH_CANCELLED','MATCH_ABANDONED') ORDER BY e.occurred_at DESC LIMIT 1) ev ON true";

    public PageResult<MatchRow> search(String query, String game, String status, Instant from, Instant to, String sort, int page, int size) {
        var where = new StringBuilder(" WHERE 1=1"); var args = new ArrayList<Object>();
        if (game != null && !game.isBlank()) { where.append(" AND s.game_type=?"); args.add(game); }
        if (status != null && !status.isBlank()) { where.append(" AND ").append(STATUS_SQL).append("=?"); args.add(status); }
        if (from != null) { where.append(" AND s.started_at>=?"); args.add(Timestamp.from(from)); }
        if (to != null) { where.append(" AND s.started_at<?"); args.add(Timestamp.from(to)); }
        if (query != null && !query.isBlank()) {
            String q = query.strip();
            try { var id = UUID.fromString(q); where.append(" AND s.id=?"); args.add(id); }
            catch (IllegalArgumentException e) {
                where.append(" AND (s.room_code=? OR EXISTS (SELECT 1 FROM game_session_players p WHERE p.game_session_id=s.id AND lower(p.display_name) LIKE ?))");
                args.add(q.toUpperCase(Locale.ROOT));
                args.add("%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
            }
        }
        String order = switch (sort == null ? "" : sort) {
            case "started_asc" -> " ORDER BY s.started_at ASC";
            case "duration_desc" -> " ORDER BY (s.completed_at-s.started_at) DESC NULLS LAST";
            case "completed_desc" -> " ORDER BY s.completed_at DESC NULLS LAST";
            default -> " ORDER BY s.started_at DESC";
        };
        long total = jdbc.queryForObject("SELECT count(*) FROM game_sessions s" + OUTCOME_JOIN + where, Long.class, args.toArray());
        var pageArgs = new ArrayList<>(args); pageArgs.add(size); pageArgs.add((long) page * size);
        var rows = jdbc.query("SELECT s.id,s.game_type,s.room_code,s.started_at,s.completed_at," + STATUS_SQL + " norm,COALESCE(ev.reason,d.completion_reason) reason," +
                " (SELECT count(*) FROM game_session_players p WHERE p.game_session_id=s.id) participants," +
                " (SELECT string_agg(p.display_name, ', ' ORDER BY p.display_name) FROM game_session_players p WHERE p.game_session_id=s.id AND p.final_rank=1 AND s.status IN ('GAME_COMPLETED','COMPLETED') AND (s.game_type NOT IN ('DOTS_AND_BOXES','ULTIMATE_TIC_TAC_TOE') OR d.winner_id IS NOT NULL OR u.winner_id IS NOT NULL)) winners" +
                " FROM game_sessions s LEFT JOIN dots_match_results d ON d.game_session_id=s.id LEFT JOIN uttt_match_results u ON u.game_session_id=s.id" + OUTCOME_JOIN + where + order + " LIMIT ? OFFSET ?",
                this::row, pageArgs.toArray());
        return new PageResult<>(rows, page, size, total);
    }

    private MatchRow row(ResultSet rs, int i) throws SQLException {
        var started = rs.getTimestamp("started_at").toInstant();
        var completed = rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant();
        String winners = rs.getString("winners");
        String reason = rs.getString("reason");
        String status = rs.getString("norm");
        if (reason == null && status.equals("COMPLETED")) reason = "FINISHED";
        return new MatchRow(rs.getObject("id", UUID.class), rs.getString("game_type"), rs.getString("room_code"), rs.getInt("participants"),
                winners == null ? List.of() : List.of(winners.split(", ")), started, completed,
                completed == null ? null : Duration.between(started, completed).toSeconds(), status, reason);
    }

    public Detail detail(UUID id) {
        var rows = jdbc.query("SELECT s.id,s.game_type,s.room_code,s.started_at,s.completed_at," + STATUS_SQL + " norm,COALESCE(ev.reason,d.completion_reason) reason," +
                " (SELECT count(*) FROM game_session_players p WHERE p.game_session_id=s.id) participants," +
                " (SELECT string_agg(p.display_name, ', ' ORDER BY p.display_name) FROM game_session_players p WHERE p.game_session_id=s.id AND p.final_rank=1 AND s.status IN ('GAME_COMPLETED','COMPLETED') AND (s.game_type NOT IN ('DOTS_AND_BOXES','ULTIMATE_TIC_TAC_TOE') OR d.winner_id IS NOT NULL OR u.winner_id IS NOT NULL)) winners" +
                " FROM game_sessions s LEFT JOIN dots_match_results d ON d.game_session_id=s.id LEFT JOIN uttt_match_results u ON u.game_session_id=s.id" + OUTCOME_JOIN + " WHERE s.id=?", this::row, id);
        if (rows.isEmpty()) throw new GameException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found.");
        var match = rows.getFirst();
        var players = jdbc.query("SELECT * FROM game_session_players WHERE game_session_id=? ORDER BY final_rank, final_score DESC, display_name",
                (rs, i) -> new Participant(rs.getObject("player_id", UUID.class), rs.getObject("guest_id", UUID.class), rs.getString("display_name"), rs.getString("avatar"),
                        rs.getInt("final_score"), rs.getInt("final_rank"), rs.getInt("correct_answers"), rs.getInt("questions_won")), id);
        var names = new HashMap<UUID,String>();
        players.forEach(p -> { names.put(p.playerId(), p.displayName()); if (p.guestId() != null) names.put(p.guestId(), p.displayName()); });
        var rounds = new ArrayList<Round>();
        var details = new LinkedHashMap<String,Object>();
        switch (match.gameType()) {
            case "BHAJAN_BATTLE" -> rounds.addAll(jdbc.query("""
                    SELECT r.round_number,r.question_number,q.question_text,r.winning_player_id,r.points_awarded,r.opened_at,r.closed_at,
                     (SELECT count(*) FROM game_answer_attempts a WHERE a.game_session_id=r.game_session_id AND a.question_id=r.question_id) attempts,
                     (SELECT count(*) FROM game_answer_attempts a WHERE a.game_session_id=r.game_session_id AND a.question_id=r.question_id AND a.correct) correct
                    FROM game_question_results r JOIN bhajan_questions q ON q.id=r.question_id WHERE r.game_session_id=? ORDER BY r.opened_at""",
                    (rs, i) -> new Round(rs.getInt("round_number"), rs.getInt("question_number"), rs.getString("question_text"),
                            names.get(rs.getObject("winning_player_id", UUID.class)), rs.getInt("points_awarded"), rs.getTimestamp("opened_at").toInstant(),
                            rs.getTimestamp("closed_at").toInstant(), rs.getInt("attempts"), rs.getInt("correct")), id));
            case "RAPID_FIRE", "MATHS_MAYHEM" -> rounds.addAll(auditRounds(id, match.gameType(), names, details));
            case "CODE_BREAKER" -> jdbc.query("SELECT difficulty,guess_count,turn_count,completion_reason,rematch FROM code_breaker_match_results WHERE game_session_id=?",rs->{details.put("difficulty",rs.getString("difficulty"));details.put("totalGuesses",rs.getInt("guess_count"));details.put("turnsConsumed",rs.getInt("turn_count"));details.put("completionReason",rs.getString("completion_reason"));details.put("rematch",rs.getBoolean("rematch"));},id);
            case "DOTS_AND_BOXES" -> jdbc.query("SELECT rows,columns,winner_id,completion_reason,move_count,duration_seconds FROM dots_match_results WHERE game_session_id=?", rs -> {
                details.put("board", rs.getInt("rows") + "×" + rs.getInt("columns") + " dots");
                details.put("totalMoves", rs.getInt("move_count"));
                details.put("winner", rs.getObject("winner_id") == null ? "Draw / no winner" : names.get(rs.getObject("winner_id", UUID.class)));
                details.put("completionReason", rs.getString("completion_reason"));
                details.put("durationSeconds", rs.getLong("duration_seconds"));
            }, id);
            case "ULTIMATE_TIC_TAC_TOE" -> jdbc.query("SELECT winner_id,completion_reason,move_count,duration_seconds FROM uttt_match_results WHERE game_session_id=?", rs -> {
                details.put("totalMoves", rs.getInt("move_count"));
                details.put("winner", rs.getObject("winner_id") == null ? "Draw / no winner" : names.get(rs.getObject("winner_id", UUID.class)));
                details.put("completionReason", rs.getString("completion_reason"));
                details.put("durationSeconds", rs.getLong("duration_seconds"));
            }, id);
            default -> {}
        }
        var events = jdbc.query("SELECT event_type,occurred_at,guest_id FROM analytics_events WHERE match_id=? AND event_type IN ('PLAYER_DISCONNECTED','PLAYER_RECONNECTED','ROOM_LEFT') ORDER BY occurred_at LIMIT 200",
                (rs, i) -> new Event(rs.getString("event_type"), rs.getTimestamp("occurred_at").toInstant(), names.getOrDefault(rs.getObject("guest_id", UUID.class), "Unlinked guest")), id);
        boolean instrumented = jdbc.queryForObject("SELECT count(*) FROM analytics_events WHERE match_id=? AND event_type='MATCH_STARTED'", Integer.class, id) > 0;
        return new Detail(match, players, rounds, details, events, instrumented);
    }

    /** Round results for quiz games whose questions live in a JSON audit (generated or curated). */
    private List<Round> auditRounds(UUID id, String gameType, Map<UUID,String> names, Map<String,Object> details) {
        String table = gameType.equals("MATHS_MAYHEM") ? "maths_match_audits" : "rapid_fire_match_audits";
        var audits = jdbc.queryForList("SELECT audit::text FROM " + table + " WHERE game_session_id=?", String.class, id);
        if (audits.isEmpty()) return List.of();
        JsonNode audit;
        try { audit = json.readTree(audits.getFirst()); } catch (Exception e) { return List.of(); }
        details.put("settings", json.convertValue(audit.path("settings"), Map.class));
        var texts = new HashMap<String,String>();
        if (gameType.equals("MATHS_MAYHEM")) {
            for (var q : audit.path("questions")) texts.put(q.path("question").path("id").asText(), q.path("question").path("text").asText());
        } else {
            var ids = new ArrayList<UUID>();
            audit.path("results").forEach(r -> { try { ids.add(UUID.fromString(r.path("questionId").asText())); } catch (Exception ignored) {} });
            if (!ids.isEmpty()) jdbc.query("SELECT id,question_text FROM rapid_fire_questions WHERE id = ANY(CAST(? AS uuid[]))",
                    rs -> { texts.put(rs.getString("id"), rs.getString("question_text")); }, ids.stream().map(UUID::toString).reduce((a, b) -> a + "," + b).map(s -> "{" + s + "}").orElse("{}"));
        }
        var attempts = new HashMap<String,int[]>();
        audit.path("attempts").forEach(a -> { var c = attempts.computeIfAbsent(a.path("questionId").asText(), k -> new int[2]); c[0]++; if (a.path("correct").asBoolean()) c[1]++; });
        var rounds = new ArrayList<Round>();
        for (var r : audit.path("results")) {
            String qid = r.path("questionId").asText();
            UUID winner = r.path("winner").isNull() || r.path("winner").isMissingNode() ? null : UUID.fromString(r.path("winner").asText());
            var c = attempts.getOrDefault(qid, new int[2]);
            rounds.add(new Round(r.path("round").asInt(), r.path("number").asInt(), texts.get(qid), winner == null ? null : names.get(winner),
                    r.path("points").asInt(), parse(r.path("openedAt")), parse(r.path("closedAt")), c[0], c[1]));
        }
        return rounds;
    }

    private static Instant parse(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        if (node.isNumber()) { var d = node.decimalValue(); return Instant.ofEpochSecond(d.longValue(), d.remainder(java.math.BigDecimal.ONE).movePointRight(9).longValue()); }
        try { return Instant.parse(node.asText()); } catch (Exception e) { return null; }
    }
}
