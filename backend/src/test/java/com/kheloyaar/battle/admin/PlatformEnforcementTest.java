package com.kheloyaar.battle.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.dots.model.DotsSettings;
import com.kheloyaar.battle.dots.service.*;
import com.kheloyaar.battle.game.*;
import com.kheloyaar.battle.platform.*;
import com.kheloyaar.battle.platform.PlatformConfigService.GameStatus;
import com.kheloyaar.battle.platform.analytics.AnalyticsRecorder;
import com.kheloyaar.battle.platform.moderation.BanService;
import com.kheloyaar.battle.player.*;
import com.kheloyaar.battle.question.*;
import com.kheloyaar.battle.rapidfire.model.*;
import com.kheloyaar.battle.rapidfire.provider.RapidFireQuestionProvider;
import com.kheloyaar.battle.room.*;
import com.kheloyaar.battle.websocket.GameEventPublisher;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.*;
import java.util.*;
import java.util.concurrent.ScheduledFuture;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Backend enforcement of availability, maintenance, settings limits, bans and runtime limits. */
class PlatformEnforcementTest {
    static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-01T00:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
    MutableClock clock = new MutableClock();
    BattleProperties props = new BattleProperties("http://localhost:3000", 12, 60, 1800, 120, 500, 20, 3, 4, 8, 5, "", "");
    PlatformConfigService config; BanService bans; AnalyticsRecorder analytics; PlatformHooksImpl hooks;
    GameService quiz; DotsService dots; PlayerSessionService sessions; GameScheduler scheduler;

    @BeforeEach void setup() {
        var jdbc = mock(JdbcTemplate.class);
        config = new PlatformConfigService(jdbc, new ObjectMapper(), props, clock);
        bans = new BanService(jdbc, clock);
        analytics = mock(AnalyticsRecorder.class);
        hooks = new PlatformHooksImpl(config, bans, analytics, new SimpleMeterRegistry(), clock);
        sessions = new PlayerSessionService(props, clock);
        scheduler = new GameScheduler() {
            @Override public void schedule(Room r, Instant deadline, Clock c, Runnable action) { r.deadline = deadline; }
            @Override public ScheduledFuture<?> later(long delay, Runnable action) { return mock(ScheduledFuture.class); }
        };
        var questions = mock(QuestionService.class);
        var q = new Question(UUID.randomUUID(), "Test?", "PRAANDHAN", "EASY", "Explanation", "Title", "Author", "https://example.org", "PUBLIC_DOMAIN", "sa",
                List.of(new Question.Option(UUID.randomUUID(), "One", true), new Question.Option(UUID.randomUUID(), "Two", false)));
        when(questions.select(any())).thenReturn(new QuestionService.Deck(List.of(q), List.of(q), List.of(q)));
        var rooms = new RoomSupport();
        quiz = new GameService(new InMemoryGameStateStore(), sessions, questions, scheduler, mock(GameEventPublisher.class), mock(ResultService.class), props, clock, rooms);
        dots = new DotsService(sessions, rooms, scheduler, mock(DotsResults.class), mock(SimpMessagingTemplate.class), props, clock, 3);
        quiz.platformHooks(hooks); dots.platformHooks(hooks);
    }
    @AfterEach void stop() { scheduler.shutdown(); }

    GameException rejected(Runnable action) { return assertThrows(GameException.class, action::run); }
    GameService.Registration bhajanRoom(UUID guest) { return quiz.create("Host", "sun", new RoomSettings(1, 15, 4, "MIXED"), null, guest); }

    @Test void disabledGameBlocksNewRoomsJoinsAndStartsButLetsRunningMatchesFinish() {
        var host = bhajanRoom(UUID.randomUUID()); String code = host.state().roomCode();
        var guest = quiz.join(code, "Friend", "diya", UUID.randomUUID());
        var h = sessions.authenticate("Bearer " + host.token()); var g = sessions.authenticate("Bearer " + guest.token());
        quiz.connected(h, "h"); quiz.connected(g, "g"); quiz.ready(code, g, true);

        config.updateStatus("BHAJAN_BATTLE", GameStatus.DISABLED, null, null, null);
        assertEquals("GAME_DISABLED", rejected(() -> bhajanRoom(UUID.randomUUID())).code);
        assertEquals("GAME_DISABLED", rejected(() -> quiz.join(code, "Late", "lotus", UUID.randomUUID())).code);
        assertEquals("GAME_DISABLED", rejected(() -> quiz.start(code, h)).code);
        assertEquals(503, rejected(() -> quiz.start(code, h)).status.value());

        config.updateStatus("BHAJAN_BATTLE", GameStatus.ENABLED, null, null, null);
        quiz.start(code, h);
        config.updateStatus("BHAJAN_BATTLE", GameStatus.DISABLED, null, null, null);
        // A match already running is untouched: players may still reconnect.
        quiz.disconnected(g, "g");
        assertDoesNotThrow(() -> quiz.connected(g, "g2"));
        assertNotEquals(GameState.CANCELLED, quiz.room(code).state);
    }

