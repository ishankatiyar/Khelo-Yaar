package com.kheloyaar.battle.platform.announcements;

import com.kheloyaar.battle.admin.dto.PageResult;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.platform.GameCatalog;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Public announcements. Content is stored and served as plain text only (no HTML or markup is ever interpreted);
 * control characters are rejected and the public frontend renders it as text nodes.
 */
@Service
public class AnnouncementService {
    public static final List<String> TYPES = List.of("GENERAL", "NEW_GAME", "MAINTENANCE", "SERVICE_UPDATE");
    public static final List<String> PRIORITIES = List.of("LOW", "NORMAL", "HIGH", "CRITICAL");

    public record Announcement(UUID id, String title, String message, String type, String priority, String targetGame,
            Instant startsAt, Instant expiresAt, boolean active, Instant archivedAt, Instant createdAt, Instant updatedAt, String state) {}
    public record PublicAnnouncement(UUID id, String title, String message, String type, String priority, String targetGame, Instant startsAt, Instant expiresAt) {}
    public record Draft(String title, String message, String type, String priority, String targetGame, Instant startsAt, Instant expiresAt, Boolean active) {}

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private volatile List<PublicAnnouncement> liveCache = List.of();
    private volatile Instant liveCachedAt = Instant.EPOCH;

    public AnnouncementService(JdbcTemplate jdbc, Clock clock) { this.jdbc = jdbc; this.clock = clock; }

