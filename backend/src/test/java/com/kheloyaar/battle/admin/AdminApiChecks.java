package com.kheloyaar.battle.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.admin.auth.AdminAccountService;
import com.kheloyaar.battle.admin.auth.Totp;
import com.kheloyaar.battle.platform.PlatformConfigService;
import com.kheloyaar.battle.platform.analytics.AnalyticsRecorder;
import com.kheloyaar.battle.platform.moderation.BanService;
import com.kheloyaar.battle.security.RateLimiter;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import static org.junit.jupiter.api.Assertions.*;

/** End-to-end checks of the admin API over HTTP against a real PostgreSQL database. */
abstract class AdminApiChecks {
    static final String PASSWORD = "correct horse battery staple";
    static final String PROXY_SECRET = "test-proxy-secret-value";
    static final AtomicInteger IP = new AtomicInteger(10);

    static void adminProperties(DynamicPropertyRegistry registry) {
        registry.add("admin.username", () -> "owner");
        registry.add("admin.password-hash", () -> new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(4).encode(PASSWORD));
        registry.add("admin.data-key", () -> Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("admin.cookie-secure", () -> "false");
        registry.add("admin.proxy-secret", () -> PROXY_SECRET);
        registry.add("admin.max-failed-logins", () -> "4");
    }

    @Autowired TestRestTemplate http;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminAccountService accounts;
    @Autowired PlatformConfigService config;
    @Autowired BanService bans;
    @Autowired AnalyticsRecorder recorder;
    @Autowired com.kheloyaar.battle.admin.service.AdminAnalyticsService analytics;
    final ObjectMapper json = new ObjectMapper();

    @Autowired RateLimiter limiter;

    @BeforeEach void freshAccount() throws Exception {
        var buckets = RateLimiter.class.getDeclaredField("buckets"); buckets.setAccessible(true);
        ((Map<?,?>) buckets.get(limiter)).clear();
        jdbc.update("DELETE FROM admin_recovery_codes"); jdbc.update("DELETE FROM admin_sessions"); jdbc.update("DELETE FROM admin_account");
        accounts.provision();
        for (var g : config.games()) config.updateStatus(g.gameType(), PlatformConfigService.GameStatus.ENABLED, false, g.displayOrder(), null);
        var s = config.settings();
        config.updateSettings(new com.kheloyaar.battle.platform.PlatformSettings(false, s.maintenanceMessage(), true, true, false, s.reconnectGraceSeconds(), s.emptyRoomSeconds(), s.roomIdleSeconds(), 20, s.analyticsRetentionDays(), "Asia/Kolkata"));
    }

    /** A cookie-keeping browser behind the trusted Next.js proxy, with its own client address. */
    final class Browser {
        final Map<String,String> cookies = new LinkedHashMap<>();
        final String ip = "10.0.0." + IP.incrementAndGet();
        boolean proxy = true, csrf = true;
        ResponseEntity<String> call(HttpMethod method, String path, Object body) {
            var h = new HttpHeaders();
            if (proxy) { h.set("X-Admin-Proxy-Secret", PROXY_SECRET); h.set("X-Admin-Client-IP", ip); }
            if (!cookies.isEmpty()) h.set(HttpHeaders.COOKIE, String.join("; ", cookies.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList()));
            if (csrf && cookies.containsKey("ky_admin_csrf")) h.set("X-CSRF-Token", cookies.get("ky_admin_csrf"));
            h.setContentType(MediaType.APPLICATION_JSON);
            var res = http.exchange(path, method, new HttpEntity<>(body, h), String.class);
            for (var c : res.getHeaders().getOrEmpty(HttpHeaders.SET_COOKIE)) {
                var pair = c.split(";", 2)[0].split("=", 2);
                if (c.contains("Max-Age=0") || pair[1].isEmpty()) cookies.remove(pair[0]); else cookies.put(pair[0], pair[1]);
            }
            return res;
        }
        ResponseEntity<String> get(String path) { return call(HttpMethod.GET, path, null); }
        ResponseEntity<String> post(String path, Object body) { return call(HttpMethod.POST, path, body); }
        ResponseEntity<String> patch(String path, Object body) { return call(HttpMethod.PATCH, path, body); }
        Browser login() { get("/api/v1/admin/auth/csrf"); var r = post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", PASSWORD)); assertEquals(200, r.getStatusCode().value(), r.getBody()); return this; }
    }
    JsonNode body(ResponseEntity<String> r) { try { return json.readTree(r.getBody()); } catch (Exception e) { throw new AssertionError(r.getBody()); } }
    String guestToken() { return body(http.postForEntity("/api/v1/guest-sessions", null, String.class)).path("token").asText(); }
    ResponseEntity<String> publicPost(String path, Object body, String guest) {
        var h = new HttpHeaders(); h.setContentType(MediaType.APPLICATION_JSON); if (guest != null) h.set("X-Guest-Token", guest);
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, h), String.class);
    }
    static Map<String,Object> bhajanRoom() { return Map.of("name", "Host", "avatar", "sun", "settings", Map.of("questionsPerRound", 1, "questionSeconds", 15, "maxPlayers", 4, "category", "MIXED")); }

