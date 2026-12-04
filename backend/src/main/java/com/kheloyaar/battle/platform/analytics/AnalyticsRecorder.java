package com.kheloyaar.battle.platform.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Non-blocking analytics sink. Game threads only enqueue (O(1), never touches the database); a scheduler drains
 * the bounded queue in batches. When the queue is full, events are dropped and counted rather than slowing play.
 */
@Component
public class AnalyticsRecorder {
    public enum Source { SERVER, CLIENT }
    public record Event(UUID id, String type, Instant occurredAt, Source source, UUID guestId, String sessionId,
            String gameType, String roomCode, UUID matchId, Map<String,Object> metadata) {}
    private record Touch(Instant seenAt, String name, String avatar) {}

    static final int CAPACITY = 20_000;
    private final BlockingQueue<Event> queue = new ArrayBlockingQueue<>(CAPACITY);
    private final ConcurrentHashMap<UUID,Touch> touches = new ConcurrentHashMap<>();
    private final AtomicLong dropped = new AtomicLong(), written = new AtomicLong(), failures = new AtomicLong();
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final Clock clock;

    public AnalyticsRecorder(JdbcTemplate jdbc, ObjectMapper json, Clock clock) { this.jdbc = jdbc; this.json = json; this.clock = clock; }

    public void server(String type, UUID guestId, String gameType, String roomCode, UUID matchId, Map<String,Object> metadata) {
        offer(new Event(UUID.randomUUID(), type, clock.instant(), Source.SERVER, guestId, null, gameType, roomCode, matchId, metadata == null ? Map.of() : metadata));
    }

    public void offer(Event event) { if (!queue.offer(event)) dropped.incrementAndGet(); }

    /** Records that a guest identity was active, optionally with its latest public display name. */
    public void touch(UUID guestId, String name, String avatar) {
        if (guestId == null) return;
        var now = clock.instant();
        touches.merge(guestId, new Touch(now, name, avatar), (old, fresh) ->
                new Touch(fresh.seenAt(), fresh.name() == null ? old.name() : fresh.name(), fresh.avatar() == null ? old.avatar() : fresh.avatar()));
    }

    @Scheduled(fixedDelay = 3000)
    public void flush() {
        drainEvents();
        drainTouches();
    }

    private void drainEvents() {
        var batch = new ArrayList<Event>(1000);
        while (queue.drainTo(batch, 1000) > 0) {
            try {
                jdbc.batchUpdate("INSERT INTO analytics_events(id,event_type,occurred_at,source,guest_id,session_id,game_type,room_code,match_id,metadata) VALUES(?,?,?,?,?,?,?,?,?,?::jsonb) ON CONFLICT(id) DO NOTHING",
                        batch, batch.size(), (ps, e) -> {
                            ps.setObject(1, e.id()); ps.setString(2, e.type()); ps.setTimestamp(3, Timestamp.from(e.occurredAt()));
                            ps.setString(4, e.source().name()); ps.setObject(5, e.guestId()); ps.setString(6, e.sessionId());
                            ps.setString(7, e.gameType()); ps.setString(8, e.roomCode()); ps.setObject(9, e.matchId());
                            try { ps.setString(10, json.writeValueAsString(e.metadata())); } catch (Exception x) { ps.setString(10, "{}"); }
                        });
                written.addAndGet(batch.size());
            } catch (RuntimeException e) {
                failures.incrementAndGet();
                dropped.addAndGet(batch.size());
                LoggerFactory.getLogger(getClass()).warn("Analytics batch of {} events could not be written", batch.size(), e);
            }
            batch.clear();
        }
    }

    private void drainTouches() {
        if (touches.isEmpty()) return;
        var pending = new ArrayList<Map.Entry<UUID,Touch>>();
        for (var key : List.copyOf(touches.keySet())) { var t = touches.remove(key); if (t != null) pending.add(Map.entry(key, t)); }
        try {
            jdbc.batchUpdate("UPDATE guest_identities SET last_seen_at=GREATEST(last_seen_at,?),latest_display_name=COALESCE(?,latest_display_name),latest_avatar=COALESCE(?,latest_avatar) WHERE id=?",
                    pending, pending.size(), (ps, e) -> {
                        ps.setTimestamp(1, Timestamp.from(e.getValue().seenAt())); ps.setString(2, e.getValue().name());
                        ps.setString(3, e.getValue().avatar()); ps.setObject(4, e.getKey());
                    });
        } catch (RuntimeException e) {
            failures.incrementAndGet();
            LoggerFactory.getLogger(getClass()).warn("Guest activity timestamps could not be written", e);
        }
    }

    public Map<String,Object> health() {
        return Map.of("queued", queue.size(), "capacity", CAPACITY, "written", written.get(), "dropped", dropped.get(), "writeFailures", failures.get());
    }
}