    private Announcement map(ResultSet rs, int i) throws SQLException {
        var now = clock.instant();
        var starts = rs.getTimestamp("starts_at").toInstant();
        var expires = instant(rs.getTimestamp("expires_at"));
        var archived = instant(rs.getTimestamp("archived_at"));
        boolean active = rs.getBoolean("active");
        String state = archived != null ? "ARCHIVED" : !active ? "INACTIVE" : expires != null && !now.isBefore(expires) ? "EXPIRED" : now.isBefore(starts) ? "SCHEDULED" : "LIVE";
        return new Announcement(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("message"), rs.getString("announcement_type"),
                rs.getString("priority"), rs.getString("target_game"), starts, expires, active, archived,
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), state);
    }

    /** Live announcements for the public site; cached briefly so page loads never hit the database. */
    public List<PublicAnnouncement> live() {
        var now = clock.instant();
        if (Duration.between(liveCachedAt, now).toSeconds() < 15) return liveCache;
        var rows = jdbc.query("SELECT * FROM announcements WHERE active AND archived_at IS NULL AND starts_at<=? AND (expires_at IS NULL OR expires_at>?) ORDER BY CASE priority WHEN 'CRITICAL' THEN 0 WHEN 'HIGH' THEN 1 WHEN 'NORMAL' THEN 2 ELSE 3 END, starts_at DESC LIMIT 5",
                this::map, Timestamp.from(now), Timestamp.from(now));
        liveCache = rows.stream().map(a -> new PublicAnnouncement(a.id(), a.title(), a.message(), a.type(), a.priority(), a.targetGame(), a.startsAt(), a.expiresAt())).toList();
        liveCachedAt = now;
        return liveCache;
    }

    public void invalidate() { liveCachedAt = Instant.EPOCH; }

    public PageResult<Announcement> list(String state, int page, int size) {
        var now = Timestamp.from(clock.instant());
        var args = new ArrayList<Object>();
        String where;
        switch (state == null ? "" : state) {
            case "LIVE" -> { where = " WHERE active AND archived_at IS NULL AND starts_at<=? AND (expires_at IS NULL OR expires_at>?)"; args.add(now); args.add(now); }
            case "SCHEDULED" -> { where = " WHERE active AND archived_at IS NULL AND starts_at>?"; args.add(now); }
            case "INACTIVE" -> where = " WHERE NOT active AND archived_at IS NULL";
            case "EXPIRED" -> { where = " WHERE archived_at IS NULL AND expires_at<=?"; args.add(now); }
            case "ARCHIVED" -> where = " WHERE archived_at IS NOT NULL";
            default -> where = " WHERE archived_at IS NULL";
        }
        long total = jdbc.queryForObject("SELECT count(*) FROM announcements" + where, Long.class, args.toArray());
        args.add(size); args.add((long) page * size);
        return new PageResult<>(jdbc.query("SELECT * FROM announcements" + where + " ORDER BY starts_at DESC LIMIT ? OFFSET ?", this::map, args.toArray()), page, size, total);
    }

    public Announcement get(UUID id) {
        var rows = jdbc.query("SELECT * FROM announcements WHERE id=?", this::map, id);
        if (rows.isEmpty()) throw new GameException(HttpStatus.NOT_FOUND, "ANNOUNCEMENT_NOT_FOUND", "Announcement not found.");
        return rows.getFirst();
    }

    public Announcement create(Draft d) {
        var clean = validate(d, null);
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update("INSERT INTO announcements(id,title,message,announcement_type,priority,target_game,starts_at,expires_at,active,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                id, clean.title(), clean.message(), clean.type(), clean.priority(), clean.targetGame(), Timestamp.from(clean.startsAt()),
                clean.expiresAt() == null ? null : Timestamp.from(clean.expiresAt()), clean.active(), now, now);
        invalidate();
        return get(id);
    }

    public Announcement update(UUID id, Draft d) {
        var current = get(id);
        if (current.archivedAt() != null) throw new GameException(HttpStatus.CONFLICT, "ANNOUNCEMENT_ARCHIVED", "Archived announcements cannot be edited.");
        var merged = new Draft(d.title() == null ? current.title() : d.title(), d.message() == null ? current.message() : d.message(),
                d.type() == null ? current.type() : d.type(), d.priority() == null ? current.priority() : d.priority(),
                d.targetGame() == null ? current.targetGame() : d.targetGame().isBlank() ? null : d.targetGame(),
                d.startsAt() == null ? current.startsAt() : d.startsAt(), d.expiresAt() == null ? current.expiresAt() : d.expiresAt(),
                d.active() == null ? current.active() : d.active());
        var clean = validate(merged, current);
        jdbc.update("UPDATE announcements SET title=?,message=?,announcement_type=?,priority=?,target_game=?,starts_at=?,expires_at=?,active=?,updated_at=? WHERE id=?",
                clean.title(), clean.message(), clean.type(), clean.priority(), clean.targetGame(), Timestamp.from(clean.startsAt()),
                clean.expiresAt() == null ? null : Timestamp.from(clean.expiresAt()), clean.active(), Timestamp.from(clock.instant()), id);
        invalidate();
        return get(id);
    }

    /** Removes an expiry so a previously expiring announcement can be made indefinite. */
    public Announcement clearExpiry(UUID id) {
        jdbc.update("UPDATE announcements SET expires_at=NULL,updated_at=? WHERE id=? AND archived_at IS NULL", Timestamp.from(clock.instant()), id);
        invalidate();
        return get(id);
    }

    public Announcement archive(UUID id) {
        if (jdbc.update("UPDATE announcements SET archived_at=?,active=false,updated_at=? WHERE id=? AND archived_at IS NULL", Timestamp.from(clock.instant()), Timestamp.from(clock.instant()), id) == 0)
            throw new GameException(HttpStatus.CONFLICT, "ANNOUNCEMENT_ARCHIVED", "This announcement is already archived or does not exist.");
        invalidate();
        return get(id);
    }

    private record Clean(String title, String message, String type, String priority, String targetGame, Instant startsAt, Instant expiresAt, boolean active) {}

    private Clean validate(Draft d, Announcement current) {
        String title = plain(d.title(), 120, "title");
        String message = plain(d.message(), 1000, "message");
        if (d.type() == null || !TYPES.contains(d.type())) throw GameException.bad("INVALID_ANNOUNCEMENT", "Choose an announcement type.");
        if (d.priority() == null || !PRIORITIES.contains(d.priority())) throw GameException.bad("INVALID_ANNOUNCEMENT", "Choose a priority.");
        String target = d.targetGame() == null || d.targetGame().isBlank() ? null : d.targetGame();
        if (target != null && GameCatalog.find(target).isEmpty()) throw GameException.bad("INVALID_ANNOUNCEMENT", "Choose a known game or the whole platform.");
        var starts = d.startsAt() == null ? clock.instant() : d.startsAt();
        if (d.expiresAt() != null && !d.expiresAt().isAfter(starts)) throw GameException.bad("INVALID_ANNOUNCEMENT", "The expiry must be after the start time.");
        return new Clean(title, message, d.type(), d.priority(), target, starts, d.expiresAt(), d.active() == null || d.active());
    }

    /** Plain text only: trims, rejects control characters (other than newlines in messages) and enforces a length. */
    static String plain(String value, int max, String field) {
        String text = value == null ? "" : value.strip().replace("\r\n", "\n");
        if (text.isEmpty() || text.length() > max) throw GameException.bad("INVALID_ANNOUNCEMENT", "The " + field + " must be 1–" + max + " characters.");
        if (text.chars().anyMatch(c -> (c < 0x20 && c != '\n') || c == 0x7f || (c >= 0x202a && c <= 0x202e)))
            throw GameException.bad("INVALID_ANNOUNCEMENT", "The " + field + " contains unsupported control characters.");
        if (field.equals("title") && text.contains("\n")) throw GameException.bad("INVALID_ANNOUNCEMENT", "The title must be a single line.");
        return text;
    }

    private static Instant instant(Timestamp t) { return t == null ? null : t.toInstant(); }
}
