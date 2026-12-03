package com.kheloyaar.battle.game;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.player.*;
import com.kheloyaar.battle.question.*;
import com.kheloyaar.battle.room.*;
import com.kheloyaar.battle.websocket.GameEventPublisher;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameServiceTest {
    static class MutableClock extends Clock {
        final AtomicReference<Instant> instant=new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
        public ZoneId getZone(){return ZoneOffset.UTC;}
        public Clock withZone(ZoneId zone){return this;}
        public Instant instant(){return instant.get();}
        void advance(int seconds){instant.updateAndGet(t->t.plusSeconds(seconds));}
    }
    static class ManualScheduler extends GameScheduler {
        final Map<Room,Runnable> pending=new ConcurrentHashMap<>();
        @Override public void schedule(Room r,Instant deadline,Clock clock,Runnable action){cancel(r);long generation=r.timerGeneration;r.deadline=deadline;pending.put(r,()->{synchronized(r){if(generation==r.timerGeneration)action.run();}});}
        void fire(Room r){pending.remove(r).run();}
    }
    MutableClock clock; ManualScheduler scheduler; InMemoryGameStateStore store;
    PlayerSessionService sessions; GameEventPublisher events; ResultService results; GameService service;
    GameService.Registration host,guest; PlayerSessionService.Session hs,gs; Room room;
    static BattleProperties properties(){return new BattleProperties("http://localhost:3000",12,60,1800,120,500,20,3,4,8,5,"","");}
    static Question question(int n,String difficulty){
        var options=new ArrayList<Question.Option>();for(int i=0;i<4;i++)options.add(new Question.Option(UUID.randomUUID(),"option "+n+"-"+i,i==0));
        return new Question(UUID.randomUUID(),"Question "+n,"PRAANDHAN",difficulty,"Explanation","Title","Traditional author","https://example.org/source","PUBLIC_DOMAIN","sa",options);
    }
    @BeforeEach void setup(){
        clock=new MutableClock();scheduler=new ManualScheduler();store=new InMemoryGameStateStore();sessions=new PlayerSessionService(properties(),clock);events=mock(GameEventPublisher.class);results=mock(ResultService.class);
        var questions=mock(QuestionService.class);
        when(questions.select(any())).thenAnswer(inv->{RoomSettings s=inv.getArgument(0);var first=new ArrayList<Question>();var second=new ArrayList<Question>();for(int i=0;i<s.questionsPerRound();i++){first.add(question(i,"EASY"));second.add(question(i+20,"HARD"));}return new QuestionService.Deck(first,second,java.util.stream.IntStream.range(50,55).mapToObj(i->question(i,"HARD")).toList());});
        service=new GameService(store,sessions,questions,scheduler,events,results,properties(),clock,new RoomSupport());
        host=service.create("Host","lotus",new RoomSettings(1,15,20,"MIXED"));hs=sessions.authenticate("Bearer "+host.token());
        guest=service.join(host.state().roomCode(),"Friend","diya");gs=sessions.authenticate("Bearer "+guest.token());room=service.room(host.state().roomCode());
        service.connected(hs,"host-socket");service.connected(gs,"guest-socket");service.ready(room.code,gs,true);
    }
    @AfterEach void shutdown(){scheduler.shutdown();}
    void start(){service.start(room.code,hs);scheduler.fire(room);assertEquals(GameState.QUESTION_ACTIVE,room.state);}
    GameService.Answer answer(boolean correct){return new GameService.Answer(room.gameId,room.question.id(),room.question.options().get(correct?0:1).id(),UUID.randomUUID());}
    void win(PlayerSessionService.Session session){service.answer(room.code,session,answer(true));}
    @Test void roomCreationJoiningAndCapacity(){assertEquals(2,room.players.size());assertEquals(hs.playerId(),room.hostId);assertNotEquals(host.token(),guest.token());service.settings(room.code,hs,new RoomSettings(1,15,2,"MIXED"));assertThrows(GameException.class,()->service.join(room.code,"Third","flute"));}
    @Test void invalidCodesAndNames(){assertThrows(GameException.class,()->service.join("bad","Bad","lotus"));assertThrows(GameException.class,()->service.join("ZZZZZZ","Bad","lotus"));assertThrows(GameException.class,()->service.join(room.code,"<script>","lotus"));}
    @Test void hostAndMembershipAuthorization(){assertThrows(GameException.class,()->service.start(room.code,gs));assertThrows(GameException.class,()->service.settings(room.code,gs,RoomSettings.defaults()));var other=service.create("Other","sun",RoomSettings.defaults());var os=sessions.authenticate("Bearer "+other.token());assertThrows(GameException.class,()->service.snapshot(room.code,os));}
    @Test void everyoneMustBeReady(){service.ready(room.code,gs,false);assertThrows(GameException.class,()->service.start(room.code,hs));service.ready(room.code,gs,true);service.disconnected(gs,"guest-socket");assertThrows(GameException.class,()->service.start(room.code,hs));}
    @Test void invalidTransitionsAndJoinAfterStart(){start();assertThrows(GameException.class,()->service.start(room.code,hs));assertThrows(GameException.class,()->service.join(room.code,"Late","sun"));assertThrows(IllegalStateException.class,()->room.transition(GameState.WAITING_FOR_PLAYERS));}
    @Test void incorrectAndDuplicateAnswersCannotScore(){start();var wrong=answer(false);service.answer(room.code,gs,wrong);service.answer(room.code,gs,wrong);assertEquals(1,room.attempts.size());assertEquals(0,room.players.get(gs.playerId()).score);assertThrows(GameException.class,()->service.answer(room.code,gs,answer(true)));assertEquals(GameState.QUESTION_ACTIVE,room.state);}
    @Test void clientSubmissionIdCannotBeReusedForDifferentOption(){start();var first=answer(false);service.answer(room.code,gs,first);assertThrows(GameException.class,()->service.answer(room.code,gs,new GameService.Answer(first.gameId(),first.questionId(),room.question.options().get(0).id(),first.submissionId())));}
    @Test void answerDataNotExposedBeforeReveal(){start();var view=service.snapshot(room.code,hs);assertNull(view.question().correctOptionId());assertNull(view.question().explanation());assertNull(view.question().sourceReference());win(hs);assertNotNull(service.snapshot(room.code,gs).question().correctOptionId());}
    @Test void timerExpiryAndLateAnswers(){start();clock.advance(15);assertThrows(GameException.class,()->win(hs));assertEquals(GameState.QUESTION_REVEAL,room.state);assertEquals(1,room.results.size());assertEquals(0,room.results.getFirst().points());}
    @Test void cumulativeScoringAndCompletedResult(){start();win(hs);scheduler.fire(room);assertEquals(GameState.ROUND_TRANSITION,room.state);assertEquals(100,room.players.get(hs.playerId()).score);scheduler.fire(room);assertEquals(2,room.round);win(hs);scheduler.fire(room);assertEquals(GameState.GAME_COMPLETED,room.state);assertEquals(200,room.players.get(hs.playerId()).score);assertEquals(List.of(hs.playerId()),room.winners);verify(results).save(room);service.playAgain(room.code,hs);assertEquals(GameState.WAITING_FOR_PLAYERS,room.state);assertEquals(0,room.players.get(hs.playerId()).score);}
    @Test void tieBreakAwardsExactlyOneWinner(){start();win(hs);scheduler.fire(room);scheduler.fire(room);win(gs);scheduler.fire(room);assertEquals(GameState.TIE_BREAK,room.state);assertEquals(2,room.contenders.size());scheduler.fire(room);assertEquals(3,room.round);win(gs);scheduler.fire(room);assertEquals(GameState.GAME_COMPLETED,room.state);assertEquals(List.of(gs.playerId()),room.winners);assertEquals(200,room.players.get(gs.playerId()).score);}
    @Test void tieBreakLimitDeclaresJointWinners(){start();scheduler.fire(room);scheduler.fire(room);scheduler.fire(room);scheduler.fire(room);scheduler.fire(room);assertEquals(GameState.TIE_BREAK,room.state);scheduler.fire(room);for(int i=0;i<5;i++){scheduler.fire(room);scheduler.fire(room);}assertEquals(GameState.GAME_COMPLETED,room.state);assertEquals(2,room.winners.size());assertEquals(7,room.results.size());}
    @Test void reconnectRestoresSeatScoreAndAnswer(){start();win(hs);service.disconnected(hs,"host-socket");clock.advance(20);var restored=service.reconnect(room.code,hs);assertTrue(restored.submitted());service.connected(hs,"replacement");assertEquals(2,room.players.size());assertEquals(100,room.players.get(hs.playerId()).score);assertTrue(room.players.get(hs.playerId()).connected());}
    @Test void onlyLastSocketDisconnectMarksPlayerOffline(){service.connected(hs,"second-tab");service.disconnected(hs,"host-socket");assertTrue(room.players.get(hs.playerId()).connected());}
    @Test void disconnectedHostMigratesAfterGrace(){service.disconnected(hs,"host-socket");clock.advance(61);service.cleanup();assertEquals(gs.playerId(),room.hostId);assertThrows(GameException.class,()->service.reconnect(room.code,hs));}
    @Test void explicitLeaveMigratesHostAndRevokesRoomAccess(){service.leave(room.code,hs);assertEquals(gs.playerId(),room.hostId);assertThrows(GameException.class,()->service.snapshot(room.code,hs));}
    @Test void emptyRoomCleanup(){service.leave(room.code,hs);service.leave(room.code,gs);clock.advance(121);service.cleanup();assertNull(store.get(room.code));}
    @Test void staleTimersCannotCloseNextQuestion(){start();Runnable obsolete=scheduler.pending.get(room);win(hs);scheduler.fire(room);scheduler.fire(room);obsolete.run();assertEquals(GameState.QUESTION_ACTIVE,room.state);assertEquals(1,room.results.size());}
    @Test void expiredTokenRejected(){clock.advance(12*3600+1);assertThrows(GameException.class,()->sessions.authenticate("Bearer "+host.token()));}
    @Test void simultaneousCorrectAnswersScoreOnce() throws Exception {
        for(int i=0;i<18;i++){var reg=service.join(room.code,"Player "+i,"sun");var s=sessions.authenticate("Bearer "+reg.token());service.connected(s,"s"+i);service.ready(room.code,s,true);}
        start();var answer=answer(true);var barrier=new CyclicBarrier(20);
        try(var executor=Executors.newFixedThreadPool(20)){
            var futures=room.players.keySet().stream().map(id->executor.submit(()->{barrier.await();try{service.answer(room.code,new PlayerSessionService.Session(id,room.code,clock.instant().plusSeconds(60)),new GameService.Answer(answer.gameId(),answer.questionId(),answer.optionId(),UUID.randomUUID()));}catch(GameException ignored){}return null;})).toList();
            for(var future:futures)future.get(5,TimeUnit.SECONDS);
        }
        assertEquals(100,room.players.values().stream().mapToInt(p->p.score).sum());assertEquals(1,room.results.size());assertEquals(1,room.attempts.size());assertEquals(GameState.QUESTION_REVEAL,room.state);verify(events,times(1)).room(room,"QUESTION_ENDED");
    }
    @RepeatedTest(15) void timeoutRacingCorrectAnswerFinalizesOnce() throws Exception {
        start();var answer=answer(true);Runnable timeout=scheduler.pending.get(room);var barrier=new CyclicBarrier(2);
        try(var executor=Executors.newFixedThreadPool(2)){
            var a=executor.submit(()->{barrier.await();try{service.answer(room.code,hs,answer);}catch(GameException ignored){}return null;});
            var b=executor.submit(()->{barrier.await();timeout.run();return null;});a.get(5,TimeUnit.SECONDS);b.get(5,TimeUnit.SECONDS);
        }
        assertEquals(1,room.results.size());assertTrue(room.players.get(hs.playerId()).score==0 || room.players.get(hs.playerId()).score==100);verify(events,times(1)).room(room,"QUESTION_ENDED");
    }
}