    // ------------------------------------------------------------------ authentication & security
    @Test void adminApiRejectsAnonymousGuestAndUnproxiedCallers() {
        var anon = new Browser();
        var r = anon.get("/api/v1/admin/dashboard");
        assertEquals(401, r.getStatusCode().value()); assertEquals("ADMIN_AUTH_REQUIRED", body(r).path("code").asText());
        var noProxy = new Browser(); noProxy.proxy = false;
        assertEquals(404, noProxy.get("/api/v1/admin/auth/csrf").getStatusCode().value());
        // A guest identity or room bearer token is not an admin credential.
        var guest = guestToken();
        var h = new HttpHeaders(); h.set("X-Admin-Proxy-Secret", PROXY_SECRET); h.setBearerAuth(guest); h.set("X-Guest-Token", guest);
        assertEquals(401, http.exchange("/api/v1/admin/players", HttpMethod.GET, new HttpEntity<>(h), String.class).getStatusCode().value());
        // The game API never grants CORS for admin paths.
        var cors = new HttpHeaders(); cors.setOrigin("http://localhost:3000"); cors.set("Access-Control-Request-Method", "GET"); cors.set("X-Admin-Proxy-Secret", PROXY_SECRET);
        assertNull(http.exchange("/api/v1/admin/dashboard", HttpMethod.OPTIONS, new HttpEntity<>(cors), String.class).getHeaders().getAccessControlAllowOrigin());
    }

