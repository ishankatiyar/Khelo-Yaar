package com.kheloyaar.battle.admin.auth;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Server-side administrator sessions. The browser holds an opaque random token in an HttpOnly cookie; only its
 * SHA-256 digest is stored, so a database leak cannot be replayed as a session. Sessions end on logout, after
 * an idle period, after an absolute lifetime, or when the password changes.
 */
@Service
public class AdminSessionService {
    public record Created(String token, String key, Instant expiresAt) {}
    public record Active(String key, String username, Instant createdAt, Instant expiresAt, Instant idleExpiresAt) {}

    private final JdbcTemplate jdbc;
    private final AdminProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public AdminSessionService(JdbcTemplate jdbc, AdminProperties properties, Clock clock) { this.jdbc = jdbc; this.properties = properties; this.clock = clock; }

    public Created create() {
        var bytes = new byte[32]; random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var now = clock.instant();
        var expires = now.plus(Duration.ofHours(properties.sessionAbsoluteHours()));
        String key = digest(token);
        jdbc.update("INSERT INTO admin_sessions(token_hash,created_at,last_seen_at,expires_at) VALUES(?,?,?,?)", key, Timestamp.from(now), Timestamp.from(now), Timestamp.from(expires));
        return new Created(token, key, expires);
    }

    /** Validates a cookie value and slides the idle window. Returns empty when missing, expired, idle or revoked. */
    public Optional<Active> validate(String token) {
        if (token == null || token.length() < 20 || token.length() > 100) return Optional.empty();
        String key = digest(token);
        var rows = jdbc.queryForList("SELECT s.created_at,s.last_seen_at,s.expires_at,a.username FROM admin_sessions s CROSS JOIN admin_account a WHERE s.token_hash=? AND s.revoked_at IS NULL", key);
        if (rows.isEmpty()) return Optional.empty();
        var row = rows.getFirst();
        var now = clock.instant();
        var created = ((Timestamp) row.get("created_at")).toInstant();
        var lastSeen = ((Timestamp) row.get("last_seen_at")).toInstant();
        var expires = ((Timestamp) row.get("expires_at")).toInstant();
        var idle = Duration.ofMinutes(properties.sessionIdleMinutes());
        if (!now.isBefore(expires) || !now.isBefore(lastSeen.plus(idle))) { revoke(key); return Optional.empty(); }
        if (Duration.between(lastSeen, now).toSeconds() >= 30)
            jdbc.update("UPDATE admin_sessions SET last_seen_at=? WHERE token_hash=?", Timestamp.from(now), key);
        var idleEnds = now.plus(idle);
        return Optional.of(new Active(key, (String) row.get("username"), created, expires, idleEnds.isBefore(expires) ? idleEnds : expires));
    }

    public void revoke(String key) { jdbc.update("UPDATE admin_sessions SET revoked_at=? WHERE token_hash=? AND revoked_at IS NULL", Timestamp.from(clock.instant()), key); }

    public int revokeAllExcept(String key) {
        return jdbc.update("UPDATE admin_sessions SET revoked_at=? WHERE revoked_at IS NULL AND token_hash<>?", Timestamp.from(clock.instant()), key == null ? "" : key);
    }

    public int activeCount() {
        return jdbc.queryForObject("SELECT count(*) FROM admin_sessions WHERE revoked_at IS NULL AND expires_at>?", Integer.class, Timestamp.from(clock.instant()));
    }

    @Scheduled(fixedDelay = 3_600_000)
    public void cleanup() { jdbc.update("DELETE FROM admin_sessions WHERE expires_at<? OR revoked_at<?", Timestamp.from(clock.instant().minus(Duration.ofDays(7))), Timestamp.from(clock.instant().minus(Duration.ofDays(7)))); }

    public static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
