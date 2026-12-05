package com.kheloyaar.battle.admin.service;

import com.kheloyaar.battle.admin.audit.AuditService;
import com.kheloyaar.battle.admin.dto.PageResult;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.dots.service.DotsService;
import com.kheloyaar.battle.game.GameService;
import com.kheloyaar.battle.platform.LiveRoomService;
import com.kheloyaar.battle.player.Player;
import com.kheloyaar.battle.room.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Administrative room operations. Every mutation is delegated to the owning game engine, which performs it under
 * the room's own monitor (cancelling timers, persisting results and revoking credentials exactly as the engine's
 * own lifecycle does). Affected players are then told privately through the trusted removal channel.
 */
@Service
public class AdminRoomService {
    private final LiveRoomService live;
    private final RoomSupport rooms;
    private final GameService quiz;
    private final DotsService dots;
    private final com.kheloyaar.battle.uttt.service.UtttService uttt;
    private final RoomModerationService notices;
    private final AuditService audit;

    public AdminRoomService(LiveRoomService live, RoomSupport rooms, GameService quiz, DotsService dots, com.kheloyaar.battle.uttt.service.UtttService uttt, RoomModerationService notices, AuditService audit) {
        this.live = live; this.rooms = rooms; this.quiz = quiz; this.dots = dots; this.uttt = uttt; this.notices = notices; this.audit = audit;
    }

    public PageResult<LiveRoomService.RoomSummary> list(String query, String game, String phase, Integer minPlayers, Integer maxPlayers,
            String sort, int page, int size) {
        var stream = live.list().stream()
                .filter(r -> query == null || query.isBlank() || r.roomCode().contains(query.strip().toUpperCase(Locale.ROOT)))
                .filter(r -> game == null || game.isBlank() || r.gameType().equals(game))
                .filter(r -> phase == null || phase.isBlank() || r.phase().equals(phase))
                .filter(r -> minPlayers == null || r.members() >= minPlayers)
                .filter(r -> maxPlayers == null || r.members() <= maxPlayers);
        Comparator<LiveRoomService.RoomSummary> order = switch (sort == null ? "" : sort) {
            case "created_asc" -> Comparator.comparing(LiveRoomService.RoomSummary::createdAt, Comparator.nullsLast(Comparator.naturalOrder()));
            case "activity_desc" -> Comparator.comparing(LiveRoomService.RoomSummary::lastActivity, Comparator.nullsLast(Comparator.reverseOrder()));
            case "activity_asc" -> Comparator.comparing(LiveRoomService.RoomSummary::lastActivity, Comparator.nullsLast(Comparator.naturalOrder()));
            case "players_desc" -> Comparator.comparingInt(LiveRoomService.RoomSummary::members).reversed();
            default -> Comparator.comparing(LiveRoomService.RoomSummary::createdAt, Comparator.nullsLast(Comparator.reverseOrder()));
        };
        var all = stream.sorted(order).toList();
        int from = Math.min(all.size(), page * size);
        return new PageResult<>(all.subList(from, Math.min(all.size(), from + size)), page, size, all.size());
    }

    public LiveRoomService.RoomDetail detail(String code) {
        return live.detail(code).orElseThrow(GameException::missing);
    }

    static String reason(String reason) {
        String clean = reason == null ? "" : reason.strip();
        if (clean.length() < 3 || clean.length() > 500) throw GameException.bad("REASON_REQUIRED", "Give a reason of 3–500 characters for this action.");
        return clean;
    }

    private <T> T audited(String action, String type, String target, String reason, Object before, Supplier<T> work) {
        try {
            T result = work.get();
            audit.success(action, type, target, reason, before, result);
            return result;
        } catch (GameException e) {
            audit.record(action, AuditService.currentActor(), type, target, "FAILURE", reason + " — " + e.getMessage(), before, null);
            throw e;
        }
    }

    @org.springframework.beans.factory.annotation.Autowired private com.kheloyaar.battle.codebreaker.service.CodeService codes;
    public record Outcome(String roomCode, List<UUID> affectedPlayers, boolean matchCancelled, boolean resultsSaved) {}

