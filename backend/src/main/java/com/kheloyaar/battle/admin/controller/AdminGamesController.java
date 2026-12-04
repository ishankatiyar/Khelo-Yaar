package com.kheloyaar.battle.admin.controller;

import com.kheloyaar.battle.admin.service.*;
import com.kheloyaar.battle.platform.GameCatalog;
import com.kheloyaar.battle.platform.PlatformConfigService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;

/** Game availability and default settings, plus read-only question statistics. No question mutation exists. */
@RestController
@RequestMapping("/api/v1/admin/games")
public class AdminGamesController {
    private final AdminGameService games;
    private final QuestionStatisticsService questions;

    public AdminGamesController(AdminGameService games, QuestionStatisticsService questions) { this.games = games; this.questions = questions; }

    public record StatusChange(@Pattern(regexp = "ENABLED|DISABLED|MAINTENANCE|COMING_SOON") String status, Boolean featured,
            @Min(0) @Max(99) Integer displayOrder, @Size(max = 240) String maintenanceMessage, @Size(max = 500) String reason) {}
    public record SettingsChange(@NotNull Map<String,Object> settings, @Size(max = 500) String reason) {}

    @GetMapping
    public List<Map<String,Object>> list(@RequestParam(required = false) String tz) { return games.list(tz); }

    @GetMapping("/{gameType}")
    public Map<String,Object> get(@PathVariable String gameType, @RequestParam(required = false) String tz) {
        GameCatalog.require(gameType);
        return games.list(tz).stream().filter(g -> g.get("gameType").equals(gameType)).findFirst().orElseThrow();
    }

    @PatchMapping("/{gameType}/status")
    public PlatformConfigService.GameConfig status(@PathVariable String gameType, @Valid @RequestBody StatusChange body) {
        return games.updateStatus(gameType, body.status(), body.featured(), body.displayOrder(), body.maintenanceMessage(), body.reason());
    }

    @PatchMapping("/{gameType}/settings")
    public PlatformConfigService.GameConfig settings(@PathVariable String gameType, @Valid @RequestBody SettingsChange body) {
        return games.updateSettings(gameType, body.settings(), body.reason());
    }

    @GetMapping("/{gameType}/question-statistics")
    public Map<String,Object> questionStatistics(@PathVariable String gameType, @RequestParam(required = false) Integer days) {
        GameCatalog.require(gameType);
        return questions.statistics(gameType, days);
    }

    @GetMapping("/{gameType}/questions/{questionId}")
    public QuestionStatisticsService.QuestionDetail question(@PathVariable String gameType, @PathVariable UUID questionId, @RequestParam(required = false) Integer days) {
        GameCatalog.require(gameType);
        return questions.question(gameType, questionId, days);
    }
}
