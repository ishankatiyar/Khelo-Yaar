package com.kheloyaar.battle.admin.controller;

import com.kheloyaar.battle.admin.audit.AuditService;
import com.kheloyaar.battle.admin.dto.PageResult;
import com.kheloyaar.battle.admin.service.*;
import com.kheloyaar.battle.platform.reports.ReportService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

/** Guest players, moderation and reports. */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminPlayersController {
    private final AdminPlayerService players;
    private final AdminModerationService moderation;
    private final ReportService reports;
    private final AdminAnalyticsService analytics;
    private final AuditService audit;

    public AdminPlayersController(AdminPlayerService players, AdminModerationService moderation, ReportService reports, AdminAnalyticsService analytics, AuditService audit) {
        this.players = players; this.moderation = moderation; this.reports = reports; this.analytics = analytics; this.audit = audit;
    }

    public record Ban(@NotBlank @Pattern(regexp = "15m|1h|24h|7d|custom|indefinite") String duration, Instant expiresAt, @NotBlank @Size(min = 3, max = 500) String reason) {}
    public record Unban(@NotBlank @Size(min = 3, max = 500) String reason) {}
    public record ReportUpdate(@Pattern(regexp = "OPEN|IN_PROGRESS|RESOLVED|DISMISSED") String status, @Pattern(regexp = "LOW|NORMAL|HIGH|URGENT") String priority,
            @Size(max = 4000) String adminNotes) {}

    @GetMapping("/players")
    public PageResult<AdminPlayerService.PlayerRow> players(@RequestParam(required = false) String q, @RequestParam(required = false) Boolean online,
            @RequestParam(required = false) Boolean banned, @RequestParam(required = false) Integer activeWithinDays, @RequestParam(required = false) String sort,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return players.search(q, online, banned, activeWithinDays, sort, PageResult.page(page), PageResult.size(size));
    }

    @GetMapping("/players/{guestId}")
    public AdminPlayerService.Detail player(@PathVariable UUID guestId) { return players.detail(guestId); }

    @PostMapping("/players/{guestId}/ban")
    public AdminModerationService.BanResult ban(@PathVariable UUID guestId, @Valid @RequestBody Ban body) {
        return moderation.ban(guestId, body.duration(), body.expiresAt(), body.reason());
    }

    @PostMapping("/players/{guestId}/unban")
    public Map<String,Object> unban(@PathVariable UUID guestId, @Valid @RequestBody Unban body) {
        return Map.of("revoked", moderation.unban(guestId, body.reason()));
    }

    @GetMapping("/reports")
    public PageResult<ReportService.Report> reports(@RequestParam(required = false) String status, @RequestParam(required = false) String type,
            @RequestParam(required = false) String priority, @RequestParam(required = false) String game, @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID guestId, @RequestParam(required = false) UUID questionId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz,
            @RequestParam(required = false) String sort, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        ZoneId zone = analytics.zone(tz);
        return reports.search(status, type, priority, game, q, guestId, questionId, from == null ? null : from.atStartOfDay(zone).toInstant(),
                to == null ? null : to.plusDays(1).atStartOfDay(zone).toInstant(), sort, PageResult.page(page), PageResult.size(size));
    }

    @GetMapping("/reports/summary")
    public Map<String,Long> reportCounts() { return reports.counts(); }

    @GetMapping("/reports/{id}")
    public ReportService.Report report(@PathVariable UUID id) { return reports.get(id); }

    @PatchMapping("/reports/{id}")
    public ReportService.Report update(@PathVariable UUID id, @Valid @RequestBody ReportUpdate body) {
        var before = reports.get(id);
        var after = reports.update(id, body.status(), body.priority(), body.adminNotes());
        var prev = new LinkedHashMap<String,Object>(); prev.put("status", before.status()); prev.put("priority", before.priority()); prev.put("notesChanged", false);
        var next = new LinkedHashMap<String,Object>(); next.put("status", after.status()); next.put("priority", after.priority());
        next.put("notesChanged", !Objects.equals(before.adminNotes(), after.adminNotes()));
        audit.success("REPORT_UPDATED", "REPORT", id, null, prev, next);
        return after;
    }
}
