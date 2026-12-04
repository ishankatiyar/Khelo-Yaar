package com.kheloyaar.battle.admin.service;

import com.kheloyaar.battle.common.GameException;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Read-only question statistics. This service has no write path: question banks continue to be maintained only
 * through Flyway seed migrations and the existing importers. Full question content (including the correct answer)
 * is returned only to the authenticated administrator.
 */
@Service
public class QuestionStatisticsService {
    public record QuestionStat(UUID id, String text, String category, String difficulty, long timesShown, long attempts, long correct,
            Double correctRate, long reports) {}
    public record Option(String text, boolean correct) {}
    public record QuestionDetail(UUID id, String text, List<Option> options, String explanation, String category, String difficulty,
            String sourceTitle, String sourceAuthor, String sourceReference, String rightsStatus, boolean active, long timesShown,
            long attempts, long correct, Double correctRate, Double averageResponseMs, long reports) {}

    private record Bank(String questions, String options, String shownSql, String attemptsSql, String responseSql) {}
    private static final Map<String,Bank> BANKS = Map.of(
            "BHAJAN_BATTLE", new Bank("bhajan_questions", "bhajan_question_options",
                    "SELECT question_id qid, count(*) n FROM game_question_results WHERE opened_at>=? GROUP BY 1",
                    "SELECT question_id qid, count(*) n, count(*) FILTER (WHERE correct) c FROM game_answer_attempts WHERE accepted_at>=? GROUP BY 1",
                    "SELECT avg(extract(epoch FROM a.accepted_at-r.opened_at)*1000) FROM game_answer_attempts a JOIN game_question_results r ON r.game_session_id=a.game_session_id AND r.question_id=a.question_id WHERE a.question_id=? AND a.accepted_at>=?"),
            "RAPID_FIRE", new Bank("rapid_fire_questions", "rapid_fire_question_options",
                    "SELECT (r->>'questionId')::uuid qid, count(*) n FROM rapid_fire_match_audits a, jsonb_array_elements(a.audit->'results') r WHERE a.created_at>=? GROUP BY 1",
                    "SELECT (x->>'questionId')::uuid qid, count(*) n, count(*) FILTER (WHERE (x->>'correct')::boolean) c FROM rapid_fire_match_audits a, jsonb_array_elements(a.audit->'attempts') x WHERE a.created_at>=? GROUP BY 1",
                    """
                    SELECT avg(extract(epoch FROM (x->>'acceptedAt')::timestamptz-(r->>'openedAt')::timestamptz)*1000) FROM rapid_fire_match_audits a,
                     jsonb_array_elements(a.audit->'attempts') x, jsonb_array_elements(a.audit->'results') r
                    WHERE x->>'questionId'=CAST(? AS text) AND r->>'questionId'=x->>'questionId' AND a.created_at>=?"""));

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final Map<String,Map.Entry<Instant,Object>> cache = new ConcurrentHashMap<>();

    public QuestionStatisticsService(JdbcTemplate jdbc, Clock clock) { this.jdbc = jdbc; this.clock = clock; }

