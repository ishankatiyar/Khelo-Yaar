package com.kheloyaar.battle.uttt;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.game.GameScheduler;
import com.kheloyaar.battle.player.PlayerSessionService;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.room.RoomSupport;
import com.kheloyaar.battle.uttt.engine.UtttBoard;
import com.kheloyaar.battle.uttt.model.*;
import com.kheloyaar.battle.uttt.model.UtttRoom.*;
import com.kheloyaar.battle.uttt.service.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UtttServiceTest {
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
    private static final int[][] LINES={{0,1,2},{3,4,5},{6,7,8},{0,3,6},{1,4,7},{2,5,8},{0,4,8},{2,4,6}};
    TestClock clock;ManualScheduler scheduler;PlayerSessionService sessions;UtttResults results;UtttService games;
    UtttService.Registration a,b;Session sa,sb;UtttRoom r;
    @BeforeEach void setup(){
        clock=new TestClock();scheduler=new ManualScheduler();
        var config=new BattleProperties("http://localhost:3000",12,60,1800,120,500,20,1,4,8,5,"","");
        sessions=new PlayerSessionService(config,clock);results=mock(UtttResults.class);
        games=new UtttService(sessions,new RoomSupport(),scheduler,results,mock(SimpMessagingTemplate.class),config,clock,3);
        a=games.create("One","lotus",new UtttSettings(15));sa=sessions.authenticate("Bearer "+a.token());
        b=games.join(a.state().roomCode(),"Two","sun");sb=sessions.authenticate("Bearer "+b.token());r=games.room(sa.roomCode());
        games.connected(sa,"a");games.connected(sb,"b");games.ready(r.code,sb,true);
    }
    @AfterEach void shutdown(){scheduler.shutdown();}
    void start(){games.start(r.code,sa);assertEquals(Status.STARTING,r.status);scheduler.fire(clock);assertEquals(Status.IN_PROGRESS,r.status);}
    Session current(){return r.match.players.get(r.match.board.current()-1).equals(sa.playerId())?sa:sb;}
    Move move(int microBoard,int cell){return new Move(r.match.id,microBoard,cell,UUID.randomUUID(),r.version);}
    @Test void capacityHostAuthorizationAndReadiness(){assertEquals(Status.READY,r.status);assertThrows(GameException.class,()->games.join(r.code,"Third","diya"));assertThrows(GameException.class,()->games.start(r.code,sb));games.ready(r.code,sb,false);assertEquals(Status.WAITING_FOR_PLAYERS,r.status);assertThrows(GameException.class,()->games.start(r.code,sa));assertThrows(GameException.class,()->games.settings(r.code,sb,UtttSettings.defaults()));}
    @Test void invalidRoomsNamesAndSettings(){assertThrows(GameException.class,()->games.join("bad","Name","sun"));assertThrows(GameException.class,()->games.create("<script>","sun",UtttSettings.defaults()));assertThrows(GameException.class,()->games.create("Name","sun",new UtttSettings(12)));}
    @Test void duplicateMovesAreIdempotentButChangedPayloadIsRejected(){start();var player=current();var mv=move(4,4);games.move(r.code,player,mv);games.move(r.code,player,mv);assertEquals(1,r.match.board.moveCount());assertThrows(GameException.class,()->games.move(r.code,player,new Move(mv.gameId(),mv.microBoard(),5,mv.clientMoveId(),mv.expectedVersion())));}
    @Test void wrongTurnStaleVersionAndOldMatchRejected(){start();var player=current();var other=player==sa?sb:sa;assertThrows(GameException.class,()->games.move(r.code,other,move(4,4)));var valid=move(4,4);assertThrows(GameException.class,()->games.move(r.code,player,new Move(valid.gameId(),valid.microBoard(),valid.cell(),valid.clientMoveId(),r.version-1)));assertThrows(GameException.class,()->games.move(r.code,player,new Move(UUID.randomUUID(),valid.microBoard(),valid.cell(),valid.clientMoveId(),r.version)));assertEquals(0,r.match.board.moveCount());}
    @Test void timeoutPassesTurnAndThreeOwnTimeoutsForfeit(){start();var first=current();for(int i=0;i<5;i++)scheduler.fire(clock);assertEquals(Status.COMPLETED,r.status);assertEquals("TIMEOUT_FORFEIT",r.match.reason);assertNotEquals(first.playerId(),r.match.winnerId);assertEquals(0,r.match.board.moveCount());verify(results).save(eq(r),any());}
    @Test void validMoveResetsOnlyThatPlayersConsecutiveTimeouts(){start();var first=current();scheduler.fire(clock);scheduler.fire(clock);assertEquals(first,current());games.move(r.code,first,move(4,4));assertEquals(0,r.match.consecutiveTimeouts[r.match.players.indexOf(first.playerId())]);}
    @Test void disconnectPausesAndReconnectRestoresRemainingTime(){start();var before=r.deadline;clock.advance(4000);games.disconnected(sb,"b");assertEquals(Status.PAUSED,r.status);assertNull(r.deadline);assertEquals(11000,r.remainingMillis);clock.advance(20000);games.connected(sb,"new-b");assertEquals(Status.IN_PROGRESS,r.status);assertEquals(before.plusSeconds(20),r.deadline);assertEquals(2,r.players.size());}
    @Test void onlyLastSocketDisconnectPauses(){start();games.connected(sb,"second-b");games.disconnected(sb,"b");assertEquals(Status.IN_PROGRESS,r.status);games.disconnected(sb,"second-b");assertEquals(Status.PAUSED,r.status);}
    @Test void expiredReconnectForfeitsToConnectedOpponent(){start();games.disconnected(sb,"b");clock.advance(61000);games.cleanup();assertEquals(Status.COMPLETED,r.status);assertEquals(sa.playerId(),r.match.winnerId);assertEquals("DISCONNECT_FORFEIT",r.match.reason);assertThrows(GameException.class,()->games.connected(sb,"late"));}
    @Test void bothDisconnectedRoomsAreAbandonedAndCleaned(){start();games.disconnected(sa,"a");games.disconnected(sb,"b");clock.advance(121000);games.cleanup();assertEquals(Status.ABANDONED,r.status);assertNull(r.match.winnerId);assertFalse(games.owns(r.code));}
    @Test void lobbyDepartureMigratesHostAndAllowsReplacement(){games.leave(r.code,sa);assertEquals(sb.playerId(),r.hostId);assertEquals(1,r.players.size());games.join(r.code,"Replacement","diya");assertEquals(2,r.players.size());}
    @Test void rematchNeedsBothVotesAndAlternatesStarter(){start();var starter=r.lastStarter;var old=r.match.id;games.resign(r.code,sa);assertEquals(sb.playerId(),r.match.winnerId);games.rematch(r.code,sa);assertEquals(Status.COMPLETED,r.status);games.rematch(r.code,sb);assertEquals(Status.STARTING,r.status);assertNotEquals(starter,r.lastStarter);assertNotEquals(old,r.match.id);assertEquals(0,r.match.board.moveCount());}
    @Test void staleTimerCannotChangeNewTurn(){start();var stale=scheduler.latest;games.move(r.code,current(),move(4,4));var version=r.version;stale.run();assertEquals(version,r.version);assertEquals(0,Arrays.stream(r.match.timeouts).sum());}
    @Test void resultsFailureBlocksResetAndRetries(){start();doThrow(new RuntimeException("database unavailable")).doNothing().when(results).save(eq(r),any());games.resign(r.code,sa);assertFalse(r.match.saved);games.cleanup();assertTrue(r.match.saved);games.returnToLobby(r.code,sa);assertNull(r.match);}
    @RepeatedTest(10) void simultaneousMovesAndTimeoutAreSerialized() throws Exception {
        start();var player=current();var mv=move(4,4);var task=scheduler.latest;clock.advance(15000);
        var pool=Executors.newFixedThreadPool(3);var gate=new CountDownLatch(1);
        try{var futures=new ArrayList<Future<?>>();for(int i=0;i<2;i++)futures.add(pool.submit(()->{try{gate.await();games.move(r.code,player,mv);}catch(GameException expected){}catch(InterruptedException e){throw new RuntimeException(e);}}));futures.add(pool.submit(()->{try{gate.await();task.run();}catch(InterruptedException e){throw new RuntimeException(e);}}));gate.countDown();for(var f:futures)f.get(5,TimeUnit.SECONDS);}finally{pool.shutdownNow();}
        assertEquals(0,r.match.board.moveCount());assertEquals(1,Arrays.stream(r.match.timeouts).sum());assertNotEquals(player,current());
    }
    @Test void concurrentDifferentMovesApplyOnlyOne() throws Exception {
        start();var player=current();var one=move(4,0);var two=move(4,1);var pool=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);
        try{var fs=List.of(one,two).stream().map(m->pool.submit(()->{try{gate.await();games.move(r.code,player,m);}catch(GameException expected){}catch(InterruptedException e){throw new RuntimeException(e);}})).toList();gate.countDown();for(var f:fs)f.get(5,TimeUnit.SECONDS);}finally{pool.shutdownNow();}assertEquals(1,r.match.board.moveCount());
    }
    @Test void adminOperationsCancelCloseAndRemove(){
        start();games.move(r.code,current(),move(4,4));
        var cancelled=games.adminCancelMatch(r.code);assertTrue(cancelled.matchCancelled());assertEquals(Status.CANCELLED,r.status);
        games.returnToLobby(r.code,sa);
        games.ready(r.code,sb,true);
        start();
        var removed=games.adminRemove(r.code,sb.playerId());assertEquals(1,removed.affected().size());assertEquals(Status.COMPLETED,r.status);assertEquals(sa.playerId(),r.match.winnerId);
        var closed=games.adminClose(r.code);assertTrue(closed.resultsSaved());assertFalse(games.owns(r.code));
    }
    @Test void completeMatchViaForcedBoardRoutingCompletesAndPersistsOnce(){
        start();
        // Seat order is whoever the engine assigned as the starter; win boards 0, 1 and 2 (the top macro row) for
        // that seat, using the forced-board mechanic the same way a real client would.
        winMicroBoard(0,new int[]{0,3,6});
        int parkA=firstBoardWithFreeCell(withPatternCells(Set.of(0,1,2),1,new int[]{1,4,7}),1);
        games.move(r.code,current(),move(parkA,1));
        winMicroBoard(1,new int[]{1,4,7});
        int parkB=firstBoardWithFreeCell(withPatternCells(Set.of(0,1,2),2,new int[]{2,5,8}),2);
        games.move(r.code,current(),move(parkB,2));
        winMicroBoard(2,new int[]{2,5,8});
        assertEquals(Status.COMPLETED,r.status);
        assertArrayEquals(new int[]{0,1,2},r.match.board.winningLine());
        assertTrue(r.match.saved);
        games.cleanup();
        verify(results,times(1)).save(eq(r),any());
    }
    /** Wins micro board `board` for the current mover using `pattern` as the three cells, with the opponent making
     * harmless parking moves elsewhere in between (mirrors UtttBoardTest's engine-level helper, but through the
     * service so it also exercises validation, persistence and event emission). */
    private void winMicroBoard(int board,int[] pattern){
        var cells=new ArrayList<Integer>();for(int c:pattern)cells.add(c);
        cells.sort(Comparator.comparingInt(c->c==board?1:0));
        for (int i=0;i<cells.size();i++){
            int cell=cells.get(i);
            games.move(r.code,current(),move(board,cell));
            if (i<cells.size()-1) games.move(r.code,current(),move(cell,board));
        }
    }
    private Set<Integer> withPatternCells(Set<Integer> base,int board,int[] pattern){
        var result=new HashSet<>(base);for (int c:pattern) if (c!=board) result.add(c);return result;
    }
    private int firstBoardWithFreeCell(Set<Integer> excludedBoards,int cell){
        var status=r.match.board.microStatus();var cells=r.match.board.cells();
        for (int board=0;board<9;board++){
            if (excludedBoards.contains(board) || status[board]!=UtttBoard.OPEN || cells[board][cell]!=0) continue;
            return board;
        }
        throw new IllegalStateException("No board with cell "+cell+" free, excluding "+excludedBoards);
    }
}