    public Outcome close(String code, String reason) {
        String why = reason(reason);
        var entry = rooms.managed(code);
        var before = live.detail(code).map(LiveRoomService.RoomDetail::room).orElse(null);
        return audited("ROOM_CLOSED", "ROOM", code, why, before, () -> {
            var r = entry.room();
            List<Player> affected; boolean cancelled, saved;
            if (codes!=null&&codes.owns(code)) { var o=codes.adminClose(code); affected=o.affected(); cancelled=o.matchCancelled(); saved=o.resultsSaved(); }
            else if (dots.owns(code)) { var o = dots.adminClose(code); affected = o.affected(); cancelled = o.matchCancelled(); saved = o.resultsSaved(); }
            else if (uttt.owns(code)) { var o = uttt.adminClose(code); affected = o.affected(); cancelled = o.matchCancelled(); saved = o.resultsSaved(); }
            else { var o = quiz.adminClose(code); affected = o.affected(); cancelled = o.matchCancelled(); saved = o.resultsSaved(); }
            synchronized (r) {
                long version = r.advanceVersion();
                for (var p : affected) notices.notifyRemoval(r, p.id, version, "ADMIN_CLOSED", "This room was closed by a moderator.");
            }
            return new Outcome(code, affected.stream().map(p -> p.id).toList(), cancelled, saved);
        });
    }

    public Outcome removePlayer(String code, UUID playerId, String reason) {
        String why = reason(reason);
        var entry = rooms.managed(code);
        return audited("PLAYER_REMOVED", "ROOM", code, why, Map.of("playerId", playerId), () -> removeQuietly(entry, playerId, "ADMIN_REMOVED", "You were removed from this room by a moderator."));
    }

    /** Shared with moderation: removes and privately notifies, without writing its own audit record. */
    Outcome removeQuietly(RoomSupport.Entry entry, UUID playerId, String reasonCode, String message) {
        String code = entry.room().roomCode();
        var r = entry.room();
        List<Player> affected; boolean saved;
        if (codes!=null&&codes.owns(code)) { var o=codes.adminRemove(code,playerId); affected=o.affected(); saved=o.resultsSaved(); }
        else if (dots.owns(code)) { var o = dots.adminRemove(code, playerId); affected = o.affected(); saved = o.resultsSaved(); }
        else if (uttt.owns(code)) { var o = uttt.adminRemove(code, playerId); affected = o.affected(); saved = o.resultsSaved(); }
        else { var o = quiz.adminRemove(code, playerId); affected = o.affected(); saved = o.resultsSaved(); }
        synchronized (r) {
            long version = r.advanceVersion();
            for (var p : affected) notices.notifyRemoval(r, p.id, version, reasonCode, message);
            entry.rosterChanged().run();
        }
        return new Outcome(code, affected.stream().map(p -> p.id).toList(), false, saved);
    }

    public Outcome cancelMatch(String code, String reason) {
        String why = reason(reason);
        rooms.managed(code);
        var before = live.detail(code).map(LiveRoomService.RoomDetail::room).orElse(null);
        return audited("MATCH_CANCELLED", "ROOM", code, why, before, () -> {
            boolean saved = codes!=null&&codes.owns(code) ? codes.adminCancelMatch(code).resultsSaved() : dots.owns(code) ? dots.adminCancelMatch(code).resultsSaved() : uttt.owns(code) ? uttt.adminCancelMatch(code).resultsSaved() : quiz.adminCancelMatch(code).resultsSaved();
            return new Outcome(code, List.of(), true, saved);
        });
    }

    /** Finds the live room currently running a match, for cancellation from Match History. */
    public String roomForMatch(UUID matchId) {
        return live.list().stream().filter(r -> matchId.equals(r.matchId()) && r.phase().equals("PLAYING")).map(LiveRoomService.RoomSummary::roomCode)
                .findFirst().orElseThrow(() -> new GameException(HttpStatus.CONFLICT, "MATCH_NOT_ACTIVE", "This match is not currently in progress."));
    }
}