    private Instant since(Integer days) {
        if (days == null || days <= 0) return Instant.EPOCH;
        if (days > 3650) throw GameException.bad("INVALID_RANGE", "Choose a shorter window.");
        return clock.instant().minus(Duration.ofDays(days));
    }

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, java.util.function.Supplier<T> compute) {
        var hit = cache.get(key);
        if (hit != null && hit.getKey().isAfter(clock.instant())) return (T) hit.getValue();
        T value = compute.get();
        cache.put(key, Map.entry(clock.instant().plusSeconds(120), value));
        return value;
    }

    public Map<String,Object> statistics(String gameType, Integer days) {
        if (gameType.equals("MATHS_MAYHEM")) return cached("maths|" + days, () -> generator(since(days)));
        var bank = BANKS.get(gameType);
        if (bank == null) return Map.of("kind", "NONE", "note", "This game does not use questions.");
        return cached(gameType + "|" + days, () -> bankStats(gameType, bank, since(days)));
    }

    private Map<String,Object> bankStats(String gameType, Bank bank, Instant since) {
        var shown = new HashMap<UUID,Long>(); var attempts = new HashMap<UUID,long[]>();
        jdbc.query(bank.shownSql(), rs -> { shown.put(rs.getObject("qid", UUID.class), rs.getLong("n")); }, Timestamp.from(since));
        jdbc.query(bank.attemptsSql(), rs -> { attempts.put(rs.getObject("qid", UUID.class), new long[]{rs.getLong("n"), rs.getLong("c")}); }, Timestamp.from(since));
        var reports = new HashMap<UUID,Long>();
        jdbc.query("SELECT related_question_id q, count(*) n FROM player_reports WHERE related_question_id IS NOT NULL GROUP BY 1", rs -> { reports.put(rs.getObject("q", UUID.class), rs.getLong("n")); });
        var all = jdbc.query("SELECT id,question_text,category,difficulty,active FROM " + bank.questions(), (rs, i) -> {
            var id = rs.getObject("id", UUID.class);
            var a = attempts.getOrDefault(id, new long[2]);
            return Map.entry(rs.getBoolean("active"), new QuestionStat(id, rs.getString("question_text"), rs.getString("category"), rs.getString("difficulty"),
                    shown.getOrDefault(id, 0L), a[0], a[1], a[0] == 0 ? null : a[1] / (double) a[0], reports.getOrDefault(id, 0L)));
        });
        var active = all.stream().filter(Map.Entry::getKey).map(Map.Entry::getValue).toList();
        var result = new LinkedHashMap<String,Object>();
        result.put("kind", "BANK");
        result.put("gameType", gameType);
        result.put("totalQuestions", all.size());
        result.put("activeQuestions", active.size());
        result.put("byCategory", group(active, QuestionStat::category));
        result.put("byDifficulty", group(active, QuestionStat::difficulty));
        result.put("neverShown", active.stream().filter(q -> q.timesShown() == 0).count());
        result.put("mostShown", active.stream().sorted(Comparator.comparingLong(QuestionStat::timesShown).reversed()).limit(10).toList());
        result.put("leastShown", active.stream().sorted(Comparator.comparingLong(QuestionStat::timesShown)).limit(10).toList());
        result.put("highIncorrect", active.stream().filter(q -> q.attempts() >= 5).sorted(Comparator.comparingDouble(q -> q.correctRate() == null ? 1 : q.correctRate())).limit(10).toList());
        result.put("highIncorrectMinimumAttempts", 5);
        result.put("mostReported", all.stream().map(Map.Entry::getValue).filter(q -> q.reports() > 0).sorted(Comparator.comparingLong(QuestionStat::reports).reversed()).limit(10).toList());
        var buckets = new LinkedHashMap<String,Long>();
        for (var label : List.of("0", "1", "2–3", "4–7", "8–15", "16+")) buckets.put(label, 0L);
        for (var q : active) {
            long n = q.timesShown();
            String b = n == 0 ? "0" : n == 1 ? "1" : n <= 3 ? "2–3" : n <= 7 ? "4–7" : n <= 15 ? "8–15" : "16+";
            buckets.merge(b, 1L, Long::sum);
        }
        result.put("usageDistribution", buckets.entrySet().stream().map(e -> Map.of("timesShown", e.getKey(), "questions", e.getValue())).toList());
        result.put("totalTimesShown", shown.values().stream().mapToLong(Long::longValue).sum());
        return result;
    }

    private static <T> List<Map<String,Object>> group(List<QuestionStat> list, java.util.function.Function<QuestionStat,String> key) {
        var counts = new TreeMap<String,Long>();
        list.forEach(q -> counts.merge(key.apply(q), 1L, Long::sum));
        return counts.entrySet().stream().map(e -> Map.<String,Object>of("label", e.getKey(), "questions", e.getValue())).toList();
    }

    /** Maths Mayhem generates questions per match, so it reports generator output rather than a bank. */
    private Map<String,Object> generator(Instant since) {
        var rows = jdbc.queryForList("""
                WITH q AS (SELECT a.game_session_id, x->'question'->>'id' qid, x->'question'->>'category' category, x->'question'->>'difficulty' difficulty, x->>'generatorVersion' version
                           FROM maths_match_audits a, jsonb_array_elements(a.audit->'questions') x WHERE a.created_at>=?),
                shown AS (SELECT a.game_session_id, r->>'questionId' qid, r->>'openedAt' opened FROM maths_match_audits a, jsonb_array_elements(a.audit->'results') r WHERE a.created_at>=?),
                att AS (SELECT a.game_session_id, x->>'questionId' qid, (x->>'correct')::boolean correct, x->>'acceptedAt' accepted FROM maths_match_audits a, jsonb_array_elements(a.audit->'attempts') x WHERE a.created_at>=?)
                SELECT q.category, q.difficulty, count(DISTINCT q.qid) generated, count(DISTINCT s.qid) shown,
                 count(t.qid) attempts, count(t.qid) FILTER (WHERE t.correct) correct,
                 avg(extract(epoch FROM t.accepted::timestamptz - s.opened::timestamptz)*1000) avg_ms
                FROM q LEFT JOIN shown s ON s.game_session_id=q.game_session_id AND s.qid=q.qid
                 LEFT JOIN att t ON t.game_session_id=q.game_session_id AND t.qid=q.qid
                GROUP BY q.category, q.difficulty ORDER BY q.category, q.difficulty""", Timestamp.from(since), Timestamp.from(since), Timestamp.from(since));
        var versions = jdbc.queryForList("SELECT DISTINCT x->>'generatorVersion' FROM maths_match_audits a, jsonb_array_elements(a.audit->'questions') x WHERE a.created_at>=?", String.class, Timestamp.from(since));
        var result = new LinkedHashMap<String,Object>();
        result.put("kind", "GENERATOR");
        result.put("gameType", "MATHS_MAYHEM");
        result.put("matches", jdbc.queryForObject("SELECT count(*) FROM maths_match_audits WHERE created_at>=?", Long.class, Timestamp.from(since)));
        result.put("generatorVersions", versions);
        result.put("byCategoryAndDifficulty", rows.stream().map(r -> {
            long attempts = ((Number) r.get("attempts")).longValue(), correct = ((Number) r.get("correct")).longValue();
            var m = new LinkedHashMap<String,Object>(r);
            m.put("correctRate", attempts == 0 ? null : correct / (double) attempts);
            return m;
        }).toList());
        result.put("note", "Questions are generated with exact arithmetic for each match; there is no fixed bank to curate. Statistics come from the per-match generator audit.");
        return result;
    }

    public QuestionDetail question(String gameType, UUID id, Integer days) {
        var bank = BANKS.get(gameType);
        if (bank == null) throw new GameException(HttpStatus.NOT_FOUND, "QUESTION_NOT_FOUND", "This game has no question bank.");
        var since = Timestamp.from(since(days));
        var rows = jdbc.queryForList("SELECT * FROM " + bank.questions() + " WHERE id=?", id);
        if (rows.isEmpty()) throw new GameException(HttpStatus.NOT_FOUND, "QUESTION_NOT_FOUND", "Question not found.");
        var q = rows.getFirst();
        var options = jdbc.query("SELECT option_text,is_correct FROM " + bank.options() + " WHERE question_id=? ORDER BY display_order", (rs, i) -> new Option(rs.getString(1), rs.getBoolean(2)), id);
        long shown = 0, attempts = 0, correct = 0;
        for (var r : jdbc.queryForList("SELECT n FROM (" + bank.shownSql() + ") z WHERE qid=?", since, id)) shown = ((Number) r.get("n")).longValue();
        for (var r : jdbc.queryForList("SELECT n,c FROM (" + bank.attemptsSql() + ") z WHERE qid=?", since, id)) { attempts = ((Number) r.get("n")).longValue(); correct = ((Number) r.get("c")).longValue(); }
        Double avgMs = jdbc.queryForObject(bank.responseSql(), Double.class, gameType.equals("RAPID_FIRE") ? id.toString() : id, since);
        long reports = jdbc.queryForObject("SELECT count(*) FROM player_reports WHERE related_question_id=?", Long.class, id);
        return new QuestionDetail(id, (String) q.get("question_text"), options, (String) q.get("explanation"), (String) q.get("category"), (String) q.get("difficulty"),
                (String) q.get("source_title"), (String) q.get("source_author"), (String) q.get("source_reference"), (String) q.get("rights_status"),
                Boolean.TRUE.equals(q.get("active")), shown, attempts, correct, attempts == 0 ? null : correct / (double) attempts, avgMs, reports);
    }
}
