package com.kheloyaar.battle.game;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.player.*;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.question.*;
import com.kheloyaar.battle.room.*;
import com.kheloyaar.battle.websocket.GameEventPublisher;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class GameService {
    public record Registration(String token,UUID playerId,Instant expiresAt,GameView state) {}
    public record Reconnect(GameView state,UUID selectedOptionId,boolean submitted) {}
    public record Answer(UUID gameId,UUID questionId,UUID optionId,UUID submissionId) {}
    private final GameStateStore store;
    private final PlayerSessionService sessions;
    private final QuestionService questions;
    private final GameScheduler scheduler;
    private final GameEventPublisher events;
    private final ResultService results;
    private final BattleProperties properties;
    private final Clock clock;
    private final RoomSupport roomSupport;
    private final SecureRandom random=new SecureRandom();
    private com.kheloyaar.battle.platform.PlatformHooks platform=com.kheloyaar.battle.platform.PlatformHooks.NONE;
    /** Optional so the engine stays constructible without the platform (unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void platformHooks(com.kheloyaar.battle.platform.PlatformHooks hooks){if(hooks!=null)platform=hooks;}
    private int reconnectSeconds(){return platform.reconnectSeconds(properties.reconnectSeconds());}
    public GameService(GameStateStore store,PlayerSessionService sessions,QuestionService questions,GameScheduler scheduler,
            GameEventPublisher events,ResultService results,BattleProperties properties,Clock clock,RoomSupport roomSupport) {
        this.store=store;this.sessions=sessions;this.questions=questions;this.scheduler=scheduler;this.events=events;this.results=results;this.properties=properties;this.clock=clock;
        this.roomSupport=roomSupport;
    }
    public synchronized Registration create(String name,String avatar,RoomSettings settings) {
        return create(name,avatar,settings,null);
    }
    public Registration create(String name,String avatar,RoomSettings settings,QuizQuestionProvider provider) {
        return create(name,avatar,settings,provider,null);
    }
    public Registration create(String name,String avatar,RoomSettings settings,QuizQuestionProvider provider,UUID guestId) {
        validateSettings(settings,provider);
        platform.beforeCreate(provider==null?"BHAJAN_BATTLE":provider.gameType(),guestId,provider==null?settings:provider.settings());
        if(provider==null)questions.select(settings);
        if(store.rooms().size()>=properties.maxRooms())throw new GameException(HttpStatus.SERVICE_UNAVAILABLE,"ROOM_LIMIT","The arcade is full. Please try again shortly.");
        Room r=new Room(roomSupport.reserve(properties.maxRooms()),settings,clock.instant());r.provider=provider;store.add(r);
        roomSupport.attach(r,()->{r.lastActivity=clock.instant();r.currentAttempts.keySet().retainAll(r.players.keySet());},()->r.provider==null?GameView.of(r,clock.instant()):r.provider.view(r,clock.instant()));
        synchronized(r) {
            try {var reg=register(r,name,avatar,true,guestId);platform.roomCreated(r,r.players.get(reg.playerId()));return reg;}catch(RuntimeException e){store.remove(r);roomSupport.release(r.code);throw e;}
        }
    }
    public Registration join(String code,String name,String avatar) {
        return join(code,name,avatar,null);
    }
    public Registration join(String code,String name,String avatar,UUID guestId) {
        var r=room(code); synchronized(r) {
            r.access.requireJoin(guestId);
            if(r.state!=GameState.WAITING_FOR_PLAYERS)throw GameException.bad("GAME_IN_PROGRESS","This game has already started. Reconnect with your original player session or wait for the next game.");
            if(r.players.size()>=r.settings.maxPlayers())throw GameException.bad("ROOM_FULL","This room is full.");
            platform.beforeJoin(r.gameType(),guestId);
            var reg=register(r,name,avatar,false,guestId);platform.playerJoined(r,r.players.get(reg.playerId()));return reg;
        }
    }
    private Registration register(Room r,String name,String avatar,boolean host,UUID guestId) {
        if(guestId!=null&&r.players.values().stream().anyMatch(p->p.guestId.equals(guestId)))throw new GameException(HttpStatus.CONFLICT,"ALREADY_IN_ROOM","You already have a seat in this room. Reconnect from your original tab.");
        var clean=RoomSupport.name(name);RoomSupport.avatar(avatar);
        if(clean.length()<1 || clean.length()>24 || !clean.matches("[\\p{L}\\p{M}\\p{N} '\\-]+"))throw GameException.bad("INVALID_NAME","Use 1–24 letters, numbers, spaces, apostrophes or hyphens for your name.");
        if(!Set.of("lotus","flute","diya","feather","sun","temple","pi","compass","abacus","calculator","ruler","cube","bolt","spark","flame","comet","circuit","medal").contains(avatar))throw GameException.bad("INVALID_AVATAR","Choose one of the available avatars.");
        var p=new Player(UUID.randomUUID(),guestId,clean,avatar,clock.instant());r.players.put(p.id,p);
        if(host){r.hostId=p.id;p.ready=true;}
        var issued=sessions.issue(p.id,r.code);r.lastActivity=clock.instant();events.room(r,"PLAYER_JOINED");
        return new Registration(issued.token(),p.id,issued.session().expiresAt(),GameView.of(r,clock.instant()));
    }
    public Room room(String code) {
        if(code==null || !code.matches("[A-Z2-9]{6}"))throw GameException.bad("INVALID_ROOM_CODE","Enter the six-character invitation code.");
        var r=store.get(code);if(r==null)throw GameException.missing();return r;
    }
    public Player member(Room r,Session s) {
        sessions.verify(s);
        r.access.requireMembership(s.playerId());
        if(!r.code.equals(s.roomCode()) || store.get(r.code)!=r)throw GameException.denied();
        var p=r.players.get(s.playerId());if(p==null || p.left)throw GameException.denied();return p;
    }
    public GameView snapshot(String code,Session s) {var r=room(code);synchronized(r){member(r,s);return GameView.of(r,clock.instant());}}
    public Reconnect reconnect(String code,Session s) {
        var r=room(code);synchronized(r){var p=member(r,s);
            if(!p.connected() && p.disconnectedAt!=null && clock.instant().isAfter(p.disconnectedAt.plusSeconds(reconnectSeconds())))throw GameException.bad("RECONNECT_EXPIRED","The reconnect grace period has expired.");
            var a=r.currentAttempts.get(p.id);return new Reconnect(GameView.of(r,clock.instant()),a==null?null:a.optionId(),a!=null);
        }
    }
    public void connected(Session s,String socketId) {
        var r=room(s.roomCode());synchronized(r){var p=member(r,s);
            if(p.sockets.size()>=3)throw GameException.bad("CONNECTION_LIMIT","Too many tabs are open for this player.");
            if(!p.connected() && p.disconnectedAt!=null && clock.instant().isAfter(p.disconnectedAt.plusSeconds(reconnectSeconds())))throw GameException.bad("RECONNECT_EXPIRED","Your reconnect grace period has expired.");
            platform.beforeConnect(r.gameType(),p);
            boolean reconnect=p.everConnected&&!p.connected();
            p.sockets.add(socketId);p.disconnectedAt=null;p.everConnected=true;r.lastActivity=clock.instant();events.room(r,"PLAYER_RECONNECTED");
            platform.playerConnected(r,p,reconnect);
        }
    }
    public void disconnected(Session s,String socketId) {
        var r=store.get(s.roomCode());if(r==null)return;
        synchronized(r){var p=r.players.get(s.playerId());if(p==null)return;p.sockets.remove(socketId);
            if(!p.connected() && !p.left){p.disconnectedAt=clock.instant();events.room(r,"PLAYER_DISCONNECTED");platform.playerDisconnected(r,p);}}
    }
    public void leave(String code,Session s) {var r=room(code);synchronized(r){var p=member(r,s);depart(r,p);}}
    private void depart(Room r,Player p) {
        p.left=true;p.ready=false;p.sockets.clear();p.disconnectedAt=clock.instant();
        if(r.state==GameState.WAITING_FOR_PLAYERS)r.players.remove(p.id);
        if(p.id.equals(r.hostId))migrateHost(r);
        r.lastActivity=clock.instant();events.room(r,"PLAYER_LEFT");platform.playerLeft(r,p);
    }
    private void migrateHost(Room r) {
        r.hostId=r.players.values().stream().filter(Player::connected).map(p->p.id).findFirst().orElse(null);
        events.room(r,"HOST_CHANGED");
    }
    public void settings(String code,Session s,RoomSettings settings) {
        settings(code,s,settings,null);
    }
    public void settings(String code,Session s,RoomSettings settings,QuizQuestionProvider provider) {
        validateSettings(settings,provider);
        platform.beforeSettings(provider==null?"BHAJAN_BATTLE":provider.gameType(),provider==null?settings:provider.settings());
        if(provider==null)questions.select(settings);
        var r=room(code);synchronized(r){host(r,s);waiting(r);
            if(!r.gameType().equals(provider==null?"BHAJAN_BATTLE":provider.gameType()))throw GameException.denied();
            if(settings.maxPlayers()<r.players.size())throw GameException.bad("CAPACITY_TOO_SMALL","The player limit cannot be lower than the current roster.");
            r.settings=settings;r.provider=provider;r.players.values().forEach(p->p.ready=p.id.equals(r.hostId));r.lastActivity=clock.instant();events.room(r,"ROOM_UPDATED");}
    }
    private void validateSettings(RoomSettings s,QuizQuestionProvider provider) {
        if(s==null || s.questionsPerRound()<1 || s.questionsPerRound()>20 || s.questionSeconds()<5 || s.questionSeconds()>(provider==null?30:60) || s.maxPlayers()<2 || s.maxPlayers()>Math.min(20,properties.maxPlayers()) || s.category()==null)
            throw GameException.bad("INVALID_SETTINGS","Choose 1–20 questions per round, 5–30 seconds, and 2–20 players within server limits.");
    }
    private void host(Room r,Session s) {var p=member(r,s);if(!p.id.equals(r.hostId))throw GameException.denied();}
    private void waiting(Room r) {if(r.state!=GameState.WAITING_FOR_PLAYERS)throw GameException.bad("INVALID_STATE","This action is only available in the lobby.");}
    public void ready(String code,Session s,boolean ready) {var r=room(code);synchronized(r){waiting(r);var p=member(r,s);p.ready=ready;r.lastActivity=clock.instant();events.room(r,"PLAYER_READY");}}
    public void start(String code,Session s) {
        var r=room(code);synchronized(r){host(r,s);waiting(r);
            var active=r.players.values().stream().filter(p->!p.left).toList();
            if(active.size()<2 || active.stream().anyMatch(p->!p.connected()||!p.ready))throw GameException.bad("NOT_READY","At least two players must be connected, and every player must be ready.");
            platform.beforeStart(r.gameType(),active);
            r.deck=r.provider==null?questions.select(r.settings):r.provider.select(r.settings);r.gameId=UUID.randomUUID();r.startedAt=clock.instant();r.lastActivity=clock.instant();r.round=1;r.questionNumber=0;
            r.transition(GameState.STARTING);schedule(r,properties.startSeconds(),()->beginRound(r));events.room(r,"GAME_STARTED");
            platform.matchStarted(r,r.gameId,r.matchesStarted++>0);
        }
    }
    private void beginRound(Room r) {
        r.transition(GameState.ROUND_IN_PROGRESS);events.room(r,"ROUND_STARTED");nextQuestion(r);
    }
    private void nextQuestion(Room r) {
        var list=r.round==1?r.deck.roundOne():r.round==2?r.deck.roundTwo():r.deck.tieBreak();
        if(r.round==3 && r.tieIndex>=list.size()){finish(r);return;}
        r.question=list.get(r.round==3?r.tieIndex++:r.questionNumber);r.questionNumber++;
        r.questionWinner=null;r.currentAttempts.clear();r.openedAt=clock.instant();r.transition(GameState.QUESTION_ACTIVE);
        schedule(r,r.settings.questionSeconds(),()->endQuestion(r,null));events.room(r,"QUESTION_STARTED");
    }
    public void answer(String code,Session s,Answer answer) {
        var r=room(code);synchronized(r){var p=member(r,s);
            if(answer==null || answer.gameId()==null || answer.questionId()==null || answer.optionId()==null || answer.submissionId()==null)throw GameException.bad("INVALID_ANSWER","The answer is incomplete.");
            if(!answer.gameId().equals(r.gameId))throw GameException.bad("STALE_GAME","This answer belongs to an earlier game.");
            String key=p.id+":"+answer.submissionId();var previous=r.submissions.get(key);
            if(previous!=null){
                if(!previous.questionId().equals(answer.questionId())||!previous.optionId().equals(answer.optionId()))throw GameException.bad("IDEMPOTENCY_CONFLICT","This submission ID was already used.");
                events.player(r,p.id,"ANSWER_ACCEPTED",Map.of("questionId",previous.questionId(),"optionId",previous.optionId(),"submissionId",previous.submissionId()));return;
            }
            if(r.state!=GameState.QUESTION_ACTIVE || r.question==null || !r.question.id().equals(answer.questionId()))throw GameException.bad("QUESTION_CLOSED","This question is no longer accepting answers.");
            if(!clock.instant().isBefore(r.deadline)){endQuestion(r,null);throw GameException.bad("TIME_UP","The question deadline has passed.");}
            if(r.round==3 && !r.contenders.contains(p.id))throw GameException.bad("SPECTATOR","Only tied leaders may answer in sudden death.");
            if(r.currentAttempts.containsKey(p.id))throw GameException.bad("ALREADY_ANSWERED","You have already answered this question.");
            var option=r.question.options().stream().filter(o->o.id().equals(answer.optionId())).findFirst().orElseThrow(()->GameException.bad("INVALID_OPTION","Choose one of the four options."));
            var attempt=new Room.Attempt(p.id,r.question.id(),answer.submissionId(),option.id(),clock.instant(),++r.acceptanceOrder,option.correct());
            r.currentAttempts.put(p.id,attempt);r.submissions.put(key,attempt);r.attempts.add(attempt);r.lastActivity=clock.instant();
            // Acknowledgement deliberately does not disclose correctness while a question is open.
            events.player(r,p.id,"ANSWER_ACCEPTED",Map.of("questionId",attempt.questionId(),"optionId",attempt.optionId(),"submissionId",attempt.submissionId()));
            if(option.correct())endQuestion(r,p);
            else if(r.provider!=null && r.players.values().stream().filter(player->!player.left&&(r.round!=3||r.contenders.contains(player.id))).allMatch(player->r.currentAttempts.containsKey(player.id)))endQuestion(r,null);
        }
    }
    private void endQuestion(Room r,Player winner) {
        if(r.state!=GameState.QUESTION_ACTIVE)return;
        scheduler.cancel(r);r.questionWinner=winner==null?null:winner.id;
        if(winner!=null){winner.score+=100;winner.wins++;}
        r.results.add(new Room.QuestionResult(r.question.id(),r.round,r.questionNumber,r.questionWinner,winner==null?0:100,r.openedAt,clock.instant()));
        r.transition(GameState.QUESTION_REVEAL);schedule(r,properties.revealSeconds(),()->afterReveal(r));events.room(r,"QUESTION_ENDED");
        if(winner!=null)events.room(r,"SCORE_UPDATED");
    }
    private void afterReveal(Room r) {
        if(r.round==3){
            if(r.questionWinner!=null || r.tieIndex>=properties.tieBreakLimit()){finish(r);return;}
            r.transition(GameState.TIE_BREAK);nextQuestion(r);return;
        }
        if(r.questionNumber<r.settings.questionsPerRound()){r.transition(GameState.ROUND_IN_PROGRESS);nextQuestion(r);return;}
        if(r.round==1){r.transition(GameState.ROUND_TRANSITION);r.question=null;
            schedule(r,properties.transitionSeconds(),()->{r.round=2;r.questionNumber=0;beginRound(r);});events.room(r,"ROUND_ENDED");return;}
        int best=r.players.values().stream().mapToInt(p->p.score).max().orElse(0);
        r.contenders.clear();r.players.values().stream().filter(p->p.score==best).forEach(p->r.contenders.add(p.id));
        if(r.contenders.size()>1 && !r.deck.tieBreak().isEmpty()){
            r.round=3;r.questionNumber=0;r.tieIndex=0;r.question=null;r.transition(GameState.TIE_BREAK);
            schedule(r,properties.transitionSeconds(),()->nextQuestion(r));events.room(r,"TIE_BREAK_STARTED");
        } else finish(r);
    }
    private void finish(Room r) {
        scheduler.cancel(r);r.transition(GameState.GAME_COMPLETED);r.deadline=null;r.lastActivity=clock.instant();r.completedAt=clock.instant();
        int best=r.players.values().stream().mapToInt(p->p.score).max().orElse(0);
        r.winners.clear();r.players.values().stream().filter(p->p.score==best).forEach(p->r.winners.add(p.id));
        persist(r);events.room(r,"GAME_ENDED");platform.matchEnded(r,r.gameId,"COMPLETED","FINISHED",r.startedAt);
    }
    private void persist(Room r) {
        if(r.gameId==null || r.persisted)return;
        try{r.persisted=true;results.save(r);}catch(RuntimeException e){r.persisted=false;LoggerFactory.getLogger(getClass()).error("Result persistence failed for game {}. Cleanup will retry.",r.gameId,e);}
    }
    public void playAgain(String code,Session s) {
        var r=room(code);synchronized(r){host(r,s);
            if(r.state!=GameState.GAME_COMPLETED && r.state!=GameState.CANCELLED)throw GameException.bad("INVALID_STATE","Finish the current game first.");
            persist(r);if(r.gameId!=null && !r.persisted)throw GameException.bad("RESULTS_PENDING","Results are still being saved. Please try again shortly.");
            r.players.values().removeIf(p->p.left);r.players.values().forEach(p->{p.score=0;p.wins=0;p.ready=p.id.equals(r.hostId);});
            r.gameId=null;r.question=null;r.deck=null;r.completedAt=null;r.round=0;r.questionNumber=0;r.winners.clear();r.contenders.clear();r.results.clear();r.attempts.clear();r.submissions.clear();r.currentAttempts.clear();r.persisted=false;r.acceptanceOrder=0;
            r.transition(GameState.WAITING_FOR_PLAYERS);r.lastActivity=clock.instant();events.room(r,"ROOM_UPDATED");
        }
    }
    private void schedule(Room r,int seconds,Runnable action) {
        scheduler.schedule(r,clock.instant().plusSeconds(seconds),clock,()->{
            if(store.get(r.code)!=r)return;
            try{action.run();}catch(RuntimeException e){LoggerFactory.getLogger(getClass()).error("Scheduled game step failed in {}",r.code,e);
                platform.scheduledStepFailed(r);boolean ended=r.gameId!=null&&r.state!=GameState.WAITING_FOR_PLAYERS&&r.state.canTransitionTo(GameState.CANCELLED);
                if(r.state.canTransitionTo(GameState.CANCELLED))r.transition(GameState.CANCELLED);scheduler.cancel(r);r.deadline=null;persist(r);events.room(r,"GAME_ERROR");
                if(ended)platform.matchEnded(r,r.gameId,"CANCELLED","SERVER_ERROR",r.startedAt);}
        });
    }
    @Scheduled(fixedDelay=5000)
    public void cleanup() {
        var now=clock.instant();sessions.cleanup();
        for(var r:store.rooms())synchronized(r){
            for(var p:new ArrayList<>(r.players.values()))if(!p.left && !p.connected() && p.disconnectedAt!=null && !now.isBefore(p.disconnectedAt.plusSeconds(reconnectSeconds())))depart(r,p);
            if(r.hostId==null || !r.players.containsKey(r.hostId) || r.players.get(r.hostId).left)migrateHost(r);
            boolean empty=r.players.values().stream().noneMatch(Player::connected);
            boolean abandoned=empty && now.isAfter(r.lastActivity.plusSeconds(platform.emptyRoomSeconds(properties.emptyRoomSeconds())));
            boolean idle=(r.state==GameState.WAITING_FOR_PLAYERS||r.state==GameState.GAME_COMPLETED||r.state==GameState.CANCELLED) && now.isAfter(r.lastActivity.plusSeconds(platform.roomIdleSeconds(properties.roomIdleSeconds())));
            if((r.state==GameState.GAME_COMPLETED || r.state==GameState.CANCELLED) && !r.persisted){persist(r);if(r.persisted)events.room(r,"ROOM_UPDATED");}
            if(abandoned||idle){
                scheduler.cancel(r);
                if(r.state.canTransitionTo(GameState.CANCELLED)){boolean midMatch=r.gameId!=null&&r.state!=GameState.WAITING_FOR_PLAYERS;r.transition(GameState.CANCELLED);if(midMatch)platform.matchEnded(r,r.gameId,"ABANDONED","ROOM_EXPIRED",r.startedAt);}
                persist(r);events.room(r,"ROOM_EXPIRED");
                if(r.gameId==null || r.persisted){store.remove(r);sessions.removeRoom(r.code);roomSupport.release(r.code);platform.roomClosed(r,abandoned?"EMPTY":"IDLE");}
            }
        }
    }

    // ------------------------------------------------------------------ administration
    /** Result of an administrative room action. Members are returned so the caller can notify them privately. */
    public record AdminOutcome(List<Player> affected,boolean matchCancelled,boolean resultsSaved) {}

    private boolean cancelMatch(Room r,String reason) {
        if(r.gameId==null || r.state==GameState.WAITING_FOR_PLAYERS || !r.state.canTransitionTo(GameState.CANCELLED))return false;
        scheduler.cancel(r);r.transition(GameState.CANCELLED);r.deadline=null;r.completedAt=clock.instant();r.lastActivity=clock.instant();
        persist(r);events.room(r,"GAME_CANCELLED");platform.matchEnded(r,r.gameId,"CANCELLED",reason,r.startedAt);
        return true;
    }
    /** Cancels the running match; the room stays open so the host can return everyone to the lobby. */
    public AdminOutcome adminCancelMatch(String code) {
        var r=room(code);synchronized(r){
            if(!cancelMatch(r,"ADMIN_CANCELLED"))throw new GameException(HttpStatus.CONFLICT,"NO_ACTIVE_MATCH","This room has no match in progress.");
            return new AdminOutcome(List.of(),true,r.persisted);
        }
    }
    /** Closes the room: stops timers, records any running match as cancelled, revokes every member's room credential. */
    public AdminOutcome adminClose(String code) {
        var r=room(code);synchronized(r){
            boolean cancelled=cancelMatch(r,"ROOM_CLOSED");scheduler.cancel(r);r.deadline=null;
            var members=r.players.values().stream().filter(p->!p.left).toList();
            for(var p:members){r.access.remove(p.id,p.guestId);p.sockets.clear();p.left=true;}
            if(r.gameId!=null && !r.persisted)persist(r);
            events.room(r,"ROOM_EXPIRED");
            store.remove(r);sessions.removeRoom(r.code);roomSupport.release(r.code);platform.roomClosed(r,"ADMIN_CLOSED");
            return new AdminOutcome(members,cancelled,r.gameId==null||r.persisted);
        }
    }
    /** Removes one member. In a lobby the seat is freed; mid-match the player is recorded as having left and play continues. */
    public AdminOutcome adminRemove(String code,UUID playerId) {
        var r=room(code);synchronized(r){
            var p=r.players.get(playerId);
            if(p==null || p.left)throw new GameException(HttpStatus.NOT_FOUND,"PLAYER_NOT_FOUND","That player is no longer in this room.");
            r.access.remove(p.id,p.guestId);depart(r,p);r.currentAttempts.keySet().retainAll(r.players.keySet());
            return new AdminOutcome(List.of(p),false,r.gameId==null||r.persisted);
        }
    }
    private String code() {var chars="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";var out=new StringBuilder();for(int i=0;i<6;i++)out.append(chars.charAt(random.nextInt(chars.length())));return out.toString();}
}
