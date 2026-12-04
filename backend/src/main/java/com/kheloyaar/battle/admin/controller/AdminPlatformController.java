package com.kheloyaar.battle.admin.controller;

import com.kheloyaar.battle.admin.audit.AuditService;
import com.kheloyaar.battle.admin.dto.PageResult;
import com.kheloyaar.battle.admin.service.*;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.platform.PlatformConfigService;
import com.kheloyaar.battle.platform.PlatformSettings;
import com.kheloyaar.battle.platform.announcements.AnnouncementService;
import com.kheloyaar.battle.platform.observability.ErrorSummaryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Revenue and expenses, announcements, system health, audit logs and platform settings. */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminPlatformController {
    private final RevenueService revenue;
    private final AnnouncementService announcements;
    private final SystemHealthService system;
    private final ErrorSummaryService errors;
    private final AuditService audit;
    private final PlatformConfigService config;
    private final AdminAnalyticsService analytics;

    public AdminPlatformController(RevenueService revenue, AnnouncementService announcements, SystemHealthService system, ErrorSummaryService errors,
            AuditService audit, PlatformConfigService config, AdminAnalyticsService analytics) {
        this.revenue = revenue; this.announcements = announcements; this.system = system; this.errors = errors; this.audit = audit; this.config = config; this.analytics = analytics;
    }

    // ------------------------------------------------------------------ revenue & expenses
    public record ExpenseBody(@Pattern(regexp = "HOSTING|DATABASE|DOMAIN|MONITORING|INFRASTRUCTURE|OTHER") String category,
            @DecimalMin(value = "0.01") @DecimalMax(value = "999999999.99") BigDecimal amount, @Pattern(regexp = "[A-Za-z]{3}") String currency,
            LocalDate billingDate, @Size(max = 240) String description) {}

    @GetMapping("/revenue")
    public Map<String,Object> revenue(@RequestParam(required = false) String tz) { return revenue.summary(analytics.zone(tz)); }

    @GetMapping("/expenses")
    public PageResult<RevenueService.Expense> expenses(@RequestParam(required = false) String category, @RequestParam(required = false) String currency,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return revenue.expenses(category, currency, from, to, PageResult.page(page), PageResult.size(size));
    }

    @PostMapping("/expenses") @ResponseStatus(HttpStatus.CREATED)
    public RevenueService.Expense createExpense(@Valid @RequestBody ExpenseBody b) {
        var created = revenue.create(new RevenueService.ExpenseDraft(b.category(), b.amount(), b.currency(), b.billingDate(), b.description()));
        audit.success("EXPENSE_RECORDED", "EXPENSE", created.id(), null, null, created);
        return created;
    }

    @PatchMapping("/expenses/{id}")
    public RevenueService.Expense updateExpense(@PathVariable UUID id, @Valid @RequestBody ExpenseBody b) {
        var before = revenue.expense(id);
        var after = revenue.update(id, new RevenueService.ExpenseDraft(b.category(), b.amount(), b.currency(), b.billingDate(), b.description()));
        audit.success("EXPENSE_UPDATED", "EXPENSE", id, null, before, after);
        return after;
    }

    @DeleteMapping("/expenses/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteExpense(@PathVariable UUID id) {
        var removed = revenue.delete(id);
        audit.success("EXPENSE_DELETED", "EXPENSE", id, null, removed, null);
    }

    // ------------------------------------------------------------------ announcements
    public record AnnouncementBody(@Size(max = 120) String title, @Size(max = 1000) String message,
            @Pattern(regexp = "GENERAL|NEW_GAME|MAINTENANCE|SERVICE_UPDATE") String type, @Pattern(regexp = "LOW|NORMAL|HIGH|CRITICAL") String priority,
            @Size(max = 30) String targetGame, Instant startsAt, Instant expiresAt, Boolean active, Boolean clearExpiry) {}

    @GetMapping("/announcements")
    public PageResult<AnnouncementService.Announcement> announcements(@RequestParam(required = false) String state, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return announcements.list(state, PageResult.page(page), PageResult.size(size));
    }

    @PostMapping("/announcements") @ResponseStatus(HttpStatus.CREATED)
    public AnnouncementService.Announcement createAnnouncement(@Valid @RequestBody AnnouncementBody b) {
        var created = announcements.create(new AnnouncementService.Draft(b.title(), b.message(), b.type(), b.priority(), b.targetGame(), b.startsAt(), b.expiresAt(), b.active()));
        audit.success("ANNOUNCEMENT_PUBLISHED", "ANNOUNCEMENT", created.id(), null, null, created);
        return created;
    }

    @PatchMapping("/announcements/{id}")
    public AnnouncementService.Announcement updateAnnouncement(@PathVariable UUID id, @Valid @RequestBody AnnouncementBody b) {
        var before = announcements.get(id);
        var after = announcements.update(id, new AnnouncementService.Draft(b.title(), b.message(), b.type(), b.priority(), b.targetGame(), b.startsAt(), b.expiresAt(), b.active()));
        if (Boolean.TRUE.equals(b.clearExpiry())) after = announcements.clearExpiry(id);
        String action = before.active() != after.active() ? (after.active() ? "ANNOUNCEMENT_ACTIVATED" : "ANNOUNCEMENT_DEACTIVATED") : "ANNOUNCEMENT_UPDATED";
        audit.success(action, "ANNOUNCEMENT", id, null, before, after);
        return after;
    }

    @PostMapping("/announcements/{id}/archive")
    public AnnouncementService.Announcement archive(@PathVariable UUID id) {
        var before = announcements.get(id);
        var after = announcements.archive(id);
        audit.success("ANNOUNCEMENT_ARCHIVED", "ANNOUNCEMENT", id, null, before, after);
        return after;
    }

    // ------------------------------------------------------------------ system
    @GetMapping("/system/health")
    public Map<String,Object> health() { return system.summary(); }

    @GetMapping("/system/metrics")
    public Map<String,Object> metrics() { return system.metrics(); }

    @GetMapping("/system/errors")
    public Map<String,Object> errors(@RequestParam(required = false) String severity, @RequestParam(required = false) String component,
            @RequestParam(required = false) Integer hours, @RequestParam(required = false) Integer limit) {
        int window = hours == null ? 24 : Math.max(1, Math.min(24 * 30, hours));
        return Map.of("since", Instant.now().minus(Duration.ofHours(window)), "scope", "Since the last backend restart (bounded to the 200 most recent distinct errors). Full logs are in the hosting platform's log viewer.",
                "items", errors.recent(severity, component, Instant.now().minus(Duration.ofHours(window)), limit == null ? 100 : limit));
    }

    // ------------------------------------------------------------------ audit logs
    @GetMapping("/audit-logs")
    public PageResult<AuditService.Entry> auditLogs(@RequestParam(required = false) String action, @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId, @RequestParam(required = false) String result, @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz,
            @RequestParam(required = false) String sort, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        ZoneId zone = analytics.zone(tz);
        return audit.search(action, targetType, targetId, result, from == null ? null : from.atStartOfDay(zone).toInstant(),
                to == null ? null : to.plusDays(1).atStartOfDay(zone).toInstant(), q, "asc".equals(sort), PageResult.page(page), PageResult.size(size));
    }

    @GetMapping("/audit-logs/actions")
    public List<String> auditActions() { return audit.actions(); }

    // ------------------------------------------------------------------ settings
    public record SettingsBody(Boolean maintenanceMode, @Size(max = 240) String maintenanceMessage, Boolean feedbackEnabled, Boolean announcementsEnabled,
            Boolean adsEnabled, Integer reconnectGraceSeconds, Integer emptyRoomSeconds, Integer roomIdleSeconds, Integer maxRoomCapacity,
            Integer analyticsRetentionDays, String displayTimezone, @Size(max = 500) String reason, Boolean confirmMaintenance) {}

    @GetMapping("/settings")
    public Map<String,Object> settings() { return Map.of("settings", config.settings(), "options", PlatformSettings.options()); }

    @PatchMapping("/settings")
    public Map<String,Object> updateSettings(@Valid @RequestBody SettingsBody b) {
        var c = config.settings();
        var next = new PlatformSettings(or(b.maintenanceMode(), c.maintenanceMode()), b.maintenanceMessage() == null ? c.maintenanceMessage() : b.maintenanceMessage(),
                or(b.feedbackEnabled(), c.feedbackEnabled()), or(b.announcementsEnabled(), c.announcementsEnabled()), or(b.adsEnabled(), c.adsEnabled()),
                or(b.reconnectGraceSeconds(), c.reconnectGraceSeconds()), or(b.emptyRoomSeconds(), c.emptyRoomSeconds()), or(b.roomIdleSeconds(), c.roomIdleSeconds()),
                or(b.maxRoomCapacity(), c.maxRoomCapacity()), or(b.analyticsRetentionDays(), c.analyticsRetentionDays()), b.displayTimezone() == null ? c.displayTimezone() : b.displayTimezone());
        if (next.maintenanceMode() && !c.maintenanceMode() && !Boolean.TRUE.equals(b.confirmMaintenance()))
            throw GameException.bad("CONFIRMATION_REQUIRED", "Confirm that you want to pause new rooms and matches platform-wide.");
        PlatformSettings saved;
        try { saved = config.updateSettings(next); }
        catch (GameException e) { audit.record("PLATFORM_SETTINGS_CHANGED", AuditService.currentActor(), "SETTINGS", "platform", "FAILURE", e.getMessage(), c, next); throw e; }
        if (c.maintenanceMode() != saved.maintenanceMode())
            audit.success(saved.maintenanceMode() ? "MAINTENANCE_ENABLED" : "MAINTENANCE_DISABLED", "SETTINGS", "platform", b.reason(), Map.of("maintenanceMode", c.maintenanceMode()), Map.of("maintenanceMode", saved.maintenanceMode(), "message", saved.maintenanceMessage()));
        if (c.adsEnabled() != saved.adsEnabled())
            audit.success("ADVERTISEMENT_SETTINGS_CHANGED", "SETTINGS", "platform", b.reason(), Map.of("adsEnabled", c.adsEnabled()), Map.of("adsEnabled", saved.adsEnabled()));
        audit.success("PLATFORM_SETTINGS_CHANGED", "SETTINGS", "platform", b.reason(), c, saved);
        return Map.of("settings", saved, "options", PlatformSettings.options());
    }

    private static <T> T or(T value, T fallback) { return value == null ? fallback : value; }
}
