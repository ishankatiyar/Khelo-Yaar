package com.kheloyaar.battle.platform;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.platform.analytics.*;
import com.kheloyaar.battle.platform.announcements.AnnouncementService;
import com.kheloyaar.battle.platform.reports.ReportService;
import com.kheloyaar.battle.player.GuestIdentityService;
import com.kheloyaar.battle.security.RateLimiter;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Public, unauthenticated platform endpoints used by the game site. Nothing here exposes administrative data. */
@RestController
@RequestMapping("/api/v1")
public class PlatformPublicController {
    /** Interactions only the browser can observe. Gameplay statistics come exclusively from server events. */
    static final Set<String> CLIENT_EVENTS = Set.of("PAGE_VIEWED", "GAME_PAGE_VIEWED", "SESSION_STARTED", "SESSION_HEARTBEAT", "SESSION_ENDED",
            "INVITATION_SHARED", "INVITATION_OPENED", "INVITATION_JOINED");

    private final PlatformConfigService config;
    private final AnnouncementService announcements;
    private final ReportService reports;
    private final AnalyticsRecorder analytics;
    private final GuestIdentityService identities;
    private final RateLimiter limiter;
    private final Clock clock;

    public PlatformPublicController(PlatformConfigService config, AnnouncementService announcements, ReportService reports, AnalyticsRecorder analytics,
            GuestIdentityService identities, RateLimiter limiter, Clock clock) {
        this.config = config; this.announcements = announcements; this.reports = reports; this.analytics = analytics;
        this.identities = identities; this.limiter = limiter; this.clock = clock;
    }

    @PostConstruct
    void wireIdentityEvents() { identities.onIssued(id -> analytics.server("GUEST_SESSION_CREATED", id, null, null, null, Map.of())); }

    public record GameStatusView(String type, String name, String slug, String status, boolean featured, int displayOrder, String message, Map<String,Object> defaults) {}
    public record Status(Instant serverTime, boolean maintenance, String maintenanceMessage, boolean feedbackEnabled,
            List<GameStatusView> games, List<AnnouncementService.PublicAnnouncement> announcements) {}

    @GetMapping("/platform/status")
    public Status status() {
        var s = config.settings();
        var games = config.games().stream().map(g -> {
            var def = GameCatalog.require(g.gameType());
            return new GameStatusView(g.gameType(), def.name(), def.slug(), g.status().name(), g.featured(), g.displayOrder(),
                    g.status() == PlatformConfigService.GameStatus.MAINTENANCE ? g.maintenanceMessage() : null, publicDefaults(g));
        }).toList();
        return new Status(clock.instant(), s.maintenanceMode(), s.maintenanceMode() ? s.maintenanceMessage() : null, s.feedbackEnabled(),
                games, s.announcementsEnabled() ? announcements.live() : List.of());
    }

    /** Defaults and allowed choices for room forms, plus the effective capacity cap. */
    private Map<String,Object> publicDefaults(PlatformConfigService.GameConfig g) {
        var map = new LinkedHashMap<>(g.settings());
        if (map.containsKey("maxPlayers")) map.put("maxPlayers", config.capacityLimit(g.gameType()));
        return map;
    }

    public record ReportRequest(String type, String description, String gameType, String roomCode, UUID matchId, UUID questionId, UUID playerId) {}

    @PostMapping("/reports") @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String,Object> report(@RequestBody ReportRequest body, @RequestHeader(value = "X-Guest-Token", required = false) String guestToken, HttpServletRequest req) {
        if (!config.settings().feedbackEnabled()) throw new GameException(HttpStatus.SERVICE_UNAVAILABLE, "FEEDBACK_DISABLED", "Feedback is paused right now. Please try again later.");
        UUID reporter = null;
        try { reporter = guestToken == null ? null : identities.authenticate(guestToken).id(); } catch (GameException ignored) { /* anonymous report */ }
        var id = reports.submit(new ReportService.Submission(body.type(), body.description(), body.gameType(), body.roomCode(), body.matchId(), body.questionId(), body.playerId()),
                reporter, req.getRemoteAddr());
        return Map.of("id", id, "received", true);
    }

    public record ClientEvent(UUID id, String type, String path, String gameType, String roomCode, String referrer, String utmSource, String utmMedium) {}
    public record ClientBatch(String sessionId, List<ClientEvent> events) {}

    @PostMapping("/analytics/events") @ResponseStatus(HttpStatus.ACCEPTED)
    public void ingest(@RequestBody ClientBatch batch, @RequestHeader(value = "X-Guest-Token", required = false) String guestToken,
            @RequestHeader(value = "User-Agent", required = false) String userAgent, HttpServletRequest req) {
        limiter.check("analytics:" + req.getRemoteAddr(), 60, 60);
        if (batch == null || batch.events() == null || batch.events().isEmpty() || batch.events().size() > 20) throw GameException.bad("INVALID_EVENTS", "Send 1–20 events.");
        if (batch.sessionId() == null || !batch.sessionId().matches("[A-Za-z0-9-]{8,64}")) throw GameException.bad("INVALID_EVENTS", "Invalid session.");
        String device = ClientClassifier.device(userAgent);
        if (device.equals("bot")) return; // automated traffic is not counted
        UUID guest = null;
        try { guest = guestToken == null ? null : identities.authenticate(guestToken).id(); } catch (GameException ignored) { /* not yet identified */ }
        String ownHost = req.getHeader("X-Forwarded-Host") != null ? req.getHeader("X-Forwarded-Host") : null;
        var now = clock.instant();
        for (var e : batch.events()) {
            if (e == null || e.id() == null || e.type() == null || !CLIENT_EVENTS.contains(e.type())) continue;
            var meta = new LinkedHashMap<String,Object>();
            String path = ClientClassifier.path(e.path());
            if (path != null) meta.put("path", path);
            if (e.type().equals("PAGE_VIEWED") || e.type().equals("SESSION_STARTED")) {
                meta.put("device", device);
                meta.put("browser", ClientClassifier.browser(userAgent));
                String ref = ClientClassifier.referrerHost(e.referrer(), ownHost);
                if (ref != null) meta.put("referrer", ref);
                String utm = ClientClassifier.token(e.utmSource(), 40);
                if (utm != null) meta.put("utmSource", utm);
                String medium = ClientClassifier.token(e.utmMedium(), 40);
                if (medium != null) meta.put("utmMedium", medium);
            }
            String game = e.gameType() != null && GameCatalog.find(e.gameType()).isPresent() ? e.gameType() : null;
            String room = e.roomCode() != null && e.roomCode().matches("[A-Z2-9]{6}") ? e.roomCode() : null;
            analytics.offer(new AnalyticsRecorder.Event(e.id(), e.type(), now, AnalyticsRecorder.Source.CLIENT, guest, batch.sessionId(), game, room, null, meta));
        }
        if (guest != null) analytics.touch(guest, null, null);
    }
}
