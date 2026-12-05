package com.kheloyaar.battle.admin;

import com.kheloyaar.battle.admin.auth.*;
import com.kheloyaar.battle.admin.service.AdminAnalyticsService;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.platform.*;
import com.kheloyaar.battle.platform.analytics.ClientClassifier;
import com.kheloyaar.battle.platform.observability.ErrorSummaryService;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class AdminUnitTest {
    @Test void totpMatchesRfc6238Vectors() {
        byte[] secret = "12345678901234567890".getBytes();
        // RFC 6238 Appendix B (SHA-1), truncated to six digits.
        assertEquals("287082", Totp.code(secret, 59 / 30));
        assertEquals("081804", Totp.code(secret, 1111111109L / 30));
        assertEquals("005924", Totp.code(secret, 1234567890L / 30));
        assertEquals("279037", Totp.code(secret, 2000000000L / 30));
        long now = 1234567890L;
        assertEquals(now / 30, Totp.verify(secret, "005924", now));
        assertEquals(now / 30, Totp.verify(secret, "005924", now + 30)); // one step of drift
        assertEquals(-1, Totp.verify(secret, "005924", now + 90));
        assertEquals(-1, Totp.verify(secret, "00592", now));
        assertEquals(-1, Totp.verify(secret, null, now));
    }

    @Test void base32RoundTripsSecrets() {
        var random = new SecureRandom();
        for (int i = 0; i < 50; i++) {
            var secret = Totp.newSecret(random);
            assertArrayEquals(secret, Totp.fromBase32(Totp.base32(secret)));
        }
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", Totp.base32("12345678901234567890".getBytes()));
    }

    @Test void secretCipherEncryptsWithAuthenticationAndRequiresAKey() {
        var key = Base64.getEncoder().encodeToString(new byte[32]);
        var cipher = new SecretCipher(new AdminProperties("a", null, null, key, true, 0, 0, null, 0, 0));
        var sealed = cipher.encrypt("seed".getBytes());
        assertNotEquals(sealed, cipher.encrypt("seed".getBytes()), "fresh IV per encryption");
        assertArrayEquals("seed".getBytes(), cipher.decrypt(sealed));
        var tampered = sealed.substring(0, sealed.length() - 4) + "AAAA";
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(tampered));
        var none = new SecretCipher(new AdminProperties("a", null, null, "", true, 0, 0, null, 0, 0));
        assertFalse(none.configured());
        assertEquals("DATA_KEY_MISSING", assertThrows(GameException.class, () -> none.encrypt(new byte[1])).code);
        assertThrows(IllegalStateException.class, () -> new SecretCipher(new AdminProperties("a", null, null, Base64.getEncoder().encodeToString(new byte[16]), true, 0, 0, null, 0, 0)));
    }

    @Test void errorSummariesRedactSecretsButKeepIdentifiers() {
        String scrubbed = ErrorSummaryService.scrub("Bearer abc.def-ghi failed for owner@example.com from 10.0.0.12 password=hunter2 token: Zm9vYmFyYmF6cXV4cXV1eHh4eHh4eHh4eHh4eHh4 game 6ebc918e-2647-46a0-9b2a-004adeaa15a2 jdbc:postgresql://db/x");
        assertFalse(scrubbed.contains("abc.def"));
        assertFalse(scrubbed.contains("owner@example.com"));
        assertFalse(scrubbed.contains("10.0.0.12"));
        assertFalse(scrubbed.contains("hunter2"));
        assertFalse(scrubbed.contains("Zm9vYmFy"));
        assertFalse(scrubbed.contains("jdbc:"));
        assertTrue(scrubbed.contains("6ebc918e-2647-46a0-9b2a-004adeaa15a2"));
        assertTrue(scrubbed.contains("password=[redacted]"));
        assertTrue(ErrorSummaryService.scrub("x".repeat(500)).length() <= 301);
    }

    @Test void clientClassificationKeepsOnlyCoarseValues() {
        String iphone = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1";
        String edge = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36 Edg/120.0";
        assertEquals("mobile", ClientClassifier.device(iphone)); assertEquals("Safari", ClientClassifier.browser(iphone));
        assertEquals("desktop", ClientClassifier.device(edge)); assertEquals("Edge", ClientClassifier.browser(edge));
        assertEquals("bot", ClientClassifier.device("Googlebot/2.1"));
        assertEquals("google.com", ClientClassifier.referrerHost("https://www.google.com/search?q=secret", "kheloyaar.com"));
        assertNull(ClientClassifier.referrerHost("https://kheloyaar.com/games", "kheloyaar.com"));
        assertNull(ClientClassifier.referrerHost("not a url", null));
        assertEquals("/games/rapid-fire/room/:code", ClientClassifier.path("/games/rapid-fire/room/AB23CD?token=x"));
        assertEquals("/games/dots-and-boxes", ClientClassifier.path("/games/dots-and-boxes#top"));
        assertNull(ClientClassifier.path("/<script>"));
        assertEquals("whatsapp", ClientClassifier.token("WhatsApp", 40));
        assertNull(ClientClassifier.token("a b", 40));
    }

    @Test void platformSettingsOnlyAcceptListedValues() {
        var ok = new PlatformSettings(false, "  ", true, true, false, 60, 120, 1800, 20, 395, "Asia/Kolkata").validated();
        assertEquals(PlatformSettings.DEFAULT_MAINTENANCE_MESSAGE, ok.maintenanceMessage());
        assertThrows(GameException.class, () -> new PlatformSettings(false, "x", true, true, false, 61, 120, 1800, 20, 395, "Asia/Kolkata").validated());
        assertThrows(GameException.class, () -> new PlatformSettings(false, "x", true, true, false, 60, 120, 1800, 21, 395, "Asia/Kolkata").validated());
        assertThrows(GameException.class, () -> new PlatformSettings(false, "a\u0007b", true, true, false, 60, 120, 1800, 20, 395, "Asia/Kolkata").validated());
        assertThrows(GameException.class, () -> new PlatformSettings(false, "x".repeat(241), true, true, false, 60, 120, 1800, 20, 395, "Asia/Kolkata").validated());
        // Deployment values outside the option lists still map to the nearest permitted choice.
        assertEquals(60, PlatformSettings.defaults(75, 120, 1800, 20).reconnectGraceSeconds());
    }

    @Test void everyRegisteredGameDeclaresOnlyConsistentSettings() {
        for (var g : GameCatalog.all()) {
            for (var spec : g.settings()) {
                assertTrue(g.defaults().containsKey(spec.key()), g.type() + " default for " + spec.key());
                var value = g.defaults().get(spec.key());
                if (spec.multiple()) assertTrue(spec.options().containsAll((List<?>) value));
                else assertTrue(spec.options().contains(value), g.type() + " " + spec.key());
            }
        }
        assertEquals(6, GameCatalog.all().size());
        assertTrue(GameCatalog.find("DOTS_AND_BOXES").orElseThrow().settings().stream().noneMatch(s -> s.key().equals("maxPlayers")));
    }

    @Test void analyticsRangesAreValidatedAndClampedToToday() {
        var clock = Clock.fixed(Instant.parse("2026-12-04T20:00:00Z"), ZoneOffset.UTC); // 01:30 on 5 Dec in IST
        var props = new BattleProperties("x", 12, 60, 1800, 120, 500, 20, 3, 4, 8, 5, "", "");
        var service = new AdminAnalyticsService(mock(JdbcTemplate.class), new PlatformConfigService(mock(JdbcTemplate.class), new com.fasterxml.jackson.databind.ObjectMapper(), props, clock), clock);
        var today = service.range("today", null, null, "Asia/Kolkata");
        assertEquals(LocalDate.of(2026, 12, 5), today.from());
        assertEquals(Instant.parse("2026-12-04T18:30:00Z"), today.start());
        assertEquals(LocalDate.of(2026, 12, 4), service.range("today", null, null, "UTC").from());
        var week = service.range("7d", null, null, "Asia/Kolkata");
        assertEquals(7, week.days()); assertEquals(week.from().minusDays(7), week.previous().from()); assertEquals(week.from().minusDays(1), week.previous().to());
        assertEquals(LocalDate.of(2026, 12, 5), service.range("custom", LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1), "Asia/Kolkata").to());
        assertThrows(GameException.class, () -> service.range("custom", LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 1), null));
        assertThrows(GameException.class, () -> service.range("custom", LocalDate.of(2024, 1, 1), LocalDate.of(2026, 1, 1), null));
        assertThrows(GameException.class, () -> service.range("custom", null, LocalDate.of(2026, 1, 1), null));
        assertThrows(GameException.class, () -> service.range("7d", null, null, "Not/AZone"));
    }

    @Test void kpiChangesAreOnlyReportedAgainstAValidBaseline() throws Exception {
        var kpi = com.kheloyaar.battle.admin.service.AdminDashboardService.class.getDeclaredMethod("kpi", Number.class, Number.class);
        kpi.setAccessible(true);
        @SuppressWarnings("unchecked") var up = (Map<String,Object>) kpi.invoke(null, 15, 10);
        assertEquals(0.5, (Double) up.get("change"), 1e-9);
        @SuppressWarnings("unchecked") var noBase = (Map<String,Object>) kpi.invoke(null, 15, null);
        assertNull(noBase.get("change"));
        @SuppressWarnings("unchecked") var zero = (Map<String,Object>) kpi.invoke(null, 15, 0);
        assertNull(zero.get("change"));
        @SuppressWarnings("unchecked") var missing = (Map<String,Object>) kpi.invoke(null, null, 3);
        assertEquals("UNAVAILABLE", missing.get("value"));
    }
}
