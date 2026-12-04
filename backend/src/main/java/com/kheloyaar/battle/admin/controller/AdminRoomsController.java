package com.kheloyaar.battle.admin.controller;

import com.kheloyaar.battle.admin.dto.PageResult;
import com.kheloyaar.battle.admin.service.*;
import com.kheloyaar.battle.platform.LiveRoomService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

/** Live rooms and match history. Destructive actions require a reason and are audited. */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminRoomsController {
    private final AdminRoomService rooms;
    private final AdminMatchService matches;
    private final AdminAnalyticsService analytics;

    public AdminRoomsController(AdminRoomService rooms, AdminMatchService matches, AdminAnalyticsService analytics) { this.rooms = rooms; this.matches = matches; this.analytics = analytics; }

    public record Reason(@NotBlank @Size(min = 3, max = 500) String reason) {}

    @GetMapping("/rooms")
    public PageResult<LiveRoomService.RoomSummary> rooms(@RequestParam(required = false) String q, @RequestParam(required = false) String game,
            @RequestParam(required = false) String phase, @RequestParam(required = false) Integer minPlayers, @RequestParam(required = false) Integer maxPlayers,
            @RequestParam(required = false) String sort, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return rooms.list(q, game, phase, minPlayers, maxPlayers, sort, PageResult.page(page), PageResult.size(size));
    }

    @GetMapping("/rooms/{code}")
    public LiveRoomService.RoomDetail room(@PathVariable String code) { return rooms.detail(code); }

    @PostMapping("/rooms/{code}/close")
    public AdminRoomService.Outcome close(@PathVariable String code, @Valid @RequestBody Reason body) { return rooms.close(code, body.reason()); }

    @PostMapping("/rooms/{code}/cancel-match")
    public AdminRoomService.Outcome cancelRoomMatch(@PathVariable String code, @Valid @RequestBody Reason body) { return rooms.cancelMatch(code, body.reason()); }

    @PostMapping("/rooms/{code}/players/{playerId}/remove")
    public AdminRoomService.Outcome remove(@PathVariable String code, @PathVariable UUID playerId, @Valid @RequestBody Reason body) {
        return rooms.removePlayer(code, playerId, body.reason());
    }

    @GetMapping("/matches")
    public PageResult<AdminMatchService.MatchRow> matches(@RequestParam(required = false) String q, @RequestParam(required = false) String game,
            @RequestParam(required = false) String status, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz,
            @RequestParam(required = false) String sort, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        ZoneId zone = analytics.zone(tz);
        return matches.search(q, game, status, from == null ? null : from.atStartOfDay(zone).toInstant(), to == null ? null : to.plusDays(1).atStartOfDay(zone).toInstant(),
                sort, PageResult.page(page), PageResult.size(size));
    }

    @GetMapping("/matches/{matchId}")
    public AdminMatchService.Detail match(@PathVariable UUID matchId) { return matches.detail(matchId); }

    @PostMapping("/matches/{matchId}/cancel")
    public AdminRoomService.Outcome cancel(@PathVariable UUID matchId, @Valid @RequestBody Reason body) {
        return rooms.cancelMatch(rooms.roomForMatch(matchId), body.reason());
    }
}
