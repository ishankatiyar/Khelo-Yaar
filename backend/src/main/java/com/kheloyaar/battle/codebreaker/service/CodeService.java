package com.kheloyaar.battle.codebreaker.service;
import com.kheloyaar.battle.codebreaker.model.*;
import com.kheloyaar.battle.codebreaker.model.CodeRoom.*;
import com.kheloyaar.battle.codebreaker.dto.CodeView;
import com.kheloyaar.battle.codebreaker.engine.CodeEngine;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.game.GameScheduler;
import com.kheloyaar.battle.platform.PlatformHooks;
import com.kheloyaar.battle.player.*;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.room.RoomSupport;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class CodeService {
    public record Registration(String token,UUID playerId,Instant expiresAt,CodeView state){}
    public record Event(String type,String roomCode,UUID roomId,UUID gameId,UUID turnId,long version,Instant timestamp,CodeView state,Object data){}
    private final Map<String,CodeRoom> rooms=new ConcurrentHashMap<>();private final PlayerSessionService sessions;private final RoomSupport support;
    private final GameScheduler scheduler;private final CodeResults results;private final SimpMessagingTemplate messaging;private final BattleProperties config;private final Clock clock;private final int selectionSeconds;
    private final SecureRandom random=new SecureRandom();private PlatformHooks platform=PlatformHooks.NONE;
    @Autowired(required=false) public void platformHooks(PlatformHooks hooks){platform=hooks;}
    public CodeService(PlayerSessionService sessions,RoomSupport support,GameScheduler scheduler,CodeResults results,SimpMessagingTemplate messaging,BattleProperties config,Clock clock,@Value("${code-breaker.selection-seconds:60}")int selectionSeconds){
        if(selectionSeconds<5||selectionSeconds>300)throw new IllegalArgumentException("Code selection deadline must be 5–300 seconds");
        this.sessions=sessions;this.support=support;this.scheduler=scheduler;this.results=results;this.messaging=messaging;this.config=config;this.clock=clock;this.selectionSeconds=selectionSeconds;
    }
    private int grace(){return platform.reconnectSeconds(config.reconnectSeconds());}
    public boolean owns(String code){return rooms.containsKey(code);}
    public CodeRoom room(String code){if(code==null||!code.matches("[A-Z2-9]{6}"))throw GameException.bad("INVALID_ROOM_CODE","Enter the six-character invitation code.");var r=rooms.get(code);if(r==null)throw GameException.missing();return r;}
    private Player member(CodeRoom r,Session s){sessions.verify(s);r.access.requireMembership(s.playerId());var p=r.players.get(s.playerId());if(!r.code.equals(s.roomCode())||rooms.get(r.code)!=r||p==null||p.left)throw GameException.denied();return p;}
    public void authorize(Session s){var r=room(s.roomCode());synchronized(r){member(r,s);}}
    private void host(CodeRoom r,Session s){if(!member(r,s).id.equals(r.hostId))throw GameException.denied();}
    private void lobby(CodeRoom r){if(!r.inLobby())throw GameException.bad("GAME_IN_PROGRESS","Wait for the lobby or reconnect with your original player session.");}
    private void roster(CodeRoom r){if(r.inLobby())r.phase=r.players.size()==2?Phase.LOBBY:Phase.WAITING_FOR_PLAYERS;r.rematchVotes.retainAll(r.players.keySet());r.activity=clock.instant();}
    public Registration create(String name,String avatar,CodeSettings settings,UUID identity){
        if(settings==null)throw GameException.bad("INVALID_SETTINGS","Choose game settings.");RoomSupport.name(name);RoomSupport.avatar(avatar);platform.beforeCreate("CODE_BREAKER",identity,settings);
        var r=new CodeRoom(support.reserve(config.maxRooms()),settings,clock.instant());rooms.put(r.code,r);support.attach(r,()->roster(r),()->CodeView.of(r,null,clock.instant()));
        synchronized(r){try{var reg=register(r,name,avatar,identity,true);platform.roomCreated(r,r.players.get(reg.playerId()));return reg;}catch(RuntimeException e){rooms.remove(r.code);support.release(r.code);throw e;}}
    }
    public Registration join(String code,String name,String avatar,UUID identity){var r=room(code);synchronized(r){r.access.requireJoin(identity);lobby(r);if(r.players.size()>=2)throw GameException.bad("ROOM_FULL","Both vaults are occupied.");platform.beforeJoin("CODE_BREAKER",identity);var reg=register(r,name,avatar,identity,false);platform.playerJoined(r,r.players.get(reg.playerId()));return reg;}}
    private Registration register(CodeRoom r,String name,String avatar,UUID identity,boolean host){
        String clean=RoomSupport.name(name);RoomSupport.avatar(avatar);if(identity!=null&&r.players.values().stream().anyMatch(p->p.guestId.equals(identity)))throw GameException.bad("ALREADY_IN_ROOM","Reconnect using your original tab.");
        var p=new Player(UUID.randomUUID(),identity,clean,avatar,clock.instant());r.players.put(p.id,p);if(host){r.hostId=p.id;p.ready=true;}roster(r);var issued=sessions.issue(p.id,r.code);emit(r,"PLAYER_JOINED");return new Registration(issued.token(),p.id,issued.session().expiresAt(),CodeView.of(r,p.id,clock.instant()));
    }
    public CodeView snapshot(String code,Session s){var r=room(code);synchronized(r){member(r,s);return CodeView.of(r,s.playerId(),clock.instant());}}
    public CodeView settings(String code,Session s,CodeSettings settings){var r=room(code);synchronized(r){host(r,s);lobby(r);if(settings==null)throw GameException.bad("INVALID_SETTINGS","Choose game settings.");platform.beforeSettings("CODE_BREAKER",settings);r.settings=settings;r.players.values().forEach(p->p.ready=p.id.equals(r.hostId));r.activity=clock.instant();emit(r,"ROOM_UPDATED");return CodeView.of(r,s.playerId(),clock.instant());}}
    public void ready(String code,Session s,boolean ready){var r=room(code);synchronized(r){var p=member(r,s);lobby(r);p.ready=ready;r.activity=clock.instant();emit(r,"PLAYER_READY");}}
    public void start(String code,Session s){var r=room(code);synchronized(r){host(r,s);begin(r);}}
    private void begin(CodeRoom r){
        lobby(r);if(r.players.size()!=2||r.players.values().stream().anyMatch(p->!p.connected()||!p.ready||p.left))throw GameException.bad("NOT_READY","Both players must be connected and ready.");platform.beforeStart("CODE_BREAKER",r.players.values());
        var ids=List.copyOf(r.players.keySet());UUID starter=r.lastStarter!=null&&ids.contains(r.lastStarter)?ids.get(1-ids.indexOf(r.lastStarter)):ids.get(random.nextInt(2));r.lastStarter=starter;
        r.match=new Match(ids,starter,clock.instant(),grace());r.rematchVotes.clear();r.pauseEnds.clear();r.phase=Phase.SECRET_CODE_SELECTION;r.activity=clock.instant();
        platform.matchStarted(r,r.match.id,r.matchesStarted++>0);
        if(r.settings.selectionMode()==CodeSettings.Mode.RANDOM){generateMissing(r);countdown(r);}else{schedule(r,selectionSeconds*1000L,()->{generateMissing(r);countdown(r);});emit(r,"SECRET_CODE_SELECTION_STARTED");}
    }
    private void generateMissing(CodeRoom r){for(UUID id:r.match.players)if(!r.match.secrets.containsKey(id)){r.match.secrets.put(id,CodeEngine.randomCode(r.settings.codeLength(),random));r.match.generated.add(id);}}
    public void secret(String code,Session s,Submission request){var r=room(code);synchronized(r){var p=member(r,s);validateMatch(r,request);var m=r.match;if(retry(r,p.id,request,"secret")){ack(r,s,"SECRET_CODE_ACCEPTED",request.submissionId());return;}
        if(r.phase!=Phase.SECRET_CODE_SELECTION)throw GameException.bad("INVALID_STATE","Secret selection is closed.");
        if(r.deadline!=null&&!clock.instant().isBefore(r.deadline)){generateMissing(r);countdown(r);throw GameException.bad("SELECTION_EXPIRED","Selection time ended. A code was generated privately for you.");}
        if(m.secrets.containsKey(p.id))throw GameException.bad("CODE_LOCKED","Your code is already locked.");CodeEngine.validate(request.code(),r.settings.codeLength());m.secrets.put(p.id,request.code());m.accepted.put(p.id+":secret:"+request.submissionId(),request);
        r.activity=clock.instant();if(m.secrets.size()==2)countdown(r);else emit(r,"PLAYER_CODE_READY");ack(r,s,"SECRET_CODE_ACCEPTED",request.submissionId());
    }}
    private void countdown(CodeRoom r){r.phase=Phase.COUNTDOWN;schedule(r,3000,()->{r.phase=Phase.IN_PROGRESS;turn(r);emit(r,"TURN_STARTED");});emit(r,"COUNTDOWN_STARTED");}
    private void validateMatch(CodeRoom r,Submission s){if(s==null||s.gameId()==null||s.submissionId()==null)throw GameException.bad("INVALID_SUBMISSION","A match and submission ID are required.");if(r.match==null||!r.match.id.equals(s.gameId()))throw GameException.bad("STALE_GAME","This action belongs to a previous match.");}
    private boolean retry(CodeRoom r,UUID player,Submission request,String kind){var prior=r.match.accepted.get(player+":"+kind+":"+request.submissionId());if(prior==null)return false;if(!prior.equals(request))throw GameException.bad("IDEMPOTENCY_CONFLICT","That submission ID was already used.");return true;}
    public void guess(String code,Session s,Submission request){var r=room(code);synchronized(r){var p=member(r,s);validateMatch(r,request);if(retry(r,p.id,request,"guess")){ack(r,s,"GUESS_ACCEPTED",request.submissionId());return;}
        var m=r.match;if(r.phase!=Phase.IN_PROGRESS&&r.phase!=Phase.FINAL_GUESS)throw GameException.bad("INVALID_STATE","Wait for your next turn.");
        if(!p.id.equals(m.active))throw GameException.bad("NOT_YOUR_TURN","It is your opponent's turn.");
        if(!Objects.equals(request.turnId(),m.turnId)||request.expectedVersion()!=r.version)throw GameException.bad("STALE_TURN","The turn changed. Your state is being refreshed.");
        if(r.deadline!=null&&!clock.instant().isBefore(r.deadline)){timeout(r);throw GameException.bad("TURN_EXPIRED","Your turn timer expired.");}
        CodeEngine.validate(request.code(),r.settings.codeLength());var history=m.history.get(p.id);if(history.stream().anyMatch(g->request.code().equals(g.code())))throw GameException.bad("DUPLICATE_GUESS","You already tried that code. Try a new one.");
        var clue=CodeEngine.evaluateGuess(m.secrets.get(m.opponent(p.id)),request.code());history.add(new Guess(request.submissionId(),history.size()+1,request.code(),clue.exactMatches(),clue.misplacedMatches(),"ACCEPTED",clock.instant(),Math.max(0,Duration.between(m.openedAt,clock.instant()).toMillis())));
        m.accepted.put(p.id+":guess:"+request.submissionId(),request);m.timeouts.put(p.id,0);r.activity=clock.instant();advance(r,clue.cracked());ack(r,s,"GUESS_ACCEPTED",request.submissionId());
    }}
    private void turn(CodeRoom r){cancel(r);r.match.turnId=UUID.randomUUID();r.match.openedAt=clock.instant();if(r.settings.turnSeconds()>0)schedule(r,r.settings.turnSeconds()*1000L,()->timeout(r));}
    private void timeout(CodeRoom r){if(r.phase!=Phase.IN_PROGRESS&&r.phase!=Phase.FINAL_GUESS)return;var m=r.match;var h=m.history.get(m.active);h.add(new Guess(UUID.randomUUID(),h.size()+1,null,0,0,"TIMEOUT",clock.instant(),r.settings.turnSeconds()*1000L));int missed=m.timeouts.merge(m.active,1,Integer::sum);r.activity=clock.instant();if(missed>=3){finish(r,Phase.COMPLETED,m.opponent(m.active),"TIMEOUT_FORFEIT");return;}advance(r,false);}
    private void advance(CodeRoom r,boolean cracked){var m=r.match;
        if(r.phase==Phase.FINAL_GUESS){finish(r,Phase.COMPLETED,cracked?null:m.potentialWinner,cracked?"BOTH_CRACKED":"CODE_CRACKED");return;}
        if(cracked){if(m.active.equals(m.starter)){m.potentialWinner=m.active;m.active=m.opponent(m.active);r.phase=Phase.FINAL_GUESS;turn(r);emit(r,"FINAL_GUESS_STARTED");}else finish(r,Phase.COMPLETED,m.active,"CODE_CRACKED");return;}
        if(m.history.values().stream().allMatch(h->h.size()>=r.settings.maxTurns())){finish(r,Phase.COMPLETED,null,"TURN_LIMIT");return;}
        m.active=m.opponent(m.active);turn(r);emit(r,"TURN_STARTED");
    }
    private void finish(CodeRoom r,Phase phase,UUID winner,String reason){if(r.phase.terminal())return;cancel(r);r.pauseEnds.clear();r.phase=phase;r.match.winner=winner;r.match.reason=reason;r.match.completedAt=clock.instant();r.activity=clock.instant();persist(r);emit(r,"GAME_ENDED");platform.matchEnded(r,r.match.id,Set.of("BOTH_DISCONNECTED","ROOM_EXPIRED").contains(reason)?"ABANDONED":phase.name(),reason,r.match.startedAt);}
    private void persist(CodeRoom r){if(r.match==null||r.match.saved||!r.phase.terminal())return;try{r.match.saved=true;results.save(r);}catch(RuntimeException e){r.match.saved=false;org.slf4j.LoggerFactory.getLogger(getClass()).error("Code Breaker result persistence failed for match {}",r.match.id);}}
    private void reset(CodeRoom r){if(!r.phase.terminal())throw GameException.bad("INVALID_STATE","Finish the match first.");persist(r);if(!r.match.saved)throw GameException.bad("RESULTS_PENDING","Results are still being saved. Try again shortly.");cancel(r);r.match=null;r.pauseEnds.clear();r.rematchVotes.clear();r.players.values().removeIf(p->p.left);r.players.values().forEach(p->p.ready=p.id.equals(r.hostId));r.phase=Phase.WAITING_FOR_PLAYERS;roster(r);}
    public void returnToLobby(String code,Session s){var r=room(code);synchronized(r){host(r,s);reset(r);emit(r,"ROOM_UPDATED");}}
    public void rematch(String code,Session s){var r=room(code);synchronized(r){member(r,s);if(!r.phase.terminal())throw GameException.bad("INVALID_STATE","Finish the match first.");if(r.players.size()!=2||r.players.values().stream().anyMatch(p->!p.connected()||p.left))throw GameException.bad("NOT_READY","Both players must be connected.");r.rematchVotes.add(s.playerId());if(r.rematchVotes.size()==2){reset(r);r.players.values().forEach(p->p.ready=true);begin(r);}else emit(r,"REMATCH_REQUESTED");}}
    public void connected(Session s,String socket){var r=room(s.roomCode());synchronized(r){var p=member(r,s);checkPause(r);if(p.disconnectedAt!=null&&!p.connected()&&!clock.instant().isBefore(p.disconnectedAt.plusSeconds(grace())))throw GameException.bad("RECONNECT_EXPIRED","Your reconnect window ended.");if(p.sockets.size()>=3)throw GameException.bad("CONNECTION_LIMIT","Too many connected tabs.");platform.beforeConnect("CODE_BREAKER",p);boolean reconnect=p.everConnected&&!p.connected();
        if(r.phase==Phase.PAUSED&&r.pauseEnds.containsKey(p.id)){long spent=Math.max(0,Duration.between(p.disconnectedAt,clock.instant()).toMillis());r.match.pauseRemaining.compute(p.id,(id,left)->Math.max(0,left-spent));r.pauseEnds.remove(p.id);}
        p.sockets.add(socket);p.disconnectedAt=null;p.everConnected=true;if(r.hostId==null)r.hostId=p.id;r.activity=clock.instant();platform.playerConnected(r,p,reconnect);
        if(r.phase==Phase.PAUSED&&r.players.values().stream().allMatch(Player::connected)){r.phase=r.resumePhase;long paused=Duration.between(r.pausedAt,clock.instant()).toMillis();if(r.match.openedAt!=null)r.match.openedAt=r.match.openedAt.plusMillis(paused);if(r.remainingMillis>=0)schedule(r,r.remainingMillis,()->resumeDeadline(r));}
        emit(r,"PLAYER_RECONNECTED");
    }}
    private void resumeDeadline(CodeRoom r){if(r.phase==Phase.SECRET_CODE_SELECTION){generateMissing(r);countdown(r);}else if(r.phase==Phase.COUNTDOWN){r.phase=Phase.IN_PROGRESS;turn(r);emit(r,"TURN_STARTED");}else timeout(r);}
    public void disconnected(Session s,String socket){var r=rooms.get(s.roomCode());if(r==null)return;synchronized(r){var p=r.players.get(s.playerId());if(p==null||!p.sockets.remove(socket)||p.connected()||p.left)return;p.disconnectedAt=clock.instant();r.rematchVotes.remove(p.id);platform.playerDisconnected(r,p);
        if(!r.inLobby()&&!r.phase.terminal()){if(r.phase!=Phase.PAUSED){r.remainingMillis=r.deadline==null?-1:Math.max(0,Duration.between(clock.instant(),r.deadline).toMillis());r.resumePhase=r.phase;r.pausedAt=clock.instant();cancel(r);r.phase=Phase.PAUSED;}r.pauseEnds.put(p.id,clock.instant().plusMillis(r.match.pauseRemaining.get(p.id)));checkPause(r);}
        emit(r,"PLAYER_DISCONNECTED");
    }}
    private void checkPause(CodeRoom r){if(r.phase!=Phase.PAUSED)return;boolean expired=r.pauseEnds.values().stream().anyMatch(t->!clock.instant().isBefore(t));if(!expired)return;var connected=r.players.values().stream().filter(Player::connected).toList();finish(r,connected.isEmpty()?Phase.CANCELLED:Phase.COMPLETED,connected.size()==1?connected.getFirst().id:null,connected.isEmpty()?"BOTH_DISCONNECTED":"DISCONNECT_FORFEIT");}
    public void resign(String code,Session s){var r=room(code);synchronized(r){member(r,s);if(r.inLobby()||r.phase.terminal())throw GameException.bad("INVALID_STATE","No active match to resign.");finish(r,Phase.COMPLETED,r.match.opponent(s.playerId()),"RESIGNED");}}
    public void leave(String code,Session s){var r=room(code);synchronized(r){var p=member(r,s);if(!r.inLobby()&&!r.phase.terminal())finish(r,Phase.COMPLETED,r.match.opponent(p.id),"PLAYER_LEFT");depart(r,p);emit(r,"PLAYER_LEFT");}}
    private void depart(CodeRoom r,Player p){p.left=true;p.ready=false;p.sockets.clear();r.rematchVotes.remove(p.id);if(r.inLobby())r.players.remove(p.id);if(p.id.equals(r.hostId))r.hostId=r.players.values().stream().filter(other->!other.left).map(other->other.id).findFirst().orElse(null);roster(r);platform.playerLeft(r,p);}
    private void schedule(CodeRoom r,long ms,Runnable action){cancel(r);long generation=r.generation;r.deadline=clock.instant().plusMillis(ms);r.timer=scheduler.later(ms,()->{synchronized(r){if(r.generation!=generation||rooms.get(r.code)!=r)return;try{action.run();}catch(RuntimeException e){platform.scheduledStepFailed(r);if(r.match!=null&&!r.phase.terminal())finish(r,Phase.CANCELLED,null,"SERVER_ERROR");}}});}
    private void cancel(CodeRoom r){r.generation++;if(r.timer!=null)r.timer.cancel(false);r.timer=null;r.deadline=null;}
    private Event event(CodeRoom r,String type,UUID viewer,Object data){return new Event(type,r.code,r.access.roomId,r.currentMatchId(),r.match==null?null:r.match.turnId,r.version,clock.instant(),CodeView.of(r,viewer,clock.instant()),data);}
    private void emit(CodeRoom r,String type){r.version++;messaging.convertAndSend("/topic/rooms/"+r.code,event(r,type,null,null));for(var p:r.players.values())if(!p.left)messaging.convertAndSendToUser(p.id.toString(),"/queue/game-events",event(r,"PRIVATE_STATE",p.id,null));}
    private void ack(CodeRoom r,Session s,String type,UUID submission){messaging.convertAndSendToUser(s.getName(),"/queue/game-events",event(r,type,s.playerId(),Map.of("submissionId",submission)));}
    public Object rejection(Session s,Exception error){var data=Map.of("code",error instanceof GameException g?g.code:"INVALID_COMMAND","message",error instanceof GameException?error.getMessage():"The action could not be processed.");var r=room(s.roomCode());synchronized(r){member(r,s);return event(r,"GUESS_REJECTED",s.playerId(),data);}}
    @Scheduled(fixedDelay=1000) public void cleanup(){for(var r:rooms.values())synchronized(r){checkPause(r);if(r.phase.terminal())persist(r);var now=clock.instant();if(r.inLobby())for(var p:new ArrayList<>(r.players.values()))if(!p.connected()&&p.disconnectedAt!=null&&!now.isBefore(p.disconnectedAt.plusSeconds(grace()))){depart(r,p);emit(r,"PLAYER_LEFT");}
        boolean empty=r.players.values().stream().noneMatch(Player::connected)&&now.isAfter(r.activity.plusSeconds(platform.emptyRoomSeconds(config.emptyRoomSeconds())));
        boolean idle=now.isAfter(r.activity.plusSeconds(platform.roomIdleSeconds(config.roomIdleSeconds())));
        if(empty||idle){if(r.match!=null&&!r.phase.terminal())finish(r,Phase.CANCELLED,null,"ROOM_EXPIRED");if(r.match==null||r.match.saved){cancel(r);emit(r,"ROOM_EXPIRED");rooms.remove(r.code);sessions.removeRoom(r.code);support.release(r.code);platform.roomClosed(r,empty?"EMPTY":"IDLE");}}
    }}
    public record AdminOutcome(List<Player> affected,boolean matchCancelled,boolean resultsSaved){}
    public AdminOutcome adminCancelMatch(String code){var r=room(code);synchronized(r){if(r.match==null||r.inLobby()||r.phase.terminal())throw GameException.bad("NO_ACTIVE_MATCH","No active match.");finish(r,Phase.CANCELLED,null,"ADMIN_CANCELLED");return new AdminOutcome(List.of(),true,r.match.saved);}}
    public AdminOutcome adminRemove(String code,UUID id){var r=room(code);synchronized(r){var p=r.players.get(id);if(p==null||p.left)throw GameException.missing();r.access.remove(id,p.guestId);if(!r.inLobby()&&!r.phase.terminal())finish(r,Phase.COMPLETED,r.match.opponent(id),"ADMIN_REMOVED");depart(r,p);emit(r,"PLAYER_LEFT");return new AdminOutcome(List.of(p),false,r.match==null||r.match.saved);}}
    public AdminOutcome adminClose(String code){var r=room(code);synchronized(r){boolean cancelled=r.match!=null&&!r.inLobby()&&!r.phase.terminal();if(cancelled)finish(r,Phase.CANCELLED,null,"ADMIN_CANCELLED");if(r.match!=null&&!r.match.saved){persist(r);if(!r.match.saved)throw GameException.bad("RESULTS_PENDING","Results are still saving.");}var members=List.copyOf(r.players.values());for(var p:members){r.access.remove(p.id,p.guestId);p.left=true;p.sockets.clear();}cancel(r);rooms.remove(code);support.release(code);sessions.removeRoom(code);platform.roomClosed(r,"ADMIN_CLOSED");return new AdminOutcome(members,cancelled,true);}}
}
