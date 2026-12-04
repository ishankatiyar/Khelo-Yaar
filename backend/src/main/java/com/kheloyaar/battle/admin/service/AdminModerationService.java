package com.kheloyaar.battle.admin.service;

import com.kheloyaar.battle.admin.audit.AuditService;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.platform.LiveRoomService;
import com.kheloyaar.battle.platform.moderation.BanService;
import com.kheloyaar.battle.room.RoomSupport;
import java.time.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Guest-identity bans. A ban blocks room creation, joining, starting and reconnecting. Players who hold a seat when
 * banned are removed immediately using the game's own rules: from a lobby the seat is freed; in a quiz match they
 * are recorded as having left and the match continues for everyone else; in Dots &amp; Boxes it is a forfeit.
 */
@Service
public class AdminModerationService {
    public static final Map<String,Duration> PRESETS = Map.of("15m", Duration.ofMinutes(15), "1h", Duration.ofHours(1), "24h", Duration.ofHours(24), "7d", Duration.ofDays(7));
    public record BanResult(BanService.Ban ban, List<String> removedFromRooms) {}

    private final BanService bans;
    private final LiveRoomService live;
    private final RoomSupport rooms;
    private final AdminRoomService roomActions;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public AdminModerationService(BanService bans, LiveRoomService live, RoomSupport rooms, AdminRoomService roomActions, AuditService audit, JdbcTemplate jdbc, Clock clock) {
        this.bans = bans; this.live = live; this.rooms = rooms; this.roomActions = roomActions; this.audit = audit; this.jdbc = jdbc; this.clock = clock;
    }

    /** @param duration a preset key (15m, 1h, 24h, 7d), "custom" with {@code expiresAt}, or "indefinite" */
    public BanResult ban(UUID guestId, String duration, Instant expiresAt, String reason) {
        String why = AdminRoomService.reason(reason);
        if (jdbc.queryForObject("SELECT count(*) FROM guest_identities WHERE id=?", Integer.class, guestId) == 0
                && live.seatsFor(guestId).isEmpty())
            throw new GameException(HttpStatus.NOT_FOUND, "PLAYER_NOT_FOUND", "No guest identity with that ID is known.");
        Instant until = switch (duration == null ? "" : duration) {
            case "indefinite" -> null;
            case "custom" -> { if (expiresAt == null) throw GameException.bad("INVALID_EXPIRY", "Choose an expiry date and time."); yield expiresAt; }
            default -> { var d = PRESETS.get(duration); if (d == null) throw GameException.bad("INVALID_DURATION", "Choose a supported ban duration."); yield clock.instant().plus(d); }
        };
        BanService.Ban ban;
        try { ban = bans.ban(guestId, why, until); }
        catch (GameException e) { audit.record("PLAYER_BANNED", AuditService.currentActor(), "PLAYER", guestId, "FAILURE", why + " — " + e.getMessage(), null, null); throw e; }
        var removed = new ArrayList<String>();
        for (var seat : live.seatsFor(guestId).entrySet()) {
            var entry = rooms.find(seat.getKey());
            if (entry.isEmpty()) continue;
            for (var playerId : seat.getValue()) {
                try {
                    roomActions.removeQuietly(entry.get(), playerId, "PLAYER_BANNED", "This guest profile has been restricted by a moderator.");
                    removed.add(seat.getKey());
                } catch (GameException e) {
                    LoggerFactory.getLogger(getClass()).warn("Banned player could not be removed from room {}: {}", seat.getKey(), e.getMessage());
                }
            }
        }
        audit.success("PLAYER_BANNED", "PLAYER", guestId, why, null, Map.of("expiresAt", until == null ? "indefinite" : until.toString(), "removedFromRooms", removed));
        return new BanResult(ban, removed);
    }

    public int unban(UUID guestId, String reason) {
        String why = AdminRoomService.reason(reason);
        int revoked = bans.unban(guestId, why);
        if (revoked == 0) {
            audit.record("PLAYER_UNBANNED", AuditService.currentActor(), "PLAYER", guestId, "FAILURE", why + " — no active ban", null, null);
            throw new GameException(HttpStatus.CONFLICT, "NOT_BANNED", "This player has no active ban.");
        }
        audit.success("PLAYER_UNBANNED", "PLAYER", guestId, why, Map.of("activeBans", revoked), Map.of("activeBans", 0));
        return revoked;
    }
}
