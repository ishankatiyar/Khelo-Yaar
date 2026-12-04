package com.kheloyaar.battle.uttt.service;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.uttt.dto.UtttView;
import com.kheloyaar.battle.uttt.engine.UtttBoard;
import com.kheloyaar.battle.uttt.model.*;
import com.kheloyaar.battle.uttt.model.UtttRoom.*;
import com.kheloyaar.battle.game.GameScheduler;
import com.kheloyaar.battle.player.*;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.room.RoomSupport;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class UtttService {
    public record Registration(String token,UUID playerId,Instant expiresAt,UtttView state) {}
    public record Event(String type,String roomCode,UUID gameId,long version,Instant timestamp,UtttView state,Object data) {}
    private final Map<String,UtttRoom> rooms=new ConcurrentHashMap<>();
    private final PlayerSessionService sessions;
    private final RoomSupport support;
    private final GameScheduler scheduler;
    private final UtttResults results;
    private final SimpMessagingTemplate messaging;
    private final BattleProperties config;
    private final Clock clock;
    private final int timeoutLimit;
    private final SecureRandom random=new SecureRandom();
    private com.kheloyaar.battle.platform.PlatformHooks platform=com.kheloyaar.battle.platform.PlatformHooks.NONE;
    /** Optional so the engine stays constructible without the platform (unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void platformHooks(com.kheloyaar.battle.platform.PlatformHooks hooks){if(hooks!=null)platform=hooks;}
    private int grace(){return platform.reconnectSeconds(config.reconnectSeconds());}

    public UtttService(PlayerSessionService sessions,RoomSupport support,GameScheduler scheduler,UtttResults results,
            SimpMessagingTemplate messaging,BattleProperties config,Clock clock,@Value("${uttt.timeout-limit:3}") int timeoutLimit) {
        if(timeoutLimit<1||timeoutLimit>10)throw new IllegalArgumentException("uttt.timeout-limit must be 1–10");
        this.sessions=sessions;this.support=support;this.scheduler=scheduler;this.results=results;
        this.messaging=messaging;this.config=config;this.clock=clock;this.timeoutLimit=timeoutLimit;
    }
    public boolean owns(String code) {return rooms.containsKey(code);}
    public UtttRoom room(String code) {
        if(code==null||!code.matches("[A-Z2-9]{6}"))throw GameException.bad("INVALID_ROOM_CODE","Enter the six-character invitation code.");
        var r=rooms.get(code);if(r==null)throw GameException.missing();return r;
    }
    private UtttView view(UtttRoom r) {return UtttView.of(r,clock.instant(),grace());}
    private Player member(UtttRoom r,Session s) {
        sessions.verify(s);r.access.requireMembership(s.playerId());var p=r.players.get(s.playerId());
        if(!r.code.equals(s.roomCode())||rooms.get(r.code)!=r||p==null||p.left)throw GameException.denied();return p;
    }
    public void authorize(Session s) {var r=room(s.roomCode());synchronized(r){member(r,s);}}
    private void host(UtttRoom r,Session s) {if(!member(r,s).id.equals(r.hostId))throw GameException.denied();}
    private void lobby(UtttRoom r) {if(!r.status.lobby())throw GameException.bad("GAME_IN_PROGRESS","This match has already started. Use your original tab to reconnect.");}
    public Registration create(String name,String avatar,UtttSettings settings) {
        return create(name,avatar,settings,null);
    }
    public Registration create(String name,String avatar,UtttSettings settings,UUID guestId) {
        if(settings==null)throw GameException.bad("INVALID_SETTINGS","Choose game settings.");
        settings.validate();RoomSupport.name(name);RoomSupport.avatar(avatar);
        platform.beforeCreate("ULTIMATE_TIC_TAC_TOE",guestId,settings);
        var r=new UtttRoom(support.reserve(config.maxRooms()),settings,clock.instant());rooms.put(r.code,r);
        support.attach(r,()->{updateReady(r);r.activity=clock.instant();r.rematchVotes.retainAll(r.players.keySet());},()->view(r));
        synchronized(r){try{var reg=register(r,name,avatar,true,guestId);platform.roomCreated(r,r.players.get(reg.playerId()));return reg;}catch(RuntimeException e){rooms.remove(r.code);support.release(r.code);throw e;}}
    }
    public Registration join(String code,String name,String avatar) {
        return join(code,name,avatar,null);
    }
    public Registration join(String code,String name,String avatar,UUID guestId) {
        var r=room(code);synchronized(r){r.access.requireJoin(guestId);lobby(r);if(r.players.size()>=2)throw GameException.bad("ROOM_FULL","Both seats are taken. Ask your friend for another room.");
            platform.beforeJoin("ULTIMATE_TIC_TAC_TOE",guestId);var reg=register(r,name,avatar,false,guestId);platform.playerJoined(r,r.players.get(reg.playerId()));return reg;}
    }
    private Registration register(UtttRoom r,String name,String avatar,boolean host,UUID guestId) {
        if(guestId!=null&&r.players.values().stream().anyMatch(p->p.guestId.equals(guestId)))throw new com.kheloyaar.battle.common.GameException(org.springframework.http.HttpStatus.CONFLICT,"ALREADY_IN_ROOM","You already have a seat in this room. Reconnect from your original tab.");
        String clean=RoomSupport.name(name);RoomSupport.avatar(avatar);
        var p=new Player(UUID.randomUUID(),guestId,clean,avatar,clock.instant());r.players.put(p.id,p);
        if(host){r.hostId=p.id;p.ready=true;}
        var issued=sessions.issue(p.id,r.code);r.activity=clock.instant();emit(r,"PLAYER_JOINED",null);
        return new Registration(issued.token(),p.id,issued.session().expiresAt(),view(r));
    }
    public UtttView snapshot(String code,Session s) {var r=room(code);synchronized(r){member(r,s);return view(r);}}
    public UtttView game(UUID gameId,Session s) {
        var r=room(s.roomCode());synchronized(r){member(r,s);if(r.match==null||!r.match.id.equals(gameId))throw GameException.missing();return view(r);}
    }
    public UtttView settings(String code,Session s,UtttSettings settings) {
        if(settings==null)throw GameException.bad("INVALID_SETTINGS","Choose game settings.");settings.validate();platform.beforeSettings("ULTIMATE_TIC_TAC_TOE",settings);
        var r=room(code);synchronized(r){host(r,s);lobby(r);r.settings=settings;r.players.values().forEach(p->p.ready=p.id.equals(r.hostId));updateReady(r);r.activity=clock.instant();emit(r,"ROOM_UPDATED",null);return view(r);}
    }
    private void updateReady(UtttRoom r) {
        if(r.status.lobby())r.transition(r.players.size()==2&&r.players.values().stream().allMatch(p->p.connected()&&p.ready)?Status.READY:Status.WAITING_FOR_PLAYERS);
    }
    public void ready(String code,Session s,boolean ready) {var r=room(code);synchronized(r){lobby(r);member(r,s).ready=ready;r.activity=clock.instant();updateReady(r);emit(r,"PLAYER_READY",null);}}
    public void start(String code,Session s) {var r=room(code);synchronized(r){host(r,s);begin(r,"GAME_STARTED");}}
    private void begin(UtttRoom r,String event) {
        updateReady(r);if(r.status!=Status.READY)throw GameException.bad("NOT_READY","Both players must be connected and ready.");
        platform.beforeStart("ULTIMATE_TIC_TAC_TOE",r.players.values());
        var ids=List.copyOf(r.players.keySet());int starter=r.lastStarter!=null&&ids.contains(r.lastStarter)?2-ids.indexOf(r.lastStarter):random.nextInt(2)+1;
        r.lastStarter=ids.get(starter-1);r.match=new Match(ids,new UtttBoard(starter),clock.instant());
        r.rematchVotes.clear();r.transition(Status.STARTING);r.activity=clock.instant();
        schedule(r,config.startSeconds()*1000L,()->{r.transition(Status.IN_PROGRESS);startTurn(r);emit(r,"TURN_CHANGED",null);});emit(r,event,null);
        platform.matchStarted(r,r.match.id,r.matchesStarted++>0);
    }
    public void move(String code,Session s,Move move) {
        var r=room(code);synchronized(r){var p=member(r,s);var m=r.match;
            if(move==null||move.gameId()==null||move.clientMoveId()==null)throw GameException.bad("INVALID_MOVE","Choose an open cell in the highlighted board.");
            if(m==null||!m.id.equals(move.gameId()))throw GameException.bad("STALE_GAME","This move belongs to another match.");
            var key=p.id+":"+move.clientMoveId();var prior=m.accepted.get(key);
            if(prior!=null){if(!prior.move().equals(move))throw GameException.bad("IDEMPOTENCY_CONFLICT","This move ID was already used for a different request.");ack(r,s,"MOVE_ACCEPTED",Map.of("clientMoveId",move.clientMoveId()));return;}
            if(r.status!=Status.IN_PROGRESS)throw GameException.bad("INVALID_STATE","Wait until the match is active.");
            if(!m.players.get(m.board.current()-1).equals(p.id))throw GameException.bad("NOT_YOUR_TURN","It is your friend's turn.");
            if(move.expectedVersion()!=r.version)throw GameException.bad("STALE_VERSION","The board changed. Your view is being refreshed.");
            if(r.deadline!=null&&!clock.instant().isBefore(r.deadline)){expireTurn(r);throw GameException.bad("TURN_EXPIRED","Your turn timer expired.");}
            int seat=m.players.indexOf(p.id)+1;UtttBoard.Outcome outcome;
            try{outcome=m.board.move(seat,move.microBoard(),move.cell());}
            catch(IllegalArgumentException|IllegalStateException e){throw GameException.bad("ILLEGAL_MOVE",e.getMessage());}
            m.accepted.put(key,new Accepted(p.id,move));m.consecutiveTimeouts[seat-1]=0;
            m.lastMove=new LastMove(p.id,move.microBoard(),move.cell(),move.clientMoveId(),outcome.microResult(),outcome.macroWinner()!=0);r.activity=clock.instant();
            if(outcome.completed()){int winner=outcome.macroWinner();finish(r,Status.COMPLETED,winner==0?null:m.players.get(winner-1),"BOARD_COMPLETED");}
            else {startTurn(r);emit(r,"MOVE_ACCEPTED",Map.of("microBoardWon",outcome.microResult()==1,"microBoardDrawn",outcome.microResult()==2));}
            ack(r,s,"MOVE_ACCEPTED",Map.of("clientMoveId",move.clientMoveId()));
        }
    }
    private void startTurn(UtttRoom r) {
        cancel(r);if(r.settings.turnSeconds()>0)schedule(r,r.settings.turnSeconds()*1000L,()->expireTurn(r));
    }
    private void expireTurn(UtttRoom r) {
        if(r.status!=Status.IN_PROGRESS)return;
        int seat=r.match.board.current()-1;r.match.timeouts[seat]++;r.match.consecutiveTimeouts[seat]++;r.match.lastMove=null;
        if(r.match.consecutiveTimeouts[seat]>=timeoutLimit){finish(r,Status.COMPLETED,r.match.players.get(1-seat),"TIMEOUT_FORFEIT");return;}
        r.match.board.passTurn();r.activity=clock.instant();startTurn(r);emit(r,"TURN_EXPIRED",Map.of("playerId",r.match.players.get(seat)));
    }
    public void connected(Session s,String socketId) {
        var r=room(s.roomCode());synchronized(r){var p=member(r,s);
            if(!p.connected()&&p.disconnectedAt!=null&&!clock.instant().isBefore(p.disconnectedAt.plusSeconds(grace())))throw GameException.bad("RECONNECT_EXPIRED","Your reconnect grace period ended.");
            if(p.sockets.size()>=3)throw GameException.bad("CONNECTION_LIMIT","This player already has three connections.");
            platform.beforeConnect("ULTIMATE_TIC_TAC_TOE",p);boolean reconnect=p.everConnected&&!p.connected();
            p.sockets.add(socketId);p.disconnectedAt=null;p.everConnected=true;r.activity=clock.instant();platform.playerConnected(r,p,reconnect);
            if(r.hostId==null)r.hostId=p.id;
            updateReady(r);
            if(r.status==Status.PAUSED&&r.players.values().stream().allMatch(Player::connected)){
                r.transition(r.resumeStatus);
                if(r.status==Status.STARTING)schedule(r,r.remainingMillis,()->{r.transition(Status.IN_PROGRESS);startTurn(r);emit(r,"TURN_CHANGED",null);});
                else if(r.settings.turnSeconds()>0)schedule(r,r.remainingMillis,()->expireTurn(r));
                emit(r,"GAME_RESUMED",null);
            } else emit(r,"PLAYER_RECONNECTED",null);
        }
    }
    public void disconnected(Session s,String socketId) {
        var r=rooms.get(s.roomCode());if(r==null)return;
        synchronized(r){var p=r.players.get(s.playerId());if(p==null||!p.sockets.remove(socketId)||p.connected()||p.left)return;
            p.disconnectedAt=clock.instant();r.activity=clock.instant();r.rematchVotes.remove(p.id);platform.playerDisconnected(r,p);
            if(r.status==Status.STARTING||r.status==Status.IN_PROGRESS){
                r.remainingMillis=r.deadline==null?0:Math.max(0,Duration.between(clock.instant(),r.deadline).toMillis());
                r.resumeStatus=r.status;cancel(r);r.transition(Status.PAUSED);emit(r,"GAME_PAUSED",null);
            }else{updateReady(r);emit(r,"PLAYER_DISCONNECTED",null);}
        }
    }
    public void resign(String code,Session s) {
        var r=room(code);synchronized(r){member(r,s);if(r.status.lobby()||r.status.terminal())throw GameException.bad("INVALID_STATE","There is no active match to resign.");
            finish(r,Status.COMPLETED,r.match.players.stream().filter(id->!id.equals(s.playerId())).findFirst().orElseThrow(),"RESIGNED");}
    }
    public void leave(String code,Session s) {
        var r=room(code);synchronized(r){var p=member(r,s);
            if(!r.status.lobby()&&!r.status.terminal())finish(r,Status.COMPLETED,r.match.players.stream().filter(id->!id.equals(p.id)).findFirst().orElse(null),"PLAYER_LEFT");
            depart(r,p);emit(r,"PLAYER_LEFT",null);}
    }
    private void depart(UtttRoom r,Player p) {
        p.left=true;p.ready=false;p.sockets.clear();r.rematchVotes.remove(p.id);
        if(r.status.lobby())r.players.remove(p.id);
        if(p.id.equals(r.hostId))r.hostId=r.players.values().stream().filter(Player::connected).map(other->other.id).findFirst().orElse(null);
        updateReady(r);r.activity=clock.instant();platform.playerLeft(r,p);
    }
    private void finish(UtttRoom r,Status status,UUID winner,String reason) {
        cancel(r);r.transition(status);r.match.winnerId=winner;r.match.reason=reason;r.match.completedAt=clock.instant();r.activity=clock.instant();
        persist(r);emit(r,"GAME_COMPLETED",null);platform.matchEnded(r,r.match.id,status.name(),reason,r.match.startedAt);
    }
    private void persist(UtttRoom r) {
        if(r.match==null||r.match.saved||!r.status.terminal())return;
        try{r.match.saved=true;results.save(r,view(r));}
        catch(RuntimeException e){r.match.saved=false;org.slf4j.LoggerFactory.getLogger(getClass()).error("Ultimate Tic-Tac-Toe result persistence failed for {}",r.match.id,e);}
    }
    private void reset(UtttRoom r) {
        if(!r.status.terminal())throw GameException.bad("INVALID_STATE","Finish the match first.");persist(r);
        if(r.match!=null&&!r.match.saved)throw GameException.bad("RESULTS_PENDING","Results are still being saved. Try again shortly.");
        cancel(r);r.players.values().removeIf(p->p.left);r.match=null;r.rematchVotes.clear();r.players.values().forEach(p->p.ready=p.id.equals(r.hostId));
        r.transition(Status.WAITING_FOR_PLAYERS);updateReady(r);r.activity=clock.instant();
    }
    public void returnToLobby(String code,Session s) {var r=room(code);synchronized(r){host(r,s);reset(r);emit(r,"ROOM_UPDATED",null);}}
    public void rematch(String code,Session s) {
        var r=room(code);synchronized(r){member(r,s);if(!r.status.terminal())throw GameException.bad("INVALID_STATE","Finish the match first.");
            if(r.players.size()!=2||r.players.values().stream().anyMatch(p->!p.connected()))throw GameException.bad("NOT_READY","Both players must be connected for a rematch.");
            r.rematchVotes.add(s.playerId());r.activity=clock.instant();
            if(r.rematchVotes.size()==2){reset(r);r.players.values().forEach(p->p.ready=true);updateReady(r);begin(r,"REMATCH_STARTED");}
            else emit(r,"REMATCH_REQUESTED",null);
        }
    }
    private void schedule(UtttRoom r,long milliseconds,Runnable action) {
        cancel(r);long generation=r.generation;r.deadline=clock.instant().plusMillis(milliseconds);
        r.timer=scheduler.later(milliseconds,()->{synchronized(r){
            if(r.generation!=generation || rooms.get(r.code)!=r)return;
            org.slf4j.MDC.put("roomCode",r.code);org.slf4j.MDC.put("gameType","ULTIMATE_TIC_TAC_TOE");
            try{action.run();}catch(RuntimeException e){org.slf4j.LoggerFactory.getLogger(getClass()).error("Ultimate Tic-Tac-Toe scheduled step failed in {}",r.code,e);platform.scheduledStepFailed(r);if(!r.status.terminal())finish(r,Status.CANCELLED,null,"SERVER_ERROR");}
            finally{org.slf4j.MDC.remove("roomCode");org.slf4j.MDC.remove("gameType");}
        }});
    }
    private void cancel(UtttRoom r) {r.generation++;if(r.timer!=null)r.timer.cancel(false);r.timer=null;r.deadline=null;}
    private void emit(UtttRoom r,String type,Object data) {
        r.version++;messaging.convertAndSend("/topic/rooms/"+r.code,new Event(type,r.code,r.match==null?null:r.match.id,r.version,clock.instant(),view(r),data));
    }
    private void ack(UtttRoom r,Session s,String type,Object data) {
        messaging.convertAndSendToUser(s.getName(),"/queue/game-events",new Event(type,r.code,r.match==null?null:r.match.id,r.version,clock.instant(),view(r),data));
    }
    public Event rejection(Session s,Exception error) {
        UtttView state=null;
        try{state=snapshot(s.roomCode(),s);}catch(GameException ignored){}
        return new Event("MOVE_REJECTED",s.roomCode(),state==null?null:state.gameId(),state==null?0:state.version(),clock.instant(),state,
                Map.of("code",error instanceof GameException g?g.code:"INVALID_COMMAND","message",error instanceof GameException?error.getMessage():"The command could not be processed."));
    }
    @Scheduled(fixedDelay=1000)
    public void cleanup() {
        var now=clock.instant();
        for(var r:rooms.values())synchronized(r){
            var connected=r.players.values().stream().filter(Player::connected).toList();
            if(!r.status.terminal()&&!r.status.lobby()&&connected.size()==1){
                boolean expired=r.players.values().stream().anyMatch(p->!p.connected()&&p.disconnectedAt!=null&&!now.isBefore(p.disconnectedAt.plusSeconds(grace())));
                if(expired){finish(r,Status.COMPLETED,connected.getFirst().id,"DISCONNECT_FORFEIT");for(var p:r.players.values())if(!p.connected())depart(r,p);}
            }
            if(r.status.lobby()||r.status.terminal())for(var p:new ArrayList<>(r.players.values())){
                if(!p.left&&!p.connected()&&p.disconnectedAt!=null&&!now.isBefore(p.disconnectedAt.plusSeconds(grace()))){depart(r,p);emit(r,"PLAYER_LEFT",null);}
            }
            if(r.status.terminal()&&r.match!=null&&!r.match.saved){persist(r);if(r.match.saved)emit(r,"ROOM_UPDATED",null);}
            boolean empty=connected.isEmpty()&&!now.isBefore(r.activity.plusSeconds(platform.emptyRoomSeconds(config.emptyRoomSeconds())));
            boolean idle=(r.status.lobby()||r.status.terminal())&&!now.isBefore(r.activity.plusSeconds(platform.roomIdleSeconds(config.roomIdleSeconds())));
            if(empty||idle){
                if(r.match!=null&&!r.status.terminal())finish(r,Status.ABANDONED,null,"ROOM_EXPIRED");
                if(r.match==null||r.match.saved){cancel(r);emit(r,"ROOM_EXPIRED",null);rooms.remove(r.code,r);sessions.removeRoom(r.code);support.release(r.code);platform.roomClosed(r,empty?"EMPTY":"IDLE");}
            }
        }
    }

    // ------------------------------------------------------------------ administration
    public record AdminOutcome(List<Player> affected,boolean matchCancelled,boolean resultsSaved) {}
    /** Cancels a running match without a winner; both players stay in the room and may return to the lobby. */
    public AdminOutcome adminCancelMatch(String code) {
        var r=room(code);synchronized(r){
            if(r.match==null||r.status.lobby()||r.status.terminal())throw new GameException(org.springframework.http.HttpStatus.CONFLICT,"NO_ACTIVE_MATCH","This room has no match in progress.");
            finish(r,Status.CANCELLED,null,"ADMIN_CANCELLED");return new AdminOutcome(List.of(),true,r.match.saved);
        }
    }
    /** Closes the room, cancelling any running match and revoking both players' room credentials. */
    public AdminOutcome adminClose(String code) {
        var r=room(code);synchronized(r){
            boolean cancelled=false;
            if(r.match!=null&&!r.status.lobby()&&!r.status.terminal()){finish(r,Status.CANCELLED,null,"ROOM_CLOSED");cancelled=true;}
            if(r.match!=null&&!r.match.saved)persist(r);
            cancel(r);var members=r.players.values().stream().filter(p->!p.left).toList();
            for(var p:members){r.access.remove(p.id,p.guestId);p.sockets.clear();p.left=true;}
            emit(r,"ROOM_EXPIRED",null);rooms.remove(r.code,r);sessions.removeRoom(r.code);support.release(r.code);platform.roomClosed(r,"ADMIN_CLOSED");
            return new AdminOutcome(members,cancelled,r.match==null||r.match.saved);
        }
    }
    /** Removes one player. Mid-match this is a forfeit to the opponent, the same rule as a player leaving. */
    public AdminOutcome adminRemove(String code,UUID playerId) {
        var r=room(code);synchronized(r){
            var p=r.players.get(playerId);
            if(p==null||p.left)throw new GameException(org.springframework.http.HttpStatus.NOT_FOUND,"PLAYER_NOT_FOUND","That player is no longer in this room.");
            r.access.remove(p.id,p.guestId);
            if(!r.status.lobby()&&!r.status.terminal())finish(r,Status.COMPLETED,r.match.players.stream().filter(id->!id.equals(p.id)).findFirst().orElse(null),"ADMIN_REMOVED");
            depart(r,p);emit(r,"PLAYER_LEFT",null);
            return new AdminOutcome(List.of(p),false,r.match==null||r.match.saved);
        }
    }
}
