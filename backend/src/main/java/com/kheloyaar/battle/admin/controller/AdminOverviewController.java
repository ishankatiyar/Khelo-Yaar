package com.kheloyaar.battle.admin.controller;

import com.kheloyaar.battle.admin.service.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

/** Dashboard overview and historical analytics (all read-only). */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminOverviewController {
    private final AdminDashboardService dashboard;
    private final AdminAnalyticsService analytics;

    public AdminOverviewController(AdminDashboardService dashboard, AdminAnalyticsService analytics) { this.dashboard = dashboard; this.analytics = analytics; }

    private AdminAnalyticsService.Range range(String preset, LocalDate from, LocalDate to, String tz) { return analytics.range(preset, from, to, tz); }

    @GetMapping("/dashboard")
    public Map<String,Object> dashboard(@RequestParam(required = false) String range, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz) {
        return dashboard.overview(range(range, from, to, tz));
    }

    @GetMapping("/dashboard/live")
    public Map<String,Object> live() { return dashboard.live(); }

    @GetMapping("/analytics/overview")
    public Map<String,Object> overview(@RequestParam(required = false) String range, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz) {
        return analytics.overview(range(range, from, to, tz));
    }

    @GetMapping("/analytics/players")
    public Map<String,Object> players(@RequestParam(required = false) String range, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz) {
        return analytics.players(range(range, from, to, tz));
    }

    @GetMapping("/analytics/games")
    public List<Map<String,Object>> games(@RequestParam(required = false) String range, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz) {
        return analytics.games(range(range, from, to, tz));
    }

    @GetMapping("/analytics/retention")
    public List<Map<String,Object>> retention(@RequestParam(required = false) String range, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz) {
        return analytics.retention(range(range, from, to, tz));
    }

    @GetMapping("/analytics/acquisition")
    public Map<String,Object> acquisition(@RequestParam(required = false) String range, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz) {
        return analytics.acquisition(range(range, from, to, tz));
    }

    @GetMapping("/analytics/funnel")
    public Map<String,Object> funnel(@RequestParam(required = false) String range, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String tz) {
        return analytics.funnel(range(range, from, to, tz));
    }
}