    @Test void maintenanceAndComingSoonCarryPublicMessages() {
        config.updateStatus("DOTS_AND_BOXES", GameStatus.MAINTENANCE, null, null, "Board upgrade until 6 pm.");
        var e = rejected(() -> dots.create("Host", "sun", DotsSettings.defaults(), UUID.randomUUID()));
        assertEquals("GAME_MAINTENANCE", e.code); assertEquals("Board upgrade until 6 pm.", e.getMessage());
        config.updateStatus("DOTS_AND_BOXES", GameStatus.COMING_SOON, null, null, null);
        assertEquals("GAME_COMING_SOON", rejected(() -> dots.create("Host", "sun", DotsSettings.defaults(), UUID.randomUUID())).code);
    }

    @Test void globalMaintenanceBlocksEveryGameUntilDisabled() {
        var s = config.settings();
        config.updateSettings(new PlatformSettings(true, "Back soon", s.feedbackEnabled(), s.announcementsEnabled(), s.adsEnabled(), s.reconnectGraceSeconds(),
                s.emptyRoomSeconds(), s.roomIdleSeconds(), s.maxRoomCapacity(), s.analyticsRetentionDays(), s.displayTimezone()));
        var e = rejected(() -> bhajanRoom(UUID.randomUUID()));
        assertEquals("PLATFORM_MAINTENANCE", e.code); assertEquals("Back soon", e.getMessage());
        assertEquals("PLATFORM_MAINTENANCE", rejected(() -> dots.create("Host", "sun", DotsSettings.defaults(), UUID.randomUUID())).code);
        config.updateSettings(s);
        assertNotNull(bhajanRoom(UUID.randomUUID()));
    }

    @Test void capacityAndSettingRestrictionsAreEnforcedOnCreateAndOnSettingsChanges() {
        config.updateSettings("BHAJAN_BATTLE", Map.of("maxPlayers", 4));
        assertEquals("CAPACITY_LIMIT", rejected(() -> quiz.create("Host", "sun", new RoomSettings(1, 15, 10, "MIXED"), null, UUID.randomUUID())).code);
        var host = bhajanRoom(UUID.randomUUID());
        var h = sessions.authenticate("Bearer " + host.token());
        assertEquals("CAPACITY_LIMIT", rejected(() -> quiz.settings(host.state().roomCode(), h, new RoomSettings(1, 15, 8, "MIXED"))).code);

        config.updateSettings("DOTS_AND_BOXES", Map.of("allowedBoardSizes", List.of(6, 8), "allowedTurnSeconds", List.of(0, 30)));
        assertEquals("SETTING_UNAVAILABLE", rejected(() -> dots.create("Host", "sun", new DotsSettings(4, 4, 0), UUID.randomUUID())).code);
        assertEquals("SETTING_UNAVAILABLE", rejected(() -> dots.create("Host", "sun", new DotsSettings(6, 6, 15), UUID.randomUUID())).code);
        assertNotNull(dots.create("Host", "sun", new DotsSettings(8, 8, 30), UUID.randomUUID()));

        config.updateSettings("RAPID_FIRE", Map.of("allowedDifficulties", List.of("MIXED")));
        var easy = new RapidFireSettings(Difficulty.EASY, List.of(Category.HISTORY), 5, 10, 4);
        assertEquals("SETTING_UNAVAILABLE", rejected(() -> quiz.create("Host", "sun", easy.quiz(), new RapidFireQuestionProvider(easy, null), UUID.randomUUID())).code);
    }

    @Test void adminSettingsOnlyAcceptSupportedKeysAndConsistentDefaults() {
        assertEquals("UNSUPPORTED_SETTING", rejected(() -> config.updateSettings("DOTS_AND_BOXES", Map.of("maxPlayers", 4))).code);
        assertEquals("UNSUPPORTED_SETTING", rejected(() -> config.updateSettings("BHAJAN_BATTLE", Map.of("difficulty", "EASY"))).code);
        assertEquals("INVALID_SETTINGS", rejected(() -> config.updateSettings("RAPID_FIRE", Map.of("questionSeconds", 17))).code);
        assertEquals("INVALID_SETTINGS", rejected(() -> config.updateSettings("DOTS_AND_BOXES", Map.of("allowedBoardSizes", List.of(6), "boardSize", 4))).code);
        assertEquals("INVALID_SETTINGS", rejected(() -> config.updateSettings("DOTS_AND_BOXES", Map.of("allowedBoardSizes", List.of()))).code);
        assertEquals("INVALID_SETTINGS", rejected(() -> config.updateSettings("DOTS_AND_BOXES", Map.of("allowedBoardSizes", List.of(4, 5)))).code);
        assertEquals(List.of(4, 8), config.updateSettings("DOTS_AND_BOXES", Map.of("allowedBoardSizes", List.of(8, 4), "boardSize", 8)).settings().get("allowedBoardSizes"));
        assertEquals("INVALID_ORDER", rejected(() -> config.updateStatus("RAPID_FIRE", null, null, 120, null)).code);
    }

