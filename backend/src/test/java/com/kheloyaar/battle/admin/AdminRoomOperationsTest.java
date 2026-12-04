package com.kheloyaar.battle.admin;

import com.kheloyaar.battle.admin.audit.AuditService;
import com.kheloyaar.battle.admin.service.AdminRoomService;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.dots.model.*;
import com.kheloyaar.battle.dots.service.*;
import com.kheloyaar.battle.game.*;
import com.kheloyaar.battle.maths.model.MathsSettings;
import com.kheloyaar.battle.maths.service.MathsProviders;
import com.kheloyaar.battle.platform.*;
import com.kheloyaar.battle.player.*;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.question.*;
import com.kheloyaar.battle.room.*;
import com.kheloyaar.battle.websocket.GameEventPublisher;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Administrative room actions against the real game engines (Bhajan Battle, Maths Mayhem and Dots & Boxes). */
class AdminRoomOperationsTest {
    Clock clock = Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC);
    BattleProperties config = new BattleProperties("http://localhost:3000", 12, 60, 1800, 120, 500, 20, 3, 4, 8, 5, "", "");
    RoomSupport rooms; PlayerSessionService sessions; GameService quiz; DotsService dots; com.kheloyaar.battle.uttt.service.UtttService uttt; RoomModerationService notices;
    SimpMessagingTemplate messaging; GameScheduler scheduler; ResultService results; DotsResults dotsResults; AuditService audit;
    AdminRoomService admin; Session host, target; ManagedRoom room; String kind;

    @BeforeEach void setup() {
        rooms = new RoomSupport(); sessions = new PlayerSessionService(config, clock); messaging = mock(SimpMessagingTemplate.class);
        scheduler = new GameScheduler() {
            @Override public void schedule(Room r, Instant deadline, Clock c, Runnable action) { r.deadline = deadline; r.timerGeneration++; }
            @Override public ScheduledFuture<?> later(long delay, Runnable action) { return mock(ScheduledFuture.class); }
        };
        var questions = mock(QuestionService.class);
        var q = new Question(UUID.randomUUID(), "Test?", "PRAANDHAN", "EASY", "Explanation", "Title", "Author", "https://example.org", "PUBLIC_DOMAIN", "sa",
                List.of(new Question.Option(UUID.randomUUID(), "One", true), new Question.Option(UUID.randomUUID(), "Two", false)));
        when(questions.select(any())).thenReturn(new QuestionService.Deck(List.of(q), List.of(q), List.of(q)));
        results = mock(ResultService.class); dotsResults = mock(DotsResults.class);
        quiz = new GameService(new InMemoryGameStateStore(), sessions, questions, scheduler, mock(GameEventPublisher.class), results, config, clock, rooms);
        dots = new DotsService(sessions, rooms, scheduler, dotsResults, messaging, config, clock, 3);
        uttt = new com.kheloyaar.battle.uttt.service.UtttService(sessions, rooms, scheduler, mock(com.kheloyaar.battle.uttt.service.UtttResults.class), messaging, config, clock, 3);
        notices = new RoomModerationService(rooms, sessions, messaging, clock);
        audit = mock(AuditService.class);
        var platformConfig = new PlatformConfigService(mock(org.springframework.jdbc.core.JdbcTemplate.class), new com.fasterxml.jackson.databind.ObjectMapper(), config, clock);
        admin = new AdminRoomService(new LiveRoomService(rooms, platformConfig, clock), rooms, quiz, dots, uttt, notices, audit);
    }
    @AfterEach void stop() { scheduler.shutdown(); }

    Session create() {
        String token;
        if (kind.equals("dots")) token = dots.create("Host", "sun", DotsSettings.defaults(), UUID.randomUUID()).token();
        else {
            var settings = MathsSettings.defaults();
            var provider = kind.equals("maths") ? new MathsProviders(config, 30, 200, 500, 40, 4, "").create(settings) : null;
            token = quiz.create("Host", "sun", provider == null ? new RoomSettings(1, 15, 4, "MIXED") : settings.quiz(), provider, UUID.randomUUID()).token();
        }
        hostToken = token;
        return sessions.authenticate("Bearer " + token);
    }
    String hostToken;
    Session join(String code, UUID identity) { return sessions.authenticate("Bearer " + (kind.equals("dots") ? dots.join(code, "Friend", "diya", identity).token() : quiz.join(code, "Friend", "diya", identity).token())); }
    UUID guestId;
    void init(String game) {
        kind = game; host = create(); guestId = UUID.randomUUID(); target = join(host.roomCode(), guestId); room = rooms.managed(host.roomCode()).room();
        connect(host, "host"); connect(target, "target"); ready(target);
    }
    void connect(Session s, String socket) { if (kind.equals("dots")) dots.connected(s, socket); else quiz.connected(s, socket); }
    void ready(Session s) { if (kind.equals("dots")) dots.ready(s.roomCode(), s, true); else quiz.ready(s.roomCode(), s, true); }
    void start() { if (kind.equals("dots")) dots.start(host.roomCode(), host); else quiz.start(host.roomCode(), host); }
    int status(Runnable action) { return assertThrows(GameException.class, action::run).status.value(); }
    String phase() { synchronized (room) { return room.phase(); } }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void closingALobbyRevokesCredentialsAndNotifiesEveryMember(String game) {
        init(game);
        var outcome = admin.close(host.roomCode(), "Abusive behaviour in chat");
        assertEquals(2, outcome.affectedPlayers().size());
        assertFalse(outcome.matchCancelled());
        assertEquals(404, status(() -> rooms.managed(host.roomCode())));
        // Room-specific reconnect credentials are gone.
        assertEquals(401, status(() -> sessions.authenticate("Bearer " + hostToken)));
        assertThrows(GameException.class, () -> { if (kind.equals("dots")) dots.snapshot(host.roomCode(), host); else quiz.snapshot(host.roomCode(), host); });
        verify(messaging, times(2)).convertAndSendToUser(anyString(), eq("/queue/game-events"), argThat(e -> e instanceof RoomModerationService.Event ev && ev.type().equals("REMOVED_FROM_ROOM")), anyMap());
        verify(audit).success(eq("ROOM_CLOSED"), eq("ROOM"), eq(host.roomCode()), eq("Abusive behaviour in chat"), any(), any());
    }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void closingDuringAMatchCancelsTimersAndPreservesTheResult(String game) {
        init(game); start();
        assertEquals("PLAYING", phase());
        var outcome = admin.close(host.roomCode(), "Broken room");
        assertTrue(outcome.matchCancelled());
        if (room instanceof Room r) {
            assertEquals(GameState.CANCELLED, r.state); assertNull(r.deadline); assertNull(r.timer);
            verify(results, atLeastOnce()).save(r);
        } else {
            var r = (DotsRoom) room;
            assertEquals(DotsRoom.Status.CANCELLED, r.status); assertEquals("ROOM_CLOSED", r.match.reason); assertNull(r.deadline); assertNull(r.timer);
            verify(dotsResults, atLeastOnce()).save(eq(r), any());
        }
        assertEquals(404, status(() -> rooms.managed(host.roomCode())));
    }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void cancellingAMatchKeepsTheRoomAndAllowsAReturnToTheLobby(String game) {
        init(game); start();
        var outcome = admin.cancelMatch(host.roomCode(), "Stuck question");
        assertTrue(outcome.matchCancelled());
        assertEquals("FINISHED", phase());
        assertEquals(409, status(() -> admin.cancelMatch(host.roomCode(), "Second attempt")));
        verify(audit).record(eq("MATCH_CANCELLED"), anyString(), eq("ROOM"), eq(host.roomCode()), eq("FAILURE"), contains("Second attempt"), any(), isNull());
        if (kind.equals("dots")) dots.returnToLobby(host.roomCode(), host); else quiz.playAgain(host.roomCode(), host);
        assertEquals("LOBBY", phase());
    }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void removingFromALobbyFreesTheSeatAndBlocksThatIdentityFromRejoining(String game) {
        init(game);
        admin.removePlayer(host.roomCode(), target.playerId(), "Offensive name");
        synchronized (room) { assertEquals(1, room.members().size()); }
        assertEquals(403, status(() -> join(host.roomCode(), guestId)));
        assertEquals(403, status(() -> connect(target, "again")));
        verify(messaging).convertAndSendToUser(eq(target.playerId().toString()), eq("/queue/game-events"), any(RoomModerationService.Event.class), anyMap());
        assertEquals(404, status(() -> admin.removePlayer(host.roomCode(), target.playerId(), "Duplicate request")));
    }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void removingDuringAMatchFollowsTheGamesOwnRules(String game) {
        init(game); start();
        admin.removePlayer(host.roomCode(), target.playerId(), "Abusive behaviour");
        if (room instanceof Room r) {
            // Quiz: the player is recorded as having left and the match continues for everyone else.
            assertTrue(r.players.get(target.playerId()).left);
            assertNotEquals(GameState.CANCELLED, r.state);
        } else {
            // Dots & Boxes: a forfeit to the remaining player, the same rule as leaving.
            var r = (DotsRoom) room;
            assertEquals(DotsRoom.Status.COMPLETED, r.status);
            assertEquals(host.playerId(), r.match.winnerId);
            assertEquals("ADMIN_REMOVED", r.match.reason);
        }
    }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void destructiveActionsRequireAReason(String game) {
        init(game);
        assertEquals(400, status(() -> admin.close(host.roomCode(), " ")));
        assertEquals(400, status(() -> admin.removePlayer(host.roomCode(), target.playerId(), null)));
        assertNotNull(rooms.managed(host.roomCode()));
    }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void duplicateCloseRequestsAreRejectedWithoutSideEffects(String game) {
        init(game);
        admin.close(host.roomCode(), "First");
        assertEquals(404, status(() -> admin.close(host.roomCode(), "Second")));
        verify(messaging, times(2)).convertAndSendToUser(anyString(), anyString(), any(RoomModerationService.Event.class), anyMap());
    }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void closeRacingAStartAlwaysLeavesTheRoomClosed(String game) throws Exception {
        for (int attempt = 0; attempt < 15; attempt++) {
            setup(); init(game);
            race(this::start, () -> admin.close(host.roomCode(), "Race test"));
            assertEquals(404, status(() -> rooms.managed(host.roomCode())));
            if (room instanceof Room r) assertNull(r.deadline);
            else assertNull(((DotsRoom) room).deadline);
        }
    }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void removalRacingStartIsConsistent(String game) throws Exception {
        for (int attempt = 0; attempt < 15; attempt++) {
            setup(); init(game);
            race(this::start, () -> admin.removePlayer(host.roomCode(), target.playerId(), "Race test"));
            synchronized (room) { assertTrue(room.members().get(target.playerId()) == null || room.members().get(target.playerId()).left); }
        }
    }

    @ParameterizedTest @ValueSource(strings = {"bhajan", "maths", "dots"})
    void cancelRacingGameplayCancelsExactlyOnce(String game) throws Exception {
        init(game); start();
        var successes = new java.util.concurrent.atomic.AtomicInteger();
        race(() -> { admin.cancelMatch(host.roomCode(), "Race A"); successes.incrementAndGet(); }, () -> { admin.cancelMatch(host.roomCode(), "Race B"); successes.incrementAndGet(); });
        assertEquals(1, successes.get());
        assertEquals("FINISHED", phase());
    }

    @Test void monitoringNeverExposesSessionTokens() throws Exception {
        init("bhajan");
        var token = sessions.issue(host.playerId(), host.roomCode()).token();
        var json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules().writeValueAsString(admin.detail(host.roomCode()));
        assertFalse(json.contains(token));
        assertFalse(json.toLowerCase(Locale.ROOT).contains("token"));
        assertFalse(json.contains("correct"));
    }

    void race(Runnable... actions) throws Exception {
        var pool = Executors.newFixedThreadPool(actions.length);
        var gate = new CountDownLatch(1);
        try {
            var futures = new ArrayList<Future<?>>();
            for (var a : actions) futures.add(pool.submit(() -> { gate.await(); try { a.run(); } catch (GameException expected) { /* losing side of the race */ } return null; }));
            gate.countDown();
            for (var f : futures) f.get(5, TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
    }
}