    @Test void loginRequiresCsrfAndSetsAStrictHttpOnlySessionCookie() {
        var b = new Browser();
        assertEquals(403, b.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", PASSWORD)).getStatusCode().value());
        b.get("/api/v1/admin/auth/csrf");
        assertTrue(b.cookies.containsKey("ky_admin_csrf"));
        var r = b.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", PASSWORD));
        assertEquals(200, r.getStatusCode().value());
        var cookie = r.getHeaders().getOrEmpty(HttpHeaders.SET_COOKIE).stream().filter(c -> c.startsWith("ky_admin_session=")).findFirst().orElseThrow();
        assertTrue(cookie.contains("HttpOnly")); assertTrue(cookie.contains("SameSite=Strict")); assertTrue(cookie.contains("Path=/"));
        assertFalse(r.getBody().contains("$2a$")); assertFalse(r.getBody().contains(b.cookies.get("ky_admin_session")));
        var me = body(b.get("/api/v1/admin/auth/me"));
        assertEquals("owner", me.path("username").asText()); assertEquals("ADMIN", me.path("role").asText());
        assertEquals("no-store", b.get("/api/v1/admin/auth/me").getHeaders().getCacheControl());
        // Only the digest of the session cookie is stored.
        String raw = b.cookies.get("ky_admin_session");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM admin_sessions WHERE token_hash=?", Integer.class, raw));
        // State changes without the CSRF header are rejected even with a valid session.
        b.csrf = false;
        var noCsrf = b.patch("/api/v1/admin/settings", Map.of("feedbackEnabled", false));
        assertEquals(403, noCsrf.getStatusCode().value()); assertEquals("CSRF_REJECTED", body(noCsrf).path("code").asText());
    }

    @Test void invalidCredentialsAreAuditedWithoutStoringThePassword() {
        var b = new Browser(); b.get("/api/v1/admin/auth/csrf");
        var r = b.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", "wrong-password-123"));
        assertEquals(401, r.getStatusCode().value()); assertEquals("INVALID_CREDENTIALS", body(r).path("code").asText());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM admin_audit_logs WHERE CAST(previous_values AS text) LIKE '%wrong-password%' OR CAST(updated_values AS text) LIKE '%wrong-password%' OR reason LIKE '%wrong-password%'", Integer.class));
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM admin_audit_logs WHERE action='ADMIN_LOGIN_FAILED'", Integer.class) > 0);
    }

    @Test void logoutAndExpiryEndTheSession() {
        var b = new Browser().login();
        String stolen = b.cookies.get("ky_admin_session");
        assertEquals(204, b.post("/api/v1/admin/auth/logout", null).getStatusCode().value());
        var replay = new Browser(); replay.cookies.put("ky_admin_session", stolen);
        assertEquals(401, replay.get("/api/v1/admin/auth/me").getStatusCode().value());
        var idle = new Browser().login();
        jdbc.update("UPDATE admin_sessions SET last_seen_at=now() - interval '2 hours' WHERE revoked_at IS NULL");
        assertEquals(401, idle.get("/api/v1/admin/auth/me").getStatusCode().value());
        var absolute = new Browser().login();
        jdbc.update("UPDATE admin_sessions SET expires_at=now() - interval '1 second' WHERE revoked_at IS NULL");
        assertEquals(401, absolute.get("/api/v1/admin/auth/me").getStatusCode().value());
    }

    @Test void loginIsRateLimitedPerClientAndTheAccountLocksAfterRepeatedFailures() {
        var b = new Browser(); b.get("/api/v1/admin/auth/csrf");
        int limited = 0;
        for (int i = 0; i < 7; i++) if (b.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", "nope-nope-nope")).getStatusCode().value() == 429) limited++;
        assertTrue(limited >= 2, "per-client limit applies");
        // Failures spread over different clients still lock the single account (max 4 in this test).
        for (int i = 0; i < 4; i++) { var c = new Browser(); c.get("/api/v1/admin/auth/csrf"); c.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", "nope-nope-nope")); }
        var correct = new Browser(); correct.get("/api/v1/admin/auth/csrf");
        var r = correct.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", PASSWORD));
        assertEquals(429, r.getStatusCode().value()); assertEquals("ACCOUNT_LOCKED", body(r).path("code").asText());
        jdbc.update("UPDATE admin_account SET locked_until=NULL,failed_attempts=0");
    }

    @Test void totpEnrollmentRecoveryCodesAndReplayProtection() throws Exception {
        var b = new Browser().login();
        var setup = body(b.post("/api/v1/admin/auth/mfa/setup", Map.of("password", PASSWORD)));
        byte[] secret = Totp.fromBase32(setup.path("secret").asText());
        assertTrue(setup.path("otpauthUri").asText().startsWith("otpauth://totp/"));
        assertNotEquals(setup.path("secret").asText(), jdbc.queryForObject("SELECT totp_secret_encrypted FROM admin_account", String.class), "stored encrypted");
        String code = Totp.code(secret, Instant.now().getEpochSecond() / 30);
        var confirmed = body(b.post("/api/v1/admin/auth/mfa/confirm", Map.of("code", code)));
        assertEquals(10, confirmed.path("recoveryCodes").size());
        String recovery = confirmed.path("recoveryCodes").get(0).asText();
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM admin_recovery_codes WHERE code_hash=?", Integer.class, recovery));

        var c = new Browser(); c.get("/api/v1/admin/auth/csrf");
        var needs = c.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", PASSWORD));
        assertEquals(401, needs.getStatusCode().value()); assertEquals("MFA_REQUIRED", body(needs).path("code").asText());
        var replay = c.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", PASSWORD, "code", code));
        assertEquals("INVALID_MFA_CODE", body(replay).path("code").asText(), "an already-used code cannot be replayed");
        var d = new Browser(); d.get("/api/v1/admin/auth/csrf");
        assertEquals(200, d.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", PASSWORD, "recoveryCode", recovery)).getStatusCode().value());
        var e = new Browser(); e.get("/api/v1/admin/auth/csrf");
        assertEquals(401, e.post("/api/v1/admin/auth/login", Map.of("username", "owner", "password", PASSWORD, "recoveryCode", recovery)).getStatusCode().value(), "recovery codes are single-use");
    }

    @Test void thereIsNoRegistrationRoleOrQuestionMutationEndpoint() {
        var b = new Browser().login();
        assertEquals(404, b.post("/api/v1/admin/auth/register", Map.of("username", "x", "password", "y")).getStatusCode().value());
        assertEquals(404, b.post("/api/v1/admin/admins", Map.of()).getStatusCode().value());
        assertEquals(404, b.post("/api/v1/admin/roles", Map.of()).getStatusCode().value());
        var qid = jdbc.queryForObject("SELECT id FROM rapid_fire_questions LIMIT 1", UUID.class);
        assertEquals(405, b.call(HttpMethod.PUT, "/api/v1/admin/games/RAPID_FIRE/questions/" + qid, Map.of("text", "x")).getStatusCode().value());
        assertEquals(405, b.call(HttpMethod.DELETE, "/api/v1/admin/games/RAPID_FIRE/questions/" + qid, null).getStatusCode().value());
        assertEquals(404, b.post("/api/v1/admin/games/RAPID_FIRE/questions", Map.of()).getStatusCode().value());
        // Read-only details are available, including the answer, only to the admin.
        var detail = body(b.get("/api/v1/admin/games/RAPID_FIRE/questions/" + qid));
        assertEquals(4, detail.path("options").size());
        assertEquals(401, new Browser().get("/api/v1/admin/games/RAPID_FIRE/questions/" + qid).getStatusCode().value());
    }

    // ------------------------------------------------------------------ platform control through the real public API
    @Test void disablingAGameAndMaintenanceAreEnforcedByTheBackendAndAudited() {
        var b = new Browser().login();
        assertEquals(400, b.patch("/api/v1/admin/games/BHAJAN_BATTLE/status", Map.of("status", "BROKEN")).getStatusCode().value());
        assertEquals(200, b.patch("/api/v1/admin/games/BHAJAN_BATTLE/status", Map.of("status", "DISABLED", "reason", "Content review")).getStatusCode().value());
        var created = publicPost("/api/v1/bhajan-battle/rooms", bhajanRoom(), guestToken());
        assertEquals(503, created.getStatusCode().value()); assertEquals("GAME_DISABLED", body(created).path("code").asText());
        var status = body(http.getForEntity("/api/v1/platform/status", String.class));
        assertTrue(status.path("games").findValues("status").stream().anyMatch(v -> v.asText().equals("DISABLED")));
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM admin_audit_logs WHERE action='GAME_DISABLED' AND target_id='BHAJAN_BATTLE' AND actor='owner'", Integer.class) > 0);
        b.patch("/api/v1/admin/games/BHAJAN_BATTLE/status", Map.of("status", "ENABLED"));
        assertEquals(201, publicPost("/api/v1/bhajan-battle/rooms", bhajanRoom(), guestToken()).getStatusCode().value());

        var unconfirmed = b.patch("/api/v1/admin/settings", Map.of("maintenanceMode", true));
        assertEquals("CONFIRMATION_REQUIRED", body(unconfirmed).path("code").asText());
        assertEquals(200, b.patch("/api/v1/admin/settings", Map.of("maintenanceMode", true, "confirmMaintenance", true, "maintenanceMessage", "Upgrading servers")).getStatusCode().value());
        var blocked = publicPost("/api/v1/dots-and-boxes/rooms", Map.of("name", "Host", "avatar", "sun", "settings", Map.of("rows", 6, "columns", 6, "turnSeconds", 0)), guestToken());
        assertEquals("PLATFORM_MAINTENANCE", body(blocked).path("code").asText());
        assertEquals("Upgrading servers", body(http.getForEntity("/api/v1/platform/status", String.class)).path("maintenanceMessage").asText());
        // The admin keeps working during maintenance.
        assertEquals(200, b.get("/api/v1/admin/dashboard").getStatusCode().value());
        b.patch("/api/v1/admin/settings", Map.of("maintenanceMode", false));
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM admin_audit_logs WHERE action='MAINTENANCE_ENABLED'", Integer.class) > 0);
        assertEquals(400, b.patch("/api/v1/admin/settings", Map.of("reconnectGraceSeconds", 61)).getStatusCode().value());
    }

    @Test void gameSettingsAreValidatedAndPersisted() {
        var b = new Browser().login();
        assertEquals(400, b.patch("/api/v1/admin/games/DOTS_AND_BOXES/settings", Map.of("settings", Map.of("maxPlayers", 4))).getStatusCode().value());
        assertEquals(400, b.patch("/api/v1/admin/games/DOTS_AND_BOXES/settings", Map.of("settings", Map.of("allowedBoardSizes", List.of(6), "boardSize", 4))).getStatusCode().value());
        assertEquals(200, b.patch("/api/v1/admin/games/DOTS_AND_BOXES/settings", Map.of("settings", Map.of("allowedBoardSizes", List.of(6, 8), "boardSize", 6))).getStatusCode().value());
        assertEquals("[6,8]", jdbc.queryForObject("SELECT settings->>'allowedBoardSizes' FROM game_configurations WHERE game_type='DOTS_AND_BOXES'", String.class).replace(" ", ""));
        var blocked = publicPost("/api/v1/dots-and-boxes/rooms", Map.of("name", "Host", "avatar", "sun", "settings", Map.of("rows", 4, "columns", 4, "turnSeconds", 0)), guestToken());
        assertEquals("SETTING_UNAVAILABLE", body(blocked).path("code").asText());
        b.patch("/api/v1/admin/games/DOTS_AND_BOXES/settings", Map.of("settings", Map.of("allowedBoardSizes", List.of(4, 6, 8))));
        var games = body(b.get("/api/v1/admin/games"));
        assertEquals(5, games.size(), "every registered game is listed");
    }

    @Test void banningRemovesTheSeatAndBlocksTheIdentityUntilUnbanned() {
        var b = new Browser().login();
        var issued = body(http.postForEntity("/api/v1/guest-sessions", null, String.class));
        var guest = issued.path("token").asText();
        UUID guestId = UUID.fromString(issued.path("id").asText());
        var room = body(publicPost("/api/v1/bhajan-battle/rooms", bhajanRoom(), guest));
        String code = room.path("state").path("roomCode").asText();
        var banned = body(b.post("/api/v1/admin/players/" + guestId + "/ban", Map.of("duration", "1h", "reason", "Abusive names")));
        assertEquals(code, banned.path("removedFromRooms").get(0).asText());
        assertEquals("PLAYER_BANNED", body(publicPost("/api/v1/bhajan-battle/rooms", bhajanRoom(), guest)).path("code").asText());
        var player = body(b.get("/api/v1/admin/players/" + guestId));
        assertEquals("BANNED", player.path("profile").path("moderation").asText());
        assertFalse(player.toString().contains(guest), "guest token never returned");
        assertEquals(200, b.post("/api/v1/admin/players/" + guestId + "/unban", Map.of("reason", "Appeal")).getStatusCode().value());
        assertEquals(201, publicPost("/api/v1/bhajan-battle/rooms", bhajanRoom(), guest).getStatusCode().value());
        assertEquals(409, b.post("/api/v1/admin/players/" + guestId + "/unban", Map.of("reason", "Again")).getStatusCode().value());
        assertEquals(400, b.post("/api/v1/admin/players/" + guestId + "/ban", Map.of("duration", "custom", "reason", "No expiry")).getStatusCode().value());
    }

    @Test void liveRoomsCanBeInspectedAndClosed() {
        var b = new Browser().login();
        var guest = guestToken();
        var room = body(publicPost("/api/v1/bhajan-battle/rooms", bhajanRoom(), guest));
        String code = room.path("state").path("roomCode").asText(), token = room.path("token").asText();
        var detail = b.get("/api/v1/admin/rooms/" + code);
        assertEquals(200, detail.getStatusCode().value());
        assertFalse(detail.getBody().contains(token)); assertFalse(detail.getBody().contains(guest));
        assertTrue(body(b.get("/api/v1/admin/rooms?q=" + code)).path("total").asInt() >= 1);
        assertEquals(400, b.post("/api/v1/admin/rooms/" + code + "/close", Map.of("reason", "")).getStatusCode().value());
        assertEquals(200, b.post("/api/v1/admin/rooms/" + code + "/close", Map.of("reason", "Test closure")).getStatusCode().value());
        var h = new HttpHeaders(); h.setBearerAuth(token);
        assertNotEquals(200, http.exchange("/api/v1/bhajan-battle/rooms/" + code, HttpMethod.GET, new HttpEntity<>(h), String.class).getStatusCode().value());
        assertEquals(404, b.post("/api/v1/admin/rooms/" + code + "/close", Map.of("reason", "Again")).getStatusCode().value());
    }

    // ------------------------------------------------------------------ reports, announcements, audit
    @Test void reportsAreValidatedDeduplicatedAndTriaged() {
        var guest = guestToken();
        var report = Map.of("type", "GAMEPLAY_BUG", "description", "The timer froze on question three.");
        var first = body(publicPost("/api/v1/reports", report, guest)).path("id").asText();
        assertEquals(first, body(publicPost("/api/v1/reports", report, guest)).path("id").asText(), "duplicates collapse");
        assertEquals(400, publicPost("/api/v1/reports", Map.of("type", "GAMEPLAY_BUG", "description", "x"), guest).getStatusCode().value());
        assertEquals(400, publicPost("/api/v1/reports", Map.of("type", "INCORRECT_QUESTION", "description", "Wrong answer here"), guest).getStatusCode().value());
        assertEquals(400, publicPost("/api/v1/reports", Map.of("type", "HACKING", "description", "Something odd"), guest).getStatusCode().value());
        var b = new Browser().login();
        var updated = body(b.patch("/api/v1/admin/reports/" + first, Map.of("status", "RESOLVED", "priority", "HIGH", "adminNotes", "Fixed in next deploy")));
        assertEquals("RESOLVED", updated.path("status").asText()); assertFalse(updated.path("resolvedAt").isNull());
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM admin_audit_logs WHERE action='REPORT_UPDATED' AND target_id=?", Integer.class, first) > 0);
        assertEquals(400, b.patch("/api/v1/admin/reports/" + first, Map.of("status", "CLOSED")).getStatusCode().value());
    }

    @Test void announcementsAreScheduledArchivedAndServedAsPlainText() {
        var b = new Browser().login();
        var future = body(b.post("/api/v1/admin/announcements", Map.of("title", "Diwali tournament", "message", "Starts soon", "type", "GENERAL", "priority", "NORMAL",
                "startsAt", Instant.now().plus(Duration.ofDays(2)).toString())));
        assertEquals("SCHEDULED", future.path("state").asText());
        var live = body(b.post("/api/v1/admin/announcements", Map.of("title", "<b>New game</b>", "message", "Rapid Fire is live!", "type", "NEW_GAME", "priority", "HIGH")));
        assertEquals("LIVE", live.path("state").asText());
        var publicStatus = body(http.getForEntity("/api/v1/platform/status", String.class)).path("announcements").toString();
        assertTrue(publicStatus.contains("Rapid Fire is live!")); assertFalse(publicStatus.contains("Diwali tournament"));
        assertEquals(400, b.post("/api/v1/admin/announcements", Map.of("title", "Bad", "message", "x\u0000y", "type", "GENERAL", "priority", "NORMAL")).getStatusCode().value());
        assertEquals(400, b.post("/api/v1/admin/announcements", Map.of("title", "Bad", "message", "Ends before it starts", "type", "GENERAL", "priority", "NORMAL",
                "startsAt", Instant.now().toString(), "expiresAt", Instant.now().minusSeconds(60).toString())).getStatusCode().value());
        assertEquals("ARCHIVED", body(b.post("/api/v1/admin/announcements/" + live.path("id").asText() + "/archive", null)).path("state").asText());
        assertFalse(body(http.getForEntity("/api/v1/platform/status", String.class)).path("announcements").toString().contains("Rapid Fire is live!"));
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM admin_audit_logs WHERE action='ANNOUNCEMENT_ARCHIVED'", Integer.class) > 0);
    }

    @Test void auditLogIsAppendOnlyAndSearchable() {
        var b = new Browser().login();
        assertThrows(Exception.class, () -> jdbc.update("DELETE FROM admin_audit_logs"));
        assertThrows(Exception.class, () -> jdbc.update("UPDATE admin_audit_logs SET actor='someone'"));
        var page = body(b.get("/api/v1/admin/audit-logs?action=ADMIN_LOGIN&size=5"));
        assertTrue(page.path("total").asInt() >= 1);
        page.path("items").forEach(i -> assertEquals("ADMIN_LOGIN", i.path("action").asText()));
        assertEquals(405, b.call(HttpMethod.DELETE, "/api/v1/admin/audit-logs", null).getStatusCode().value());
    }

    @Test void expensesValidateAndNeverMixCurrencies() {
        var b = new Browser().login();
        assertEquals(400, b.post("/api/v1/admin/expenses", Map.of("category", "HOSTING", "amount", -5, "currency", "INR", "billingDate", "2026-11-01")).getStatusCode().value());
        assertEquals(400, b.post("/api/v1/admin/expenses", Map.of("category", "HOSTING", "amount", 5, "currency", "XYZ", "billingDate", "2026-11-01")).getStatusCode().value());
        var created = body(b.post("/api/v1/admin/expenses", Map.of("category", "HOSTING", "amount", 12.5, "currency", "usd", "billingDate", LocalDate.now().toString(), "description", "Railway")));
        assertEquals("USD", created.path("currency").asText());
        var revenue = body(b.get("/api/v1/admin/revenue"));
        assertFalse(revenue.path("adsense").path("configured").asBoolean(), "never invents an integration");
        assertEquals(204, b.call(HttpMethod.DELETE, "/api/v1/admin/expenses/" + created.path("id").asText(), null).getStatusCode().value());
    }

    @Test void everyAdminReadEndpointRespondsWithRealQueries() {
        var b = new Browser().login();
        var guest = guestToken();
        publicPost("/api/v1/reports", Map.of("type", "UI_ISSUE", "description", "Button overlaps on small phones"), guest);
        var room = body(publicPost("/api/v1/bhajan-battle/rooms", bhajanRoom(), guest));
        var qid = jdbc.queryForObject("SELECT id FROM bhajan_questions LIMIT 1", UUID.class);
        var match = jdbc.queryForList("SELECT id FROM game_sessions LIMIT 1", UUID.class);
        var guestId = jdbc.queryForObject("SELECT id FROM guest_identities ORDER BY created_at DESC LIMIT 1", UUID.class);
        var paths = new ArrayList<>(List.of("/api/v1/admin/dashboard", "/api/v1/admin/dashboard?range=today", "/api/v1/admin/dashboard?range=90d&tz=UTC", "/api/v1/admin/dashboard/live",
                "/api/v1/admin/analytics/overview?range=30d", "/api/v1/admin/analytics/players?range=yesterday", "/api/v1/admin/analytics/games?range=7d",
                "/api/v1/admin/analytics/retention?range=90d", "/api/v1/admin/analytics/acquisition?range=30d", "/api/v1/admin/analytics/funnel?range=custom&from=2025-12-01&to=2025-12-31",
                "/api/v1/admin/games", "/api/v1/admin/games/RAPID_FIRE", "/api/v1/admin/games/RAPID_FIRE/question-statistics", "/api/v1/admin/games/BHAJAN_BATTLE/question-statistics?days=30",
                "/api/v1/admin/games/MATHS_MAYHEM/question-statistics", "/api/v1/admin/games/DOTS_AND_BOXES/question-statistics", "/api/v1/admin/games/BHAJAN_BATTLE/questions/" + qid,
                "/api/v1/admin/rooms", "/api/v1/admin/rooms?game=BHAJAN_BATTLE&phase=LOBBY&sort=activity_desc", "/api/v1/admin/rooms/" + room.path("state").path("roomCode").asText(),
                "/api/v1/admin/matches", "/api/v1/admin/matches?status=COMPLETED&game=DOTS_AND_BOXES&from=2025-01-01&to=2026-12-31&sort=duration_desc", "/api/v1/admin/matches?q=owner",
                "/api/v1/admin/players", "/api/v1/admin/players?online=true", "/api/v1/admin/players?banned=true&activeWithinDays=30&sort=games", "/api/v1/admin/players?q=Host",
                "/api/v1/admin/players/" + guestId, "/api/v1/admin/reports", "/api/v1/admin/reports?status=OPEN&sort=priority&q=phones", "/api/v1/admin/reports/summary",
                "/api/v1/admin/revenue", "/api/v1/admin/expenses", "/api/v1/admin/announcements", "/api/v1/admin/announcements?state=LIVE",
                "/api/v1/admin/system/health", "/api/v1/admin/system/metrics", "/api/v1/admin/system/errors?severity=ERROR",
                "/api/v1/admin/audit-logs", "/api/v1/admin/audit-logs/actions", "/api/v1/admin/settings", "/api/v1/admin/auth/security"));
        if (!match.isEmpty()) paths.add("/api/v1/admin/matches/" + match.getFirst());
        for (var path : paths) {
            var r = b.get(path);
            assertEquals(200, r.getStatusCode().value(), path + " → " + r.getBody());
            assertFalse(r.getBody().contains("password_hash") || r.getBody().contains("token_hash") || r.getBody().contains(guest), path + " leaks a secret");
        }
        assertEquals(400, b.get("/api/v1/admin/dashboard?range=custom&from=2026-12-03&to=2026-12-01").getStatusCode().value());
        assertEquals(404, b.get("/api/v1/admin/games/UNKNOWN_GAME").getStatusCode().value());
        assertEquals(400, b.get("/api/v1/admin/players?size=5&page=-1").getStatusCode().value());
    }

    // ------------------------------------------------------------------ analytics accuracy
    @Test void analyticsAggregationRespectsTimezonesDistinctIdentitiesAndDuplicates() {
        // Two identities created in "December 2025". Times straddle IST midnight (18:30 UTC).
        // Fixed identifiers keep this fixture idempotent across repeated runs on the same database.
        UUID a = UUID.fromString("00000000-0000-4000-8000-00000000000a"), c = UUID.fromString("00000000-0000-4000-8000-00000000000c");
        for (var id : List.of(a, c)) jdbc.update("INSERT INTO guest_identities(id,token_hash,created_at,expires_at,last_seen_at) VALUES(?,?,?,?,?) ON CONFLICT DO NOTHING",
                id, "f".repeat(63) + id.toString().charAt(35), Timestamp.from(Instant.parse("2025-12-01T10:00:00Z")),
                Timestamp.from(Instant.parse("2027-12-31T00:00:00Z")), Timestamp.from(Instant.parse("2025-12-01T10:00:00Z")));
        UUID m1 = UUID.fromString("00000000-0000-4000-8000-0000000000e1"), m2 = UUID.fromString("00000000-0000-4000-8000-0000000000e2");
        var events = List.of(
                ev("ROOM_JOINED", "2025-12-09T18:29:59Z", a, null),   // 9 Dec 23:59:59 IST
                ev("ROOM_JOINED", "2025-12-09T18:30:00Z", c, null),   // 10 Dec 00:00:00 IST
                ev("ROOM_JOINED", "2025-12-09T19:00:00Z", c, null),   // same identity again
                ev("MATCH_STARTED", "2025-12-09T19:05:00Z", null, m1),
                ev("MATCH_STARTED", "2025-12-09T19:06:00Z", null, m2),
                ev("MATCH_COMPLETED", "2025-12-09T19:20:00Z", null, m1));
        for (var e : events) { recorder.offer(e); recorder.offer(e); } // duplicates are ignored by event id
        recorder.flush();
        analytics.clearCache(); // the fixture is back-dated, earlier than anything the cache may have seen
        assertEquals(6, jdbc.queryForObject("SELECT count(*) FROM analytics_events WHERE occurred_at BETWEEN '2025-12-09' AND '2025-12-11'", Integer.class));

        var ist = analytics.period(LocalDate.of(2025, 12, 10).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant(), LocalDate.of(2025, 12, 11).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant());
        assertEquals(1L, ist.activeIdentities(), "only identity c is active on 10 Dec IST");
        assertEquals(2L, ist.matchesStarted());
        assertEquals(0.5, ist.completionRate(), 1e-9);
        var utc = analytics.period(Instant.parse("2025-12-09T00:00:00Z"), Instant.parse("2025-12-10T00:00:00Z"));
        assertEquals(2L, utc.activeIdentities(), "both identities are active on 9 Dec UTC");
        assertEquals(2L, utc.returningIdentities());

        var empty = analytics.period(Instant.parse("2025-12-20T00:00:00Z"), Instant.parse("2025-12-21T00:00:00Z"));
        assertEquals(0L, empty.matchesStarted()); assertNull(empty.completionRate(), "no rate without started matches");
        var overview = analytics.overview(analytics.range("custom", LocalDate.of(2025, 12, 8), LocalDate.of(2025, 12, 10), "Asia/Kolkata"));
        @SuppressWarnings("unchecked") var daily = (List<Map<String,Object>>) overview.get("dailyActive");
        assertEquals(3, daily.size());
        assertEquals(1L, daily.get(1).get("activeIdentities")); assertEquals(1L, daily.get(2).get("activeIdentities"));
    }

    AnalyticsRecorder.Event ev(String type, String at, UUID guest, UUID match) {
        return new AnalyticsRecorder.Event(UUID.nameUUIDFromBytes((type + at + guest + match).getBytes()), type, Instant.parse(at), AnalyticsRecorder.Source.SERVER,
                guest, null, "BHAJAN_BATTLE", "TESTAB", match, Map.of());
    }
}
