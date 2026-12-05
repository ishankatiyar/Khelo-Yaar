package com.kheloyaar.battle.admin.service;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.platform.GameCatalog;
import com.kheloyaar.battle.platform.PlatformConfigService;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Historical analytics. Definitions (also shown in the dashboard):
 * <ul>
 * <li>Active guest identity: a guest identity with any recorded server or client event in the period. Identities
 *     are anonymous browser credentials, not unique people.</li>
 * <li>New identity: created in the period. Returning: active in the period but created before it.</li>
 * <li>Completion rate: of matches <em>started</em> in the period, the share that reached their normal end.</li>
 * <li>Abandonment rate: of matches started, the share that expired because the room emptied or went idle.</li>
 * <li>Rematch rate: of completed matches, the share followed by a rematch in the same room within 30 minutes.</li>
 * <li>Session: one browser tab's visit, measured from first to last client event (heartbeats every minute while visible).</li>
 * </ul>
 * Event-based values before instrumentation began are reported as {@code null} (unavailable), never as zero.
 * Completed-match history comes from the result tables and therefore predates instrumentation.
 */
@Service
public class AdminAnalyticsService {
    static final String ACTIVE_ROOM_EVENTS = "('ROOM_CREATED','ROOM_JOINED','MATCH_PARTICIPANT','PLAYER_RECONNECTED')";
    private final JdbcTemplate jdbc;
    private final PlatformConfigService config;
    private final Clock clock;
    private final Map<String,Map.Entry<Instant,Object>> cache = new ConcurrentHashMap<>();

    public AdminAnalyticsService(JdbcTemplate jdbc, PlatformConfigService config, Clock clock) { this.jdbc = jdbc; this.config = config; this.clock = clock; }

