package com.kheloyaar.battle.codebreaker;
import com.kheloyaar.battle.codebreaker.model.*;
import com.kheloyaar.battle.codebreaker.model.CodeRoom.*;
import com.kheloyaar.battle.codebreaker.service.*;
import com.kheloyaar.battle.codebreaker.dto.CodeView;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.game.GameScheduler;
import com.kheloyaar.battle.player.PlayerSessionService;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.room.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class CodeServiceTest {
    static class TestClock extends Clock {Instant now=Instant.parse("2026-12-05T00:00:00Z");public Instant instant(){return now;}public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}void advance(long ms){now=now.plusMillis(ms);}}
    static class ManualScheduler extends GameScheduler {Runnable task;long delay;@Override public ScheduledFuture<?> later(long ms,Runnable action){task=action;delay=ms;return mock(ScheduledFuture.class);}void fire(TestClock clock){var action=task;clock.advance(delay);action.run();}}
    TestClock clock;ManualScheduler scheduler;CodeResults results;CodeService games;PlayerSessionService sessions;RoomSupport support;SimpMessagingTemplate messages;Session a,b;CodeRoom r;
    @BeforeEach void setup(){clock=new TestClock();scheduler=new ManualScheduler();results=mock(CodeResults.class);messages=mock(SimpMessagingTemplate.class);support=new RoomSupport();var config=new BattleProperties("http://localhost:3000",12,60,1800,120,500,20,3,4,8,5,"","");sessions=new PlayerSessionService(config,clock);games=new CodeService(sessions,support,scheduler,results,messages,config,clock,60);var host=games.create("Host","sun",CodeSettings.defaults(),UUID.randomUUID());a=sessions.authenticate("Bearer "+host.token());var guest=games.join(a.roomCode(),"Guest","diya",UUID.randomUUID());b=sessions.authenticate("Bearer "+guest.token());r=games.room(a.roomCode());games.connected(a,"a");games.connected(b,"b");games.ready(r.code,b,true);}
    @AfterEach void close(){scheduler.shutdown();}
    Submission request(String code){return new Submission(r.match.id,r.match.turnId,UUID.randomUUID(),r.version,code);}
    Session active(){return r.match.active.equals(a.playerId())?a:b;}Session other(){return active()==a?b:a;}
    void secret(Session s,String value){games.secret(r.code,s,request(value));}
    void start(){games.start(r.code,a);secret(a,"0123");secret(b,"4567");scheduler.fire(clock);assertEquals(Phase.IN_PROGRESS,r.phase);}
    String correct(Session s){return r.match.secrets.get(r.match.opponent(s.playerId()));}
    void guess(String code){games.guess(r.code,active(),request(code));}
    void rejected(String code,Runnable action){assertEquals(code,assertThrows(GameException.class,action::run).code);}
    @Test void rejectsUnsupportedSettings(){
        assertThrows(GameException.class,()->new CodeSettings(null,30,15,CodeSettings.Mode.MANUAL));
        assertThrows(GameException.class,()->new CodeSettings(CodeSettings.Difficulty.CLASSIC,1,15,CodeSettings.Mode.MANUAL));
        assertThrows(GameException.class,()->new CodeSettings(CodeSettings.Difficulty.CLASSIC,30,11,CodeSettings.Mode.MANUAL));
        assertThrows(GameException.class,()->new CodeSettings(CodeSettings.Difficulty.CLASSIC,30,15,null));
    }
    @Test void finalChanceTimeoutAwardsStarterAndPersistsOnce(){
        start();UUID starter=r.match.active;guess(correct(active()));var expired=scheduler.task;
        scheduler.fire(clock);expired.run();
        assertEquals(Phase.COMPLETED,r.phase);assertEquals(starter,r.match.winner);
        assertEquals("CODE_CRACKED",r.match.reason);verify(results,times(1)).save(r);
        assertEquals("TIMEOUT",r.match.history.get(r.match.opponent(starter)).getFirst().status());
    }
    @Test void disconnectedLobbyPlayerExpiresAndBroadcastsUpdatedRoster(){
        games.disconnected(b,"b");long version=r.version;clock.advance(60001);games.cleanup();
        assertEquals(1,r.players.size());assertEquals(Phase.WAITING_FOR_PLAYERS,r.phase);
        assertTrue(r.version>version);assertThrows(GameException.class,()->games.snapshot(r.code,b));
    }
    @Test void hostCapacityAndReadiness(){assertThrows(GameException.class,()->games.join(r.code,"Third","sun",UUID.randomUUID()));assertThrows(GameException.class,()->games.start(r.code,b));games.ready(r.code,b,false);rejected("NOT_READY",()->games.start(r.code,a));games.settings(r.code,a,new CodeSettings(CodeSettings.Difficulty.EXPERT,0,30,CodeSettings.Mode.RANDOM));assertFalse(r.players.get(b.playerId()).ready);}
    @Test void locksSecretsAndGeneratesOnlyMissingAtDeadline(){games.start(r.code,a);var request=request("0123");games.secret(r.code,a,request);games.secret(r.code,a,request);rejected("CODE_LOCKED",()->secret(a,"4567"));scheduler.fire(clock);assertEquals(Phase.COUNTDOWN,r.phase);assertEquals("0123",r.match.secrets.get(a.playerId()));assertTrue(r.match.generated.contains(b.playerId()));assertFalse(r.match.generated.contains(a.playerId()));}
    @Test void everyRandomDifficultyHasFreshValidSecrets(){for(var difficulty:CodeSettings.Difficulty.values()){games.settings(r.code,a,new CodeSettings(difficulty,0,10,CodeSettings.Mode.RANDOM));games.ready(r.code,b,true);games.start(r.code,a);assertEquals(Phase.COUNTDOWN,r.phase);r.match.secrets.values().forEach(code->com.kheloyaar.battle.codebreaker.engine.CodeEngine.validate(code,difficulty.digits()));games.adminCancelMatch(r.code);games.returnToLobby(r.code,a);}}
    @Test void firstPlayerCrackAllowsFinalGuessAndDraw(){start();guess(correct(active()));assertEquals(Phase.FINAL_GUESS,r.phase);assertNull(r.match.winner);guess(correct(active()));assertEquals(Phase.COMPLETED,r.phase);assertNull(r.match.winner);assertEquals("BOTH_CRACKED",r.match.reason);assertEquals(1,r.match.history.get(a.playerId()).size());assertEquals(1,r.match.history.get(b.playerId()).size());verify(results).save(r);}
    @Test void firstPlayerWinsOnlyAfterFinalFailedGuess(){start();UUID first=r.match.active;guess(correct(active()));guess("9876");assertEquals(first,r.match.winner);assertEquals("CODE_CRACKED",r.match.reason);}
    @Test void secondPlayerCracksAndWinsImmediately(){start();guess("9876");UUID second=r.match.active;guess(correct(active()));assertEquals(second,r.match.winner);assertEquals(Phase.COMPLETED,r.phase);}
    @Test void validationDuplicatesAndStaleRequestsNeverConsumeTurns(){start();var who=active();rejected("NOT_YOUR_TURN",()->games.guess(r.code,other(),request("9876")));rejected("REPEATED_DIGIT",()->guess("1111"));assertTrue(r.match.history.get(who.playerId()).isEmpty());var first=request("9876");games.guess(r.code,who,first);games.guess(r.code,who,first);assertEquals(1,r.match.history.get(who.playerId()).size());guess("9876");rejected("DUPLICATE_GUESS",()->guess("9876"));rejected("STALE_GAME",()->games.guess(r.code,active(),new Submission(UUID.randomUUID(),r.match.turnId,UUID.randomUUID(),r.version,"0123")));rejected("STALE_TURN",()->games.guess(r.code,active(),new Submission(r.match.id,UUID.randomUUID(),UUID.randomUUID(),r.version,"0123")));}
    @Test void timeoutConsumesTurnAndThreeConsecutiveTimeoutsForfeit(){start();UUID first=r.match.active;for(int i=0;i<5;i++)scheduler.fire(clock);assertEquals(Phase.COMPLETED,r.phase);assertEquals(r.match.opponent(first),r.match.winner);assertEquals("TIMEOUT_FORFEIT",r.match.reason);assertEquals(3,r.match.history.get(first).size());assertTrue(r.match.history.get(first).stream().allMatch(g->g.code()==null));}
    @Test void deadlineIsEnforcedEvenBeforeScheduledCallback(){start();var player=active();var request=request("9876");clock.advance(30000);rejected("TURN_EXPIRED",()->games.guess(r.code,player,request));assertEquals(1,r.match.history.get(player.playerId()).size());assertNotEquals(player.playerId(),r.match.active);}
    @Test void validGuessResetsTimeoutStreakAndOldTimerCannotChangeNextTurn(){start();scheduler.fire(clock);scheduler.fire(clock);var id=r.match.active;var stale=scheduler.task;guess("9876");long version=r.version;stale.run();assertEquals(version,r.version);assertEquals(0,r.match.timeouts.get(id));}
    @Test void maximumTurnsDrawWithoutPartialScoring(){games.settings(r.code,a,new CodeSettings(CodeSettings.Difficulty.CLASSIC,0,10,CodeSettings.Mode.MANUAL));games.ready(r.code,b,true);start();String[] guesses={"9876","9865","9854","9843","9832","9821","9810","9786","9765","9754"};for(String g:guesses){guess(g);guess(g);}assertEquals("TURN_LIMIT",r.match.reason);assertNull(r.match.winner);assertEquals(10,r.match.history.get(a.playerId()).size());}
    @RepeatedTest(15) void simultaneousGuessesConsumeExactlyOneTurn()throws Exception{start();var player=active();var one=request("9876");var two=request("9865");var gate=new CountDownLatch(1);try(var pool=Executors.newFixedThreadPool(2)){var fs=List.of(one,two).stream().map(s->pool.submit(()->{try{gate.await();games.guess(r.code,player,s);}catch(GameException ignored){}catch(InterruptedException e){throw new RuntimeException(e);}})).toList();gate.countDown();for(var f:fs)f.get(3,TimeUnit.SECONDS);}assertEquals(1,r.match.history.get(player.playerId()).size());}
    @Test void pauseRestoresTimeAndHasCumulativeBudget(){start();clock.advance(7000);games.disconnected(b,"b");assertEquals(Phase.PAUSED,r.phase);assertEquals(23000,r.remainingMillis);clock.advance(20000);games.connected(b,"b2");assertEquals(Phase.IN_PROGRESS,r.phase);assertEquals(40000,r.match.pauseRemaining.get(b.playerId()));assertEquals(clock.instant().plusSeconds(23),r.deadline);games.disconnected(b,"b2");clock.advance(40001);games.cleanup();assertEquals("DISCONNECT_FORFEIT",r.match.reason);assertEquals(a.playerId(),r.match.winner);}
    @Test void bothDisconnectedCancelAndRematchAlternatesWithoutReusingCodes(){start();UUID original=r.match.id,first=r.match.starter;games.disconnected(a,"a");games.disconnected(b,"b");clock.advance(60001);games.cleanup();assertEquals(Phase.CANCELLED,r.phase);assertEquals("BOTH_DISCONNECTED",r.match.reason);r.players.values().forEach(p->p.disconnectedAt=null);games.connected(a,"a2");games.connected(b,"b2");games.rematch(r.code,a);games.rematch(r.code,b);assertNotEquals(original,r.match.id);assertNotEquals(first,r.match.starter);assertTrue(r.match.secrets.isEmpty());assertTrue(r.match.history.values().stream().allMatch(List::isEmpty));assertEquals(Phase.SECRET_CODE_SELECTION,r.phase);}
    @Test void publicAndOpponentViewsNeverLeakPrivateData()throws Exception{start();var who=active();guess("9876");var pub=CodeView.of(r,null,clock.instant());assertNull(pub.ownCode());assertTrue(pub.history().isEmpty());assertTrue(pub.revealedCodes().isEmpty());assertTrue(pub.finalHistories().isEmpty());var opponent=games.snapshot(r.code,who==a?b:a);assertTrue(opponent.history().isEmpty());assertNotEquals(correct(who==a?b:a),opponent.ownCode());games.adminCancelMatch(r.code);assertEquals(2,games.snapshot(r.code,a).revealedCodes().size());assertNull(CodeView.of(r,null,clock.instant()).ownCode());assertTrue(CodeView.of(r,null,clock.instant()).revealedCodes().isEmpty());}
    @Test void moderationSharesLobbyLockAndAdminCancelsWithoutWinner(){var moderation=new RoomModerationService(support,sessions,messages,clock);games.start(r.code,a);assertThrows(GameException.class,()->moderation.kickPlayer(r.code,a,b.playerId()));games.adminCancelMatch(r.code);assertEquals("ADMIN_CANCELLED",r.match.reason);assertNull(r.match.winner);games.returnToLobby(r.code,a);moderation.kickPlayer(r.code,a,b.playerId());assertEquals(1,r.players.size());assertThrows(GameException.class,()->games.snapshot(r.code,b));}
}
