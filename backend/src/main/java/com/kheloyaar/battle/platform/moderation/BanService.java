package com.kheloyaar.battle.platform.moderation;

import com.kheloyaar.battle.common.GameException;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Guest-identity bans. Enforcement reads an in-memory index of active bans so gameplay never queries the
 * database; PostgreSQL is the source of truth and survives restarts. A guest identity is an anonymous browser
 * credential, not a person: clearing browser storage creates a new identity, so bans deter rather than guarantee.
 */
@Service
public class BanService {
    public record Ban(UUID id, UUID guestId, String reason, Instant createdAt, Instant expiresAt, Instant revokedAt, String revokeReason) {
        public boolean activeAt(Instant now) { return revokedAt == null && (expiresAt == null || now.isBefore(expiresAt)); }
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;
    /** guestId -> expiry (Instant.MAX for indefinite). */
    private final Map<UUID,Instant> active = new ConcurrentHashMap<>();

    public BanService(JdbcTemplate jdbc, Clock clock) { this.jdbc = jdbc; this.clock = clock; }

    @EventListener(ApplicationReadyEvent.class)
    public void load() {
        try {
            active.clear();
            jdbc.query("SELECT guest_id,expires_at FROM player_bans WHERE revoked_at IS NULL AND (expires_at IS NULL OR expires_at>now())", rs -> {
                var expiry = rs.getTimestamp("expires_at");
                active.merge(rs.getObject("guest_id", UUID.class), expiry == null ? Instant.MAX : expiry.toInstant(), (a, b) -> a.isAfter(b) ? a : b);
            });
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(getClass()).error("Active bans could not be loaded", e);
        }
    }

    public boolean isBanned(UUID guestId) {
        if (guestId == null) return false;
        var until = active.get(guestId);
        if (until == null) return false;
        if (clock.instant().isBefore(until)) return true;
        active.remove(guestId, until); // expired naturally
        return false;
    }

    public void requireNotBanned(UUID guestId) {
        if (isBanned(guestId)) throw new GameException(HttpStatus.FORBIDDEN, "PLAYER_BANNED",
                "This guest profile is temporarily restricted from Khelo Yaar games.");
    }

    public Ban ban(UUID guestId, String reason, Instant expiresAt) {
        var now = clock.instant();
        if (expiresAt != null && !expiresAt.isAfter(now)) throw GameException.bad("INVALID_EXPIRY", "The ban expiry must be in the future.");
        if (expiresAt != null && expiresAt.isAfter(now.plus(Duration.ofDays(3650)))) throw GameException.bad("INVALID_EXPIRY", "Use an indefinite ban instead of an expiry more than ten years away.");
        var ban = new Ban(UUID.randomUUID(), guestId, reason, now, expiresAt, null, null);
        jdbc.update("INSERT INTO player_bans(id,guest_id,reason,created_at,expires_at) VALUES(?,?,?,?,?)",
                ban.id(), guestId, reason, Timestamp.from(now), expiresAt == null ? null : Timestamp.from(expiresAt));
        active.merge(guestId, expiresAt == null ? Instant.MAX : expiresAt, (a, b) -> a.isAfter(b) ? a : b);
        return ban;
    }

    /** Revokes every active ban for the identity. Returns how many were revoked. */
    public int unban(UUID guestId, String reason) {
        int changed = jdbc.update("UPDATE player_bans SET revoked_at=?,revoke_reason=? WHERE guest_id=? AND revoked_at IS NULL AND (expires_at IS NULL OR expires_at>?)",
                Timestamp.from(clock.instant()), reason, guestId, Timestamp.from(clock.instant()));
        active.remove(guestId);
        return changed;
    }

    public List<Ban> history(UUID guestId) {
        return jdbc.query("SELECT * FROM player_bans WHERE guest_id=? ORDER BY created_at DESC LIMIT 100", (rs, i) -> new Ban(
                rs.getObject("id", UUID.class), rs.getObject("guest_id", UUID.class), rs.getString("reason"),
                rs.getTimestamp("created_at").toInstant(), instant(rs.getTimestamp("expires_at")), instant(rs.getTimestamp("revoked_at")), rs.getString("revoke_reason")), guestId);
    }

    public Optional<Ban> current(UUID guestId) {
        return history(guestId).stream().filter(b -> b.activeAt(clock.instant())).findFirst();
    }

    public Set<UUID> activeGuestIds() {
        var now = clock.instant();
        var result = new HashSet<UUID>();
        active.forEach((id, until) -> { if (now.isBefore(until)) result.add(id); });
        return result;
    }

    private static Instant instant(Timestamp t) { return t == null ? null : t.toInstant(); }
}
