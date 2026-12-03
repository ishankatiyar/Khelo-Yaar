package com.kheloyaar.battle.dots;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.dots.engine.Board;
import com.kheloyaar.battle.dots.model.*;
import com.kheloyaar.battle.dots.model.DotsRoom.*;
import com.kheloyaar.battle.dots.service.*;
import com.kheloyaar.battle.game.GameScheduler;
import com.kheloyaar.battle.player.PlayerSessionService;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.room.RoomSupport;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DotsServiceTest {
    static class TestClock extends Clock {
        Instant now=Instant.parse("2026-12-01T00:00:00Z");
        public Instant instant(){return now;}public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId z){return this;}
        void advance(long millis){now=now.plusMillis(millis);}
    }
    static class ManualScheduler extends GameScheduler {
        Runnable latest;
        long delay;
        @Override public ScheduledFuture<?> later(long milliseconds,Runnable action){latest=action;delay=milliseconds;return mock(ScheduledFuture.class);}
        void fire(TestClock clock){var task=latest;clock.advance(delay);task.run();}
    }
    TestClock clock;ManualScheduler scheduler;PlayerSessionService sessions;DotsResults results;DotsService games;
    DotsService.Registration a,b;Session sa,sb;DotsRoom r;
    @BeforeEach void setup(){
        clock=new TestClock();scheduler=new ManualScheduler();
        var config=new BattleProperties("http://localhost:3000",12,60,1800,120,500,20,1,4,8,5,"","");
        sessions=new PlayerSessionService(config,clock);results=mock(DotsResults.class);
        games=new DotsService(sessions,new RoomSupport(),scheduler,results,mock(SimpMessagingTemplate.class),config,clock,3);
        a=games.create("One","lotus",new DotsSettings(4,4,15));sa=sessions.authenticate("Bearer "+a.token());
        b=games.join(a.state().roomCode(),"Two","sun");sb=sessions.authenticate("Bearer "+b.token());r=games.room(sa.roomCode());
        games.connected(sa,"a");games.connected(sb,"b");games.ready(r.code,sb,true);
    }
    @AfterEach void shutdown(){scheduler.shutdown();}
    @Test void sharedSocketGatewayEnforcesDotsMembershipAndGameNamespace(){
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<com.kheloyaar.battle.game.GameService> bhajan=mock(org.springframework.beans.factory.ObjectProvider.class);
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<DotsService> dots=mock(org.springframework.beans.factory.ObjectProvider.class);
        when(dots.getObject()).thenReturn(games);
        var gate=new com.kheloyaar.battle.websocket.RoomChannelInterceptor(sessions,bhajan,new com.kheloyaar.battle.security.RateLimiter(clock));gate.dots(dots);
        var connect=org.springframework.messaging.simp.stomp.StompHeaderAccessor.create(org.springframework.messaging.simp.stomp.StompCommand.CONNECT);
        connect.setSessionId("gateway");connect.setNativeHeader("Authorization","Bearer "+a.token());connect.setLeaveMutable(true);
        assertNotNull(gate.preSend(org.springframework.messaging.support.MessageBuilder.createMessage(new byte[0],connect.getMessageHeaders()),null));
        for(String destination:List.of("/app/rooms/"+r.code+"/dots-and-boxes/move","/app/rooms/"+r.code+"/answer","/app/rooms/ZZZZZZ/start")){
            var header=org.springframework.messaging.simp.stomp.StompHeaderAccessor.create(org.springframework.messaging.simp.stomp.StompCommand.SEND);
            header.setSessionId("gateway");header.setUser(sa);header.setDestination(destination);
            var message=org.springframework.messaging.support.MessageBuilder.createMessage(new byte[0],header.getMessageHeaders());
            if(destination.endsWith("/move"))assertNotNull(gate.preSend(message,null));else assertThrows(GameException.class,()->gate.preSend(message,null));
        }
        var outbound=org.springframework.messaging.simp.SimpMessageHeaderAccessor.create(org.springframework.messaging.simp.SimpMessageType.MESSAGE);outbound.setSessionId("gateway");
        var delivered=org.springframework.messaging.support.MessageBuilder.createMessage(new byte[0],outbound.getMessageHeaders());
        assertNotNull(gate.authorizeOutbound(delivered,null));games.leave(r.code,sa);assertNull(gate.authorizeOutbound(delivered,null));verifyNoInteractions(bhajan);
    }
    void start(){games.start(r.code,sa);assertEquals(Status.STARTING,r.status);scheduler.fire(clock);assertEquals(Status.IN_PROGRESS,r.status);}
    Session current(){return r.match.players.get(r.match.board.current()-1).equals(sa.playerId())?sa:sb;}
    Move move(int row,int col){return new Move(r.match.id,Board.Orientation.HORIZONTAL,row,col,UUID.randomUUID(),r.version);}
    @Test void capacityHostAuthorizationAndReadiness(){assertEquals(Status.READY,r.status);assertThrows(GameException.class,()->games.join(r.code,"Third","diya"));assertThrows(GameException.class,()->games.start(r.code,sb));games.ready(r.code,sb,false);assertEquals(Status.WAITING_FOR_PLAYERS,r.status);assertThrows(GameException.class,()->games.start(r.code,sa));assertThrows(GameException.class,()->games.settings(r.code,sb,DotsSettings.defaults()));}
    @Test void invalidRoomsNamesAndSettings(){assertThrows(GameException.class,()->games.join("bad","Name","sun"));assertThrows(GameException.class,()->games.create("<script>","sun",DotsSettings.defaults()));assertThrows(GameException.class,()->games.create("Name","sun",new DotsSettings(5,5,12)));}
    @Test void duplicateMovesAreIdempotentButChangedPayloadIsRejected(){start();var player=current();var move=move(0,0);games.move(r.code,player,move);games.move(r.code,player,move);assertEquals(1,r.match.board.moveCount());assertThrows(GameException.class,()->games.move(r.code,player,new Move(move.gameId(),move.orientation(),0,1,move.clientMoveId(),move.expectedVersion())));}
    @Test void wrongTurnStaleVersionAndOldMatchRejected(){start();var player=current();var other=player==sa?sb:sa;assertThrows(GameException.class,()->games.move(r.code,other,move(0,0)));var valid=move(0,0);assertThrows(GameException.class,()->games.move(r.code,player,new Move(valid.gameId(),valid.orientation(),0,0,valid.clientMoveId(),r.version-1)));assertThrows(GameException.class,()->games.move(r.code,player,new Move(UUID.randomUUID(),valid.orientation(),0,0,valid.clientMoveId(),r.version)));assertEquals(0,r.match.board.moveCount());}
    @Test void timeoutPassesTurnAndThreeOwnTimeoutsForfeit(){start();var first=current();for(int i=0;i<5;i++)scheduler.fire(clock);assertEquals(Status.COMPLETED,r.status);assertEquals("TIMEOUT_FORFEIT",r.match.reason);assertNotEquals(first.playerId(),r.match.winnerId);assertEquals(0,r.match.board.moveCount());verify(results).save(eq(r),any());}
    @Test void validMoveResetsOnlyThatPlayersConsecutiveTimeouts(){start();var first=current();scheduler.fire(clock);scheduler.fire(clock);assertEquals(first,current());games.move(r.code,first,move(0,0));assertEquals(0,r.match.consecutiveTimeouts[r.match.players.indexOf(first.playerId())]);}
    @Test void disconnectPausesAndReconnectRestoresRemainingTime(){start();var before=r.deadline;clock.advance(4000);games.disconnected(sb,"b");assertEquals(Status.PAUSED,r.status);assertNull(r.deadline);assertEquals(11000,r.remainingMillis);clock.advance(20000);games.connected(sb,"new-b");assertEquals(Status.IN_PROGRESS,r.status);assertEquals(before.plusSeconds(20),r.deadline);assertEquals(2,r.players.size());}
    @Test void onlyLastSocketDisconnectPauses(){start();games.connected(sb,"second-b");games.disconnected(sb,"b");assertEquals(Status.IN_PROGRESS,r.status);games.disconnected(sb,"second-b");assertEquals(Status.PAUSED,r.status);}
    @Test void expiredReconnectForfeitsToConnectedOpponent(){start();games.disconnected(sb,"b");clock.advance(61000);games.cleanup();assertEquals(Status.COMPLETED,r.status);assertEquals(sa.playerId(),r.match.winnerId);assertEquals("DISCONNECT_FORFEIT",r.match.reason);assertThrows(GameException.class,()->games.connected(sb,"late"));}
    @Test void bothDisconnectedRoomsAreAbandonedAndCleaned(){start();games.disconnected(sa,"a");games.disconnected(sb,"b");clock.advance(121000);games.cleanup();assertEquals(Status.ABANDONED,r.status);assertNull(r.match.winnerId);assertFalse(games.owns(r.code));}
    @Test void lobbyDepartureMigratesHostAndAllowsReplacement(){games.leave(r.code,sa);assertEquals(sb.playerId(),r.hostId);assertEquals(1,r.players.size());games.join(r.code,"Replacement","diya");assertEquals(2,r.players.size());}
    @Test void rematchNeedsBothVotesAndAlternatesStarter(){start();var starter=r.lastStarter;var old=r.match.id;games.resign(r.code,sa);assertEquals(sb.playerId(),r.match.winnerId);games.rematch(r.code,sa);assertEquals(Status.COMPLETED,r.status);games.rematch(r.code,sb);assertEquals(Status.STARTING,r.status);assertNotEquals(starter,r.lastStarter);assertNotEquals(old,r.match.id);assertEquals(0,r.match.board.moveCount());assertArrayEquals(new int[]{0,0},r.match.board.scores());}
    @Test void completedBoardPersistsOnceWithCorrectTotals(){start();for(int row=0;row<4;row++)for(int col=0;col<3;col++)games.move(r.code,current(),move(row,col));for(int row=0;row<3;row++)for(int col=0;col<4;col++)games.move(r.code,current(),new Move(r.match.id,Board.Orientation.VERTICAL,row,col,UUID.randomUUID(),r.version));assertEquals(Status.COMPLETED,r.status);assertEquals(24,r.match.board.moveCount());assertEquals(9,Arrays.stream(r.match.board.scores()).sum());assertTrue(r.match.saved);games.cleanup();verify(results,times(1)).save(eq(r),any());}
    @Test void staleTimerCannotChangeNewTurn(){start();var stale=scheduler.latest;games.move(r.code,current(),move(0,0));var version=r.version;stale.run();assertEquals(version,r.version);assertEquals(0,Arrays.stream(r.match.timeouts).sum());}
    @RepeatedTest(10) void simultaneousMovesAndTimeoutAreSerialized() throws Exception {
        start();var player=current();var move=move(0,0);var task=scheduler.latest;clock.advance(15000);
        var pool=Executors.newFixedThreadPool(3);var gate=new CountDownLatch(1);
        try{var futures=new ArrayList<Future<?>>();for(int i=0;i<2;i++)futures.add(pool.submit(()->{try{gate.await();games.move(r.code,player,move);}catch(GameException expected){}catch(InterruptedException e){throw new RuntimeException(e);}}));futures.add(pool.submit(()->{try{gate.await();task.run();}catch(InterruptedException e){throw new RuntimeException(e);}}));gate.countDown();for(var f:futures)f.get(5,TimeUnit.SECONDS);}finally{pool.shutdownNow();}
        assertEquals(0,r.match.board.moveCount());assertEquals(1,Arrays.stream(r.match.timeouts).sum());assertNotEquals(player,current());
    }
    @Test void concurrentDifferentMovesApplyOnlyOne() throws Exception {
        start();var player=current();var one=move(0,0);var two=move(0,1);var pool=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);
        try{var fs=List.of(one,two).stream().map(m->pool.submit(()->{try{gate.await();games.move(r.code,player,m);}catch(GameException expected){}catch(InterruptedException e){throw new RuntimeException(e);}})).toList();gate.countDown();for(var f:fs)f.get(5,TimeUnit.SECONDS);}finally{pool.shutdownNow();}assertEquals(1,r.match.board.moveCount());
    }
    @Test void resultsFailureBlocksResetAndRetries(){start();doThrow(new RuntimeException("database unavailable")).doNothing().when(results).save(eq(r),any());games.resign(r.code,sa);assertFalse(r.match.saved);games.cleanup();assertTrue(r.match.saved);games.returnToLobby(r.code,sa);assertNull(r.match);}
}