    @Test void temporaryBanBlocksCreateJoinAndReconnectUntilItExpires() {
        UUID banned = UUID.randomUUID();
        var host = bhajanRoom(UUID.randomUUID()); String code = host.state().roomCode();
        var seat = quiz.join(code, "Banned", "diya", banned);
        var s = sessions.authenticate("Bearer " + seat.token());
        var h = sessions.authenticate("Bearer " + host.token());
        quiz.connected(h, "h"); quiz.connected(s, "socket"); quiz.ready(code, s, true);
        bans.ban(banned, "Spam", clock.now.plus(Duration.ofHours(1)));
        assertEquals("PLAYER_BANNED", rejected(() -> bhajanRoom(banned)).code);
        assertEquals(403, rejected(() -> quiz.join(code, "Again", "diya", banned)).status.value());
        // A still-seated banned player blocks the start (the admin service also removes them immediately).
        assertEquals("PLAYER_RESTRICTED", rejected(() -> quiz.start(code, h)).code);
        quiz.disconnected(s, "socket");
        assertEquals("PLAYER_BANNED", rejected(() -> quiz.connected(s, "again")).code);

        clock.now = clock.now.plus(Duration.ofMinutes(61));
        assertFalse(bans.isBanned(banned));
        assertNotNull(bhajanRoom(banned));
    }

    @Test void indefiniteBanAndUnban() {
        UUID id = UUID.randomUUID();
        bans.ban(id, "Abuse", null);
        clock.now = clock.now.plus(Duration.ofDays(3000));
        assertTrue(bans.isBanned(id));
        bans.unban(id, "Appeal accepted");
        assertFalse(bans.isBanned(id));
        assertEquals("INVALID_EXPIRY", rejected(() -> bans.ban(id, "Past", clock.now.minusSeconds(1))).code);
    }

    @Test void runtimeLimitsComeFromPlatformSettings() {
        var s = config.settings();
        config.updateSettings(new PlatformSettings(false, s.maintenanceMessage(), true, true, false, 30, 60, 600, 20, 395, "Asia/Kolkata"));
        var host = bhajanRoom(UUID.randomUUID());
        var h = sessions.authenticate("Bearer " + host.token());
        quiz.connected(h, "h"); quiz.disconnected(h, "h");
        clock.now = clock.now.plusSeconds(31);
        assertEquals("RECONNECT_EXPIRED", rejected(() -> quiz.connected(h, "again")).code);
        assertThrows(GameException.class, () -> config.updateSettings(new PlatformSettings(false, "x", true, true, false, 31, 60, 600, 20, 395, "Asia/Kolkata")));
        assertThrows(GameException.class, () -> config.updateSettings(new PlatformSettings(false, "x", true, true, false, 30, 60, 600, 20, 395, "Mars/Olympus")));
    }

    @Test void lifecycleIsRecordedAsServerEventsWithIdentitiesOnly() {
        UUID hostId = UUID.randomUUID(), guestId = UUID.randomUUID();
        var host = bhajanRoom(hostId); String code = host.state().roomCode();
        var guest = quiz.join(code, "Friend", "diya", guestId);
        var h = sessions.authenticate("Bearer " + host.token()); var g = sessions.authenticate("Bearer " + guest.token());
        quiz.connected(h, "h"); quiz.connected(g, "g"); quiz.ready(code, g, true); quiz.start(code, h);
        verify(analytics).server(eq("ROOM_CREATED"), eq(hostId), eq("BHAJAN_BATTLE"), eq(code), isNull(), anyMap());
        verify(analytics).server(eq("ROOM_JOINED"), eq(guestId), eq("BHAJAN_BATTLE"), eq(code), isNull(), anyMap());
        verify(analytics).server(eq("MATCH_STARTED"), isNull(), eq("BHAJAN_BATTLE"), eq(code), any(UUID.class), argThat(m -> Boolean.FALSE.equals(m.get("rematch"))));
        verify(analytics, times(2)).server(eq("MATCH_PARTICIPANT"), any(UUID.class), eq("BHAJAN_BATTLE"), eq(code), any(UUID.class), anyMap());
        // A reconnection (not the first connection) is recorded once.
        quiz.disconnected(g, "g"); quiz.connected(g, "g2");
        verify(analytics).server(eq("PLAYER_DISCONNECTED"), eq(guestId), anyString(), anyString(), any(), anyMap());
        verify(analytics, times(1)).server(eq("PLAYER_RECONNECTED"), eq(guestId), anyString(), anyString(), any(), anyMap());
    }
}