    // ------------------------------------------------------------------ ranges
    public record Range(ZoneId zone, LocalDate from, LocalDate to) {
        public Instant start() { return from.atStartOfDay(zone).toInstant(); }
        public Instant end() { return to.plusDays(1).atStartOfDay(zone).toInstant(); }
        public long days() { return Duration.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()).toDays(); }
        public Range previous() { return new Range(zone, from.minusDays(days()), from.minusDays(1)); }
        public String key() { return zone + "|" + from + "|" + to; }
    }

    public ZoneId zone(String tz) {
        String name = tz == null || tz.isBlank() ? config.settings().displayTimezone() : tz;
        try { return ZoneId.of(name); } catch (Exception e) { throw GameException.bad("INVALID_TIMEZONE", "Unknown timezone."); }
    }

    /** preset: today, yesterday, 7d, 30d, 90d; or custom from/to (inclusive local dates, at most 366 days). */
    public Range range(String preset, LocalDate from, LocalDate to, String tz) {
        var zone = zone(tz);
        var today = LocalDate.now(clock.withZone(zone));
        Range r = switch (preset == null ? "7d" : preset) {
            case "today" -> new Range(zone, today, today);
            case "yesterday" -> new Range(zone, today.minusDays(1), today.minusDays(1));
            case "30d" -> new Range(zone, today.minusDays(29), today);
            case "90d" -> new Range(zone, today.minusDays(89), today);
            case "custom" -> {
                if (from == null || to == null) throw GameException.bad("INVALID_RANGE", "Choose both a start and an end date.");
                yield new Range(zone, from, to);
            }
            default -> new Range(zone, today.minusDays(6), today);
        };
        if (r.to().isBefore(r.from())) throw GameException.bad("INVALID_RANGE", "The end date must be on or after the start date.");
        if (r.days() > 366) throw GameException.bad("INVALID_RANGE", "Choose a range of at most 366 days.");
        if (r.to().isAfter(today)) r = new Range(zone, r.from(), today);
        if (r.from().isAfter(today)) throw GameException.bad("INVALID_RANGE", "The range cannot start in the future.");
        return r;
    }

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, int seconds, Supplier<T> compute) {
        var now = clock.instant();
        var hit = cache.get(key);
        if (hit != null && hit.getKey().isAfter(now)) return (T) hit.getValue();
        T value = compute.get();
        if (cache.size() > 500) cache.clear();
        cache.put(key, Map.entry(now.plusSeconds(seconds), value));
        return value;
    }

    /** First day (in the zone) with any analytics event; null when nothing has been recorded yet. */
    public LocalDate instrumentedSince(ZoneId zone) {
        var first = instrumentedAt();
        return first == null ? null : first.atZone(zone).toLocalDate();
    }
    /** Earliest recorded event. Only a non-empty answer is cached, so the first events become visible immediately. */
    public Instant instrumentedAt() {
        var hit = cache.get("first-event");
        if (hit != null && hit.getKey().isAfter(clock.instant())) return (Instant) hit.getValue();
        var t = jdbc.queryForObject("SELECT min(occurred_at) FROM analytics_events", Timestamp.class);
        if (t == null) return null;
        cache.put("first-event", Map.entry(clock.instant().plusSeconds(300), t.toInstant()));
        return t.toInstant();
    }
    /** Drops cached aggregates (used after back-dated imports and by tests). */
    public void clearCache() { cache.clear(); }
    public boolean coversPeriod(Instant start) { var first = instrumentedAt(); return first != null && !first.isAfter(start); }

    private Map<LocalDate,Long> daily(String sql, Range r, Object... extra) {
        var args = new ArrayList<Object>(); args.add(r.zone().getId()); args.add(Timestamp.from(r.start())); args.add(Timestamp.from(r.end())); args.addAll(List.of(extra));
        var map = new HashMap<LocalDate,Long>();
        jdbc.query(sql, rs -> { map.put(rs.getDate("d").toLocalDate(), rs.getLong("n")); }, args.toArray());
        return map;
    }

    /** One row per day: {date, key: value|null}. Days before {@code availableFrom} are null (not measured). */
    private List<Map<String,Object>> series(Range r, LinkedHashMap<String,Map.Entry<Map<LocalDate,? extends Number>,LocalDate>> columns) {
        var out = new ArrayList<Map<String,Object>>();
        for (var d = r.from(); !d.isAfter(r.to()); d = d.plusDays(1)) {
            var row = new LinkedHashMap<String,Object>();
            row.put("date", d.toString());
            for (var c : columns.entrySet()) {
                var available = c.getValue().getValue();
                row.put(c.getKey(), available == null || d.isBefore(available) ? null : c.getValue().getKey().getOrDefault(d, null) == null ? 0L : c.getValue().getKey().get(d));
            }
            out.add(row);
        }
        return out;
    }

    private static <T> Map.Entry<Map<LocalDate,? extends Number>,LocalDate> col(Map<LocalDate,? extends Number> data, LocalDate available) {
        return new AbstractMap.SimpleImmutableEntry<>(data, available);
    }

    private long count(String sql, Object... args) { var n = jdbc.queryForObject(sql, Long.class, args); return n == null ? 0 : n; }
    private static Timestamp ts(Instant i) { return Timestamp.from(i); }
    private static Double ratio(long part, long whole) { return whole == 0 ? null : part / (double) whole; }

    // ------------------------------------------------------------------ period metrics (used by dashboard and analytics)
    public record PeriodMetrics(Long activeIdentities, long newIdentities, Long returningIdentities, Long matchesStarted, long matchesCompleted,
            Long roomsCreated, Double completionRate, Double averageSessionSeconds, Long sessions, boolean instrumented) {}

    public PeriodMetrics period(Instant start, Instant end) {
        boolean covered = coversPeriod(start) || (instrumentedAt() != null && instrumentedAt().isBefore(end));
        long newIds = count("SELECT count(*) FROM guest_identities WHERE created_at>=? AND created_at<?", ts(start), ts(end));
        long completed = count("SELECT count(*) FROM game_sessions WHERE status IN ('GAME_COMPLETED','COMPLETED') AND completed_at>=? AND completed_at<?", ts(start), ts(end));
        if (!covered) return new PeriodMetrics(null, newIds, null, null, completed, null, null, null, null, false);
        long active = count("SELECT count(DISTINCT guest_id) FROM analytics_events WHERE guest_id IS NOT NULL AND occurred_at>=? AND occurred_at<?", ts(start), ts(end));
        long returning = count("SELECT count(DISTINCT e.guest_id) FROM analytics_events e JOIN guest_identities g ON g.id=e.guest_id WHERE e.occurred_at>=? AND e.occurred_at<? AND g.created_at<?", ts(start), ts(end), ts(start));
        long started = count("SELECT count(*) FROM analytics_events WHERE event_type='MATCH_STARTED' AND occurred_at>=? AND occurred_at<?", ts(start), ts(end));
        long cohortCompleted = count("SELECT count(*) FROM analytics_events s WHERE s.event_type='MATCH_STARTED' AND s.occurred_at>=? AND s.occurred_at<? AND EXISTS (SELECT 1 FROM analytics_events c WHERE c.match_id=s.match_id AND c.event_type='MATCH_COMPLETED')", ts(start), ts(end));
        long rooms = count("SELECT count(*) FROM analytics_events WHERE event_type='ROOM_CREATED' AND occurred_at>=? AND occurred_at<?", ts(start), ts(end));
        var sessions = jdbc.queryForMap("SELECT count(*) n, avg(span) avg FROM (SELECT extract(epoch FROM max(occurred_at)-min(occurred_at)) span FROM analytics_events WHERE source='CLIENT' AND session_id IS NOT NULL AND occurred_at>=? AND occurred_at<? GROUP BY session_id HAVING count(*)>1) x", ts(start), ts(end));
        Number avg = (Number) sessions.get("avg");
        return new PeriodMetrics(active, newIds, returning, started, completed, rooms, ratio(cohortCompleted, started),
                avg == null ? null : avg.doubleValue(), ((Number) sessions.get("n")).longValue(), true);
    }

    // ------------------------------------------------------------------ overview charts
    public Map<String,Object> overview(Range r) {
        return cached("overview|" + r.key(), 60, () -> {
            var since = instrumentedSince(r.zone());
            var result = new LinkedHashMap<String,Object>();
            result.put("range", Map.of("from", r.from().toString(), "to", r.to().toString(), "timezone", r.zone().getId()));
            result.put("instrumentedSince", since == null ? null : since.toString());
            var dau = daily("SELECT (occurred_at AT TIME ZONE ?)::date d, count(DISTINCT guest_id) n FROM analytics_events WHERE occurred_at>=? AND occurred_at<? AND guest_id IS NOT NULL GROUP BY d", r);
            var started = daily("SELECT (occurred_at AT TIME ZONE ?)::date d, count(*) n FROM analytics_events WHERE occurred_at>=? AND occurred_at<? AND event_type='MATCH_STARTED' GROUP BY d", r);
            var completed = daily("SELECT (completed_at AT TIME ZONE ?)::date d, count(*) n FROM game_sessions WHERE completed_at>=? AND completed_at<? AND status IN ('GAME_COMPLETED','COMPLETED') GROUP BY d", r);
            var rooms = daily("SELECT (occurred_at AT TIME ZONE ?)::date d, count(*) n FROM analytics_events WHERE occurred_at>=? AND occurred_at<? AND event_type='ROOM_CREATED' GROUP BY d", r);
            var peak = daily("SELECT (sampled_at AT TIME ZONE ?)::date d, max(online_players) n FROM platform_load_samples WHERE sampled_at>=? AND sampled_at<? GROUP BY d", r);
            var firstSample = jdbc.queryForObject("SELECT min(sampled_at) FROM platform_load_samples", Timestamp.class);
            var sampleSince = firstSample == null ? null : firstSample.toInstant().atZone(r.zone()).toLocalDate();
            var newIds = daily("SELECT (created_at AT TIME ZONE ?)::date d, count(*) n FROM guest_identities WHERE created_at>=? AND created_at<? GROUP BY d", r);
            var firstIdentity = jdbc.queryForObject("SELECT min(created_at) FROM guest_identities", Timestamp.class);
            var identitySince = firstIdentity == null ? since : firstIdentity.toInstant().atZone(r.zone()).toLocalDate();
            var returning = daily("SELECT (e.occurred_at AT TIME ZONE ?)::date d, count(DISTINCT e.guest_id) n FROM analytics_events e JOIN guest_identities g ON g.id=e.guest_id WHERE e.occurred_at>=? AND e.occurred_at<? AND (g.created_at AT TIME ZONE ?)::date < (e.occurred_at AT TIME ZONE ?)::date GROUP BY d", r, r.zone().getId(), r.zone().getId());

            var c1 = new LinkedHashMap<String,Map.Entry<Map<LocalDate,? extends Number>,LocalDate>>();
            c1.put("activeIdentities", col(dau, since));
            result.put("dailyActive", series(r, c1));
            var c2 = new LinkedHashMap<String,Map.Entry<Map<LocalDate,? extends Number>,LocalDate>>();
            c2.put("started", col(started, since)); c2.put("completed", col(completed, LocalDate.MIN));
            result.put("matches", series(r, c2));
            var c3 = new LinkedHashMap<String,Map.Entry<Map<LocalDate,? extends Number>,LocalDate>>();
            c3.put("roomsCreated", col(rooms, since));
            result.put("roomsCreated", series(r, c3));
            var c4 = new LinkedHashMap<String,Map.Entry<Map<LocalDate,? extends Number>,LocalDate>>();
            c4.put("peakOnline", col(peak, sampleSince));
            result.put("peakConcurrent", series(r, c4));
            var c5 = new LinkedHashMap<String,Map.Entry<Map<LocalDate,? extends Number>,LocalDate>>();
            c5.put("newIdentities", col(newIds, identitySince)); c5.put("returningIdentities", col(returning, since));
            result.put("newVsReturning", series(r, c5));

            var popular = new ArrayList<Map<String,Object>>();
            var startedByGame = new HashMap<String,Long>(); var completedByGame = new HashMap<String,Long>();
            jdbc.query("SELECT game_type,count(*) n FROM analytics_events WHERE event_type='MATCH_STARTED' AND occurred_at>=? AND occurred_at<? GROUP BY game_type",
                    rs -> { startedByGame.put(rs.getString("game_type"), rs.getLong("n")); }, ts(r.start()), ts(r.end()));
            jdbc.query("SELECT game_type,count(*) n FROM game_sessions WHERE status IN ('GAME_COMPLETED','COMPLETED') AND completed_at>=? AND completed_at<? GROUP BY game_type",
                    rs -> { completedByGame.put(rs.getString("game_type"), rs.getLong("n")); }, ts(r.start()), ts(r.end()));
            boolean covered = since != null && !since.isAfter(r.from());
            for (var g : GameCatalog.all()) {
                var row = new LinkedHashMap<String,Object>();
                row.put("game", g.name()); row.put("gameType", g.type());
                row.put("started", since == null ? null : startedByGame.getOrDefault(g.type(), 0L));
                row.put("completed", completedByGame.getOrDefault(g.type(), 0L));
                popular.add(row);
            }
            popular.sort(Comparator.comparingLong(m -> -((Number) m.get("completed")).longValue()));
            result.put("popularGames", popular);
            result.put("startedCountsCoverWholeRange", covered);
            result.put("completionDistribution", outcomes(r.start(), r.end(), null));
            result.put("hourly", hourly(r));
            return result;
        });
    }

    /** Outcomes of matches started in the window (cohort). */
    public Map<String,Object> outcomes(Instant start, Instant end, String game) {
        var args = new ArrayList<Object>(List.of(ts(start), ts(end)));
        String gameFilter = game == null ? "" : " AND s.game_type=?";
        if (game != null) args.add(game);
        var row = jdbc.queryForMap("""
                SELECT count(*) started,
                 count(*) FILTER (WHERE o.outcome='MATCH_COMPLETED') completed,
                 count(*) FILTER (WHERE o.outcome='MATCH_CANCELLED') cancelled,
                 count(*) FILTER (WHERE o.outcome='MATCH_ABANDONED') abandoned
                FROM analytics_events s LEFT JOIN LATERAL (SELECT c.event_type outcome FROM analytics_events c WHERE c.match_id=s.match_id AND c.event_type IN ('MATCH_COMPLETED','MATCH_CANCELLED','MATCH_ABANDONED') LIMIT 1) o ON true
                WHERE s.event_type='MATCH_STARTED' AND s.occurred_at>=? AND s.occurred_at<?""" + gameFilter, args.toArray());
        long started = ((Number) row.get("started")).longValue(), completed = ((Number) row.get("completed")).longValue(),
                cancelled = ((Number) row.get("cancelled")).longValue(), abandoned = ((Number) row.get("abandoned")).longValue();
        var map = new LinkedHashMap<String,Object>();
        map.put("started", started); map.put("completed", completed); map.put("cancelled", cancelled); map.put("abandoned", abandoned);
        map.put("inProgressOrUnknown", started - completed - cancelled - abandoned);
        map.put("completionRate", ratio(completed, started)); map.put("abandonmentRate", ratio(abandoned, started));
        return map;
    }

    private Map<String,Object> hourly(Range r) {
        var hours = new long[24]; var grid = new long[7][24];
        boolean[] any = {false};
        jdbc.query("SELECT extract(isodow FROM occurred_at AT TIME ZONE ?)::int dow, extract(hour FROM occurred_at AT TIME ZONE ?)::int h, count(*) n FROM analytics_events WHERE occurred_at>=? AND occurred_at<? AND event_type IN " + ACTIVE_ROOM_EVENTS + " GROUP BY dow,h",
                rs -> { any[0] = true; int h = rs.getInt("h"); long n = rs.getLong("n"); hours[h] += n; grid[rs.getInt("dow") - 1][h] += n; },
                r.zone().getId(), r.zone().getId(), ts(r.start()), ts(r.end()));
        var hourly = new ArrayList<Map<String,Object>>();
        for (int h = 0; h < 24; h++) hourly.add(Map.of("hour", h, "events", hours[h]));
        var heat = new ArrayList<Map<String,Object>>();
        String[] days = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        for (int d = 0; d < 7; d++) for (int h = 0; h < 24; h++) heat.add(Map.of("day", days[d], "hour", h, "events", grid[d][h]));
        var map = new LinkedHashMap<String,Object>();
        map.put("available", instrumentedSince(r.zone()) != null);
        map.put("definition", "Room creations, joins, match participations and reconnections, by local hour.");
        map.put("byHour", hourly); map.put("heatmap", heat); map.put("hasData", any[0]);
        return map;
    }

    // ------------------------------------------------------------------ player analytics
    public Map<String,Object> players(Range r) {
        return cached("players|" + r.key(), 60, () -> {
            var result = new LinkedHashMap<String,Object>();
            var since = instrumentedSince(r.zone());
            var end = r.end();
            result.put("instrumentedSince", since == null ? null : since.toString());
            var metrics = period(r.start(), end);
            result.put("period", metrics);
            Long wau = since == null ? null : count("SELECT count(DISTINCT guest_id) FROM analytics_events WHERE guest_id IS NOT NULL AND occurred_at>=? AND occurred_at<?", ts(end.minus(Duration.ofDays(7))), ts(end));
            Long mau = since == null ? null : count("SELECT count(DISTINCT guest_id) FROM analytics_events WHERE guest_id IS NOT NULL AND occurred_at>=? AND occurred_at<?", ts(end.minus(Duration.ofDays(30))), ts(end));
            result.put("weeklyActive", wau); result.put("monthlyActive", mau);
            result.put("weeklyActiveFullyMeasured", coversPeriod(end.minus(Duration.ofDays(7))));
            result.put("monthlyActiveFullyMeasured", coversPeriod(end.minus(Duration.ofDays(30))));
            var peak = jdbc.queryForList("SELECT online_players,sampled_at FROM platform_load_samples WHERE sampled_at>=? AND sampled_at<? ORDER BY online_players DESC, sampled_at DESC LIMIT 1", ts(r.start()), ts(end));
            result.put("peakConcurrent", peak.isEmpty() ? null : Map.of("players", peak.getFirst().get("online_players"), "at", ((Timestamp) peak.getFirst().get("sampled_at")).toInstant()));
            long participations = count("SELECT count(*) FROM analytics_events WHERE event_type='MATCH_PARTICIPANT' AND occurred_at>=? AND occurred_at<?", ts(r.start()), ts(end));
            long participants = count("SELECT count(DISTINCT guest_id) FROM analytics_events WHERE event_type='MATCH_PARTICIPANT' AND occurred_at>=? AND occurred_at<?", ts(r.start()), ts(end));
            result.put("matchesPerActivePlayer", since == null ? null : ratio(participations, participants));
            result.put("retention", retention(r));
            return result;
        });
    }

    /** Day-N retention for identities created in the range whose day N has fully elapsed. */
    public List<Map<String,Object>> retention(Range r) {
        var today = LocalDate.now(clock.withZone(r.zone()));
        var since = instrumentedSince(r.zone());
        var out = new ArrayList<Map<String,Object>>();
        for (int n : new int[]{1, 7, 30}) {
            var lastCohortDay = today.minusDays(n + 1L);
            var cohortEnd = r.to().isBefore(lastCohortDay) ? r.to() : lastCohortDay;
            var row = new LinkedHashMap<String,Object>(); row.put("day", n);
            if (since == null || cohortEnd.isBefore(r.from())) { row.put("cohort", 0); row.put("retained", 0); row.put("rate", null); row.put("note", "Not enough elapsed time for this cohort yet."); out.add(row); continue; }
            var stats = jdbc.queryForMap("""
                    SELECT count(*) cohort, count(*) FILTER (WHERE EXISTS (
                      SELECT 1 FROM analytics_events e WHERE e.guest_id=g.id AND (e.occurred_at AT TIME ZONE ?)::date = (g.created_at AT TIME ZONE ?)::date + ?)) retained
                    FROM guest_identities g WHERE g.created_at>=? AND g.created_at<?""",
                    r.zone().getId(), r.zone().getId(), n, ts(r.from().atStartOfDay(r.zone()).toInstant()), ts(cohortEnd.plusDays(1).atStartOfDay(r.zone()).toInstant()));
            long cohort = ((Number) stats.get("cohort")).longValue(), retained = ((Number) stats.get("retained")).longValue();
            row.put("cohort", cohort); row.put("retained", retained); row.put("rate", ratio(retained, cohort));
            row.put("cohortRange", Map.of("from", r.from().toString(), "to", cohortEnd.toString()));
            out.add(row);
        }
        return out;
    }

    // ------------------------------------------------------------------ game analytics
    public List<Map<String,Object>> games(Range r) {
        return cached("games|" + r.key(), 60, () -> {
            var out = new ArrayList<Map<String,Object>>();
            boolean instrumented = instrumentedSince(r.zone()) != null;
            for (var g : GameCatalog.all()) out.add(gameStats(g.type(), r.start(), r.end(), instrumented));
            return out;
        });
    }

    public Map<String,Object> gameStats(String type, Instant start, Instant end, boolean instrumented) {
        var row = new LinkedHashMap<String,Object>();
        row.put("gameType", type); row.put("game", GameCatalog.name(type));
        var outcome = outcomes(start, end, type);
        row.put("roomsCreated", instrumented ? count("SELECT count(*) FROM analytics_events WHERE event_type='ROOM_CREATED' AND game_type=? AND occurred_at>=? AND occurred_at<?", type, ts(start), ts(end)) : null);
        row.put("matchesStarted", instrumented ? outcome.get("started") : null);
        row.put("matchesCompletedInCohort", instrumented ? outcome.get("completed") : null);
        row.put("completionRate", outcome.get("completionRate"));
        row.put("abandonmentRate", outcome.get("abandonmentRate"));
        long completedTotal = count("SELECT count(*) FROM game_sessions WHERE game_type=? AND status IN ('GAME_COMPLETED','COMPLETED') AND completed_at>=? AND completed_at<?", type, ts(start), ts(end));
        row.put("matchesCompleted", completedTotal);
        Double avgDuration = jdbc.queryForObject("SELECT avg(extract(epoch FROM completed_at-started_at)) FROM game_sessions WHERE game_type=? AND status IN ('GAME_COMPLETED','COMPLETED') AND completed_at>=? AND completed_at<?", Double.class, type, ts(start), ts(end));
        row.put("averageDurationSeconds", avgDuration);
        Double avgPlayers = jdbc.queryForObject("SELECT avg(n) FROM (SELECT count(*) n FROM game_session_players p JOIN game_sessions s ON s.id=p.game_session_id WHERE s.game_type=? AND s.started_at>=? AND s.started_at<? GROUP BY s.id) x", Double.class, type, ts(start), ts(end));
        row.put("averagePlayersPerMatch", avgPlayers);
        long completedEvents = count("SELECT count(*) FROM analytics_events WHERE event_type='MATCH_COMPLETED' AND game_type=? AND occurred_at>=? AND occurred_at<?", type, ts(start), ts(end));
        long rematched = count("""
                SELECT count(*) FROM analytics_events c WHERE c.event_type='MATCH_COMPLETED' AND c.game_type=? AND c.occurred_at>=? AND c.occurred_at<?
                 AND EXISTS (SELECT 1 FROM analytics_events n WHERE n.event_type='REMATCH_STARTED' AND n.room_code=c.room_code AND n.occurred_at>c.occurred_at AND n.occurred_at<c.occurred_at + interval '30 minutes')""", type, ts(start), ts(end));
        row.put("rematchRate", instrumented ? ratio(rematched, completedEvents) : null);
        var peak = jdbc.queryForObject("SELECT max((per_game->?->>'players')::int) FROM platform_load_samples WHERE sampled_at>=? AND sampled_at<?", Integer.class, type, ts(start), ts(end));
        row.put("peakConcurrentPlayers", peak);
        if(type.equals("CODE_BREAKER")){
            var stats=jdbc.queryForMap("SELECT avg(c.guess_count) average_guesses,avg(CASE WHEN c.winner_id IS NULL THEN 1.0 ELSE 0 END) draw_rate,avg(CASE WHEN c.completion_reason IN ('TIMEOUT_FORFEIT','DISCONNECT_FORFEIT','RESIGNED','PLAYER_LEFT','ADMIN_REMOVED') THEN 1.0 ELSE 0 END) forfeit_rate FROM code_breaker_match_results c JOIN game_sessions s ON s.id=c.game_session_id WHERE s.status='COMPLETED' AND s.completed_at>=? AND s.completed_at<?",ts(start),ts(end));
            row.put("averageGuesses",stats.get("average_guesses"));row.put("drawRate",stats.get("draw_rate"));row.put("forfeitRate",stats.get("forfeit_rate"));
            row.put("difficultyDistribution",jdbc.queryForList("SELECT c.difficulty,count(*) matches FROM code_breaker_match_results c JOIN game_sessions s ON s.id=c.game_session_id WHERE s.completed_at>=? AND s.completed_at<? GROUP BY c.difficulty ORDER BY c.difficulty",ts(start),ts(end)));
        }
        return row;
    }

    // ------------------------------------------------------------------ acquisition & funnel
    public Map<String,Object> acquisition(Range r) {
        return cached("acq|" + r.key(), 60, () -> {
            var result = new LinkedHashMap<String,Object>();
            var s = ts(r.start()); var e = ts(r.end());
            var since = instrumentedSince(r.zone());
            result.put("instrumentedSince", since == null ? null : since.toString());
            result.put("visits", count("SELECT count(DISTINCT session_id) FROM analytics_events WHERE event_type='PAGE_VIEWED' AND occurred_at>=? AND occurred_at<?", s, e));
            result.put("pageViews", count("SELECT count(*) FROM analytics_events WHERE event_type='PAGE_VIEWED' AND occurred_at>=? AND occurred_at<?", s, e));
            result.put("gamePageViews", count("SELECT count(*) FROM analytics_events WHERE event_type='GAME_PAGE_VIEWED' AND occurred_at>=? AND occurred_at<?", s, e));
            result.put("roomsCreated", count("SELECT count(*) FROM analytics_events WHERE event_type='ROOM_CREATED' AND occurred_at>=? AND occurred_at<?", s, e));
            result.put("roomJoins", count("SELECT count(*) FROM analytics_events WHERE event_type='ROOM_JOINED' AND occurred_at>=? AND occurred_at<?", s, e));
            result.put("invitationsShared", count("SELECT count(*) FROM analytics_events WHERE event_type='INVITATION_SHARED' AND occurred_at>=? AND occurred_at<?", s, e));
            result.put("invitationsOpened", count("SELECT count(*) FROM analytics_events WHERE event_type='INVITATION_OPENED' AND occurred_at>=? AND occurred_at<?", s, e));
            result.put("invitationsJoined", count("SELECT count(*) FROM analytics_events WHERE event_type='INVITATION_JOINED' AND occurred_at>=? AND occurred_at<?", s, e));
            result.put("gamePagesByGame", breakdown("SELECT game_type k, count(*) n FROM analytics_events WHERE event_type='GAME_PAGE_VIEWED' AND occurred_at>=? AND occurred_at<? AND game_type IS NOT NULL GROUP BY k ORDER BY n DESC LIMIT 20", s, e, true));
            result.put("referrers", breakdown("SELECT COALESCE(metadata->>'referrer','Direct / none') k, count(DISTINCT session_id) n FROM analytics_events WHERE event_type='PAGE_VIEWED' AND occurred_at>=? AND occurred_at<? GROUP BY k ORDER BY n DESC LIMIT 10", s, e, false));
            result.put("campaigns", breakdown("SELECT metadata->>'utmSource' k, count(DISTINCT session_id) n FROM analytics_events WHERE event_type='PAGE_VIEWED' AND occurred_at>=? AND occurred_at<? AND metadata->>'utmSource' IS NOT NULL GROUP BY k ORDER BY n DESC LIMIT 10", s, e, false));
            result.put("devices", breakdown("SELECT metadata->>'device' k, count(DISTINCT session_id) n FROM analytics_events WHERE event_type='PAGE_VIEWED' AND occurred_at>=? AND occurred_at<? AND metadata->>'device' IS NOT NULL GROUP BY k ORDER BY n DESC", s, e, false));
            result.put("browsers", breakdown("SELECT metadata->>'browser' k, count(DISTINCT session_id) n FROM analytics_events WHERE event_type='PAGE_VIEWED' AND occurred_at>=? AND occurred_at<? AND metadata->>'browser' IS NOT NULL GROUP BY k ORDER BY n DESC", s, e, false));
            result.put("geography", Map.of("available", false, "note", "Not collected. No privacy-preserving geolocation integration is configured, and IP addresses are never stored."));
            return result;
        });
    }

    private List<Map<String,Object>> breakdown(String sql, Timestamp s, Timestamp e, boolean gameNames) {
        return jdbc.query(sql, (rs, i) -> Map.<String,Object>of("label", gameNames ? GameCatalog.name(rs.getString("k")) : rs.getString("k"), "value", rs.getLong("n")), s, e);
    }

    /**
     * Two correlated segments: browser sessions (visit → game page) and guest identities (room → match → completion →
     * rematch). The hand-off between segments is not correlated, so no conversion percentage is given across it.
     */
    public Map<String,Object> funnel(Range r) {
        return cached("funnel|" + r.key(), 60, () -> {
            var s = ts(r.start()); var e = ts(r.end());
            long visits = count("SELECT count(DISTINCT session_id) FROM analytics_events WHERE event_type='PAGE_VIEWED' AND occurred_at>=? AND occurred_at<?", s, e);
            long gameVisits = count("SELECT count(DISTINCT session_id) FROM analytics_events WHERE event_type='GAME_PAGE_VIEWED' AND occurred_at>=? AND occurred_at<? AND session_id IN (SELECT session_id FROM analytics_events WHERE event_type='PAGE_VIEWED' AND occurred_at>=? AND occurred_at<?)", s, e, s, e);
            long gameVisitsAll = count("SELECT count(DISTINCT session_id) FROM analytics_events WHERE event_type='GAME_PAGE_VIEWED' AND occurred_at>=? AND occurred_at<?", s, e);
            // Each identity stage is a subset of the previous one, so the step percentages are genuine conversions.
            var identity = jdbc.queryForMap("""
                    WITH entered AS (SELECT DISTINCT guest_id FROM analytics_events WHERE event_type IN ('ROOM_CREATED','ROOM_JOINED') AND guest_id IS NOT NULL AND occurred_at>=? AND occurred_at<?),
                    part AS (SELECT p.guest_id, p.match_id, COALESCE((p.metadata->>'rematch')::boolean,false) rematch FROM analytics_events p JOIN entered USING (guest_id)
                             WHERE p.event_type='MATCH_PARTICIPANT' AND p.occurred_at>=? AND p.occurred_at<?),
                    done AS (SELECT DISTINCT part.guest_id FROM part WHERE EXISTS (SELECT 1 FROM analytics_events c WHERE c.match_id=part.match_id AND c.event_type='MATCH_COMPLETED'))
                    SELECT (SELECT count(*) FROM entered) entered, (SELECT count(DISTINCT guest_id) FROM part) started, (SELECT count(*) FROM done) completed,
                     (SELECT count(DISTINCT guest_id) FROM part WHERE rematch AND guest_id IN (SELECT guest_id FROM done)) rematched""", s, e, s, e);
            long entered = ((Number) identity.get("entered")).longValue(), started = ((Number) identity.get("started")).longValue(),
                    completed = ((Number) identity.get("completed")).longValue(), rematched = ((Number) identity.get("rematched")).longValue();
            var stages = new ArrayList<Map<String,Object>>();
            stages.add(stage("Website visit", "Browser sessions", visits, null, "sessions"));
            stages.add(stage("Game page visit", "Browser sessions that also visited a game page", gameVisits, ratio(gameVisits, visits), "sessions"));
            stages.add(stage("Created or joined a room", "Guest identities", entered, null, "identities"));
            stages.add(stage("Match started", "Of those identities, played in a started match", started, ratio(started, entered), "identities"));
            stages.add(stage("Match completed", "Of those, played in a match that reached its normal end", completed, ratio(completed, started), "identities"));
            stages.add(stage("Rematch", "Of those, played a rematch", rematched, ratio(rematched, completed), "identities"));
            var result = new LinkedHashMap<String,Object>();
            result.put("stages", stages);
            result.put("gamePageSessionsTotal", gameVisitsAll);
            result.put("note", "Browser sessions and guest identities cannot be reliably linked (an identity is only created when a player first enters a room), so no conversion rate is shown between the visit and room stages.");
            return result;
        });
    }

    private static Map<String,Object> stage(String name, String unit, long value, Double fromPrevious, String segment) {
        var m = new LinkedHashMap<String,Object>();
        m.put("stage", name); m.put("definition", unit); m.put("value", value); m.put("conversionFromPrevious", fromPrevious); m.put("segment", segment);
        return m;
    }
}
