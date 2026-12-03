package com.kheloyaar.battle.room;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.game.*;
import com.kheloyaar.battle.player.*;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.question.*;
import com.kheloyaar.battle.dots.model.*;
import com.kheloyaar.battle.dots.service.*;
import com.kheloyaar.battle.maths.model.MathsSettings;
import com.kheloyaar.battle.maths.service.MathsProviders;
import com.kheloyaar.battle.websocket.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RoomModerationTest {
    Clock clock=Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"),ZoneOffset.UTC);
    BattleProperties config=new BattleProperties("http://localhost:3000",12,60,1800,120,500,20,3,4,8,5,"","");
    RoomSupport rooms;PlayerSessionService sessions;GameService quiz;DotsService dots;RoomModerationService moderation;
    SimpMessagingTemplate messaging;GameScheduler scheduler;Session host,target;ManagedRoom room;String kind;
    UUID guestId;
    @BeforeEach void setup(){
        rooms=new RoomSupport();sessions=new PlayerSessionService(config,clock);messaging=mock(SimpMessagingTemplate.class);
        scheduler=new GameScheduler(){
            @Override public void schedule(Room r,Instant deadline,Clock c,Runnable action){r.deadline=deadline;}
            @Override public ScheduledFuture<?> later(long delay,Runnable action){return mock(ScheduledFuture.class);}
        };
        var questions=mock(QuestionService.class);var q=new Question(UUID.randomUUID(),"Test?","PRAANDHAN","EASY","Explanation","Title","Author","https://example.org","PUBLIC_DOMAIN","sa",List.of(new Question.Option(UUID.randomUUID(),"One",true),new Question.Option(UUID.randomUUID(),"Two",false)));
        when(questions.select(any())).thenReturn(new QuestionService.Deck(List.of(q),List.of(q),List.of(q)));
        quiz=new GameService(new InMemoryGameStateStore(),sessions,questions,scheduler,mock(GameEventPublisher.class),mock(ResultService.class),config,clock,rooms);
        dots=new DotsService(sessions,rooms,scheduler,mock(DotsResults.class),messaging,config,clock,3);
        moderation=new RoomModerationService(rooms,sessions,messaging,clock);
    }
    @AfterEach void stop(){scheduler.shutdown();}
    Session create(){
        String token;
        if(kind.equals("dots"))token=dots.create("Host","sun",DotsSettings.defaults(),UUID.randomUUID()).token();
        else {var settings=MathsSettings.defaults();var provider=kind.equals("maths")?new MathsProviders(config,30,200,500,40,4,"").create(settings):null;
            token=quiz.create("Host","sun",provider==null?new RoomSettings(1,15,2,"MIXED"):settings.quiz(),provider,UUID.randomUUID()).token();}
        return sessions.authenticate("Bearer "+token);
    }
    Session join(String code,UUID identity){return sessions.authenticate("Bearer "+(kind.equals("dots")?dots.join(code,"Friend","diya",identity).token():quiz.join(code,"Friend","diya",identity).token()));}
    void init(String game){kind=game;host=create();guestId=UUID.randomUUID();target=join(host.roomCode(),guestId);room=rooms.managed(host.roomCode()).room();connect(host,"host");connect(target,"target");ready(target);}
    void connect(Session s,String socket){if(kind.equals("dots"))dots.connected(s,socket);else quiz.connected(s,socket);}
    void ready(Session s){if(kind.equals("dots"))dots.ready(s.roomCode(),s,true);else quiz.ready(s.roomCode(),s,true);}
    void start(){if(kind.equals("dots"))dots.start(host.roomCode(),host);else quiz.start(host.roomCode(),host);}
    void leave(Session s){if(kind.equals("dots"))dots.leave(s.roomCode(),s);else quiz.leave(s.roomCode(),s);}
    void kick(){moderation.kickPlayer(host.roomCode(),host,target.playerId());}
    void rejected(int status,Runnable action){assertEquals(status,assertThrows(GameException.class,action::run).status.value());}
    long version(){return room instanceof Room r?r.version:((DotsRoom)room).version;}

    @ParameterizedTest @ValueSource(strings={"bhajan","maths","dots"}) void removesAtomicallyAndBansOnlyThisIdentityInThisRoom(String game){
        init(game);var player=room.members().get(target.playerId());long version=version();kick();
        assertEquals(version+1,version());assertEquals(1,room.members().size());assertTrue(room.members().containsKey(host.playerId()));assertFalse(player.ready);assertTrue(player.left);assertTrue(player.sockets.isEmpty());
        rejected(403,()->join(host.roomCode(),guestId));rejected(403,()->connect(target,"again"));rejected(403,()->ready(target));rejected(400,this::start);
        rejected(404,this::kick);assertEquals(version+1,version());
        var replacement=join(host.roomCode(),UUID.randomUUID());assertEquals(2,room.members().size());
        var other=create();assertNotNull(join(other.roomCode(),guestId));
        leave(replacement);rooms.release(host.roomCode());rejected(404,()->rooms.managed(host.roomCode()));
        var fresh=game.equals("dots")?(ManagedRoom)new DotsRoom(host.roomCode(),DotsSettings.defaults(),clock.instant()):new Room(host.roomCode(),RoomSettings.defaults(),clock.instant());
        fresh.access().requireJoin(guestId);assertNotEquals(room.access().roomId,fresh.access().roomId);
    }
    @ParameterizedTest @ValueSource(strings={"bhajan","maths","dots"}) void validatesActorTargetAndEveryNonLobbyPhase(String game){
        init(game);rejected(401,()->moderation.kickPlayer(host.roomCode(),null,target.playerId()));
        rejected(403,()->moderation.kickPlayer(host.roomCode(),target,host.playerId()));rejected(400,()->moderation.kickPlayer(host.roomCode(),host,host.playerId()));
        rejected(404,()->moderation.kickPlayer(host.roomCode(),host,UUID.randomUUID()));rejected(404,()->moderation.kickPlayer("ZZZZZZ",host,target.playerId()));
        var foreign=create();rejected(403,()->moderation.kickPlayer(host.roomCode(),foreign,target.playerId()));
        if(room instanceof Room r){for(var state:GameState.values())if(state!=GameState.WAITING_FOR_PLAYERS){r.state=state;rejected(409,this::kick);}r.state=GameState.WAITING_FOR_PLAYERS;}
        else {var r=(DotsRoom)room;for(var state:DotsRoom.Status.values())if(!state.lobby()){r.status=state;rejected(409,this::kick);}r.status=DotsRoom.Status.READY;}
        kick();assertEquals(1,room.members().size());
    }
    @ParameterizedTest @ValueSource(strings={"bhajan","maths","dots"}) void startAndKickUseTheSameMonitor(String game)throws Exception{
        for(int attempt=0;attempt<15;attempt++){
            init(game);race(this::start,this::kick);
            if(room.inLobby()){assertEquals(1,room.members().size());rejected(400,this::start);}
            else {assertEquals(2,room.members().size());rejected(409,this::kick);}
        }
    }
    @ParameterizedTest @ValueSource(strings={"bhajan","maths","dots"}) void acceptedStartBlocksKickAndResetPreservesBans(String game){
        init(game);start();rejected(409,this::kick);
        if(room instanceof Room r){r.state=GameState.CANCELLED;quiz.playAgain(r.code,host);}
        else {var r=(DotsRoom)room;r.status=DotsRoom.Status.CANCELLED;dots.returnToLobby(r.code,host);}
        kick();var replacement=join(host.roomCode(),UUID.randomUUID());connect(replacement,"replacement");ready(replacement);start();
        if(room instanceof Room r){r.state=GameState.CANCELLED;quiz.playAgain(r.code,host);}
        else {var r=(DotsRoom)room;r.status=DotsRoom.Status.CANCELLED;dots.returnToLobby(r.code,host);}
        rejected(403,()->join(host.roomCode(),guestId));
        moderation.kickPlayer(host.roomCode(),host,replacement.playerId());assertEquals(1,room.members().size());
    }
    @ParameterizedTest @ValueSource(strings={"bhajan","maths","dots"}) void normalRoomCleanupReleasesModerationState(String game){
        init(game);kick();
        if(room instanceof Room r){r.lastActivity=clock.instant().minusSeconds(1801);quiz.cleanup();}
        else {((DotsRoom)room).activity=clock.instant().minusSeconds(1801);dots.cleanup();}
        rejected(404,()->rooms.managed(host.roomCode()));
        var other=create();assertNotNull(join(other.roomCode(),guestId));
    }
    @ParameterizedTest @ValueSource(strings={"bhajan","maths","dots"}) void leaveDisconnectAndDuplicateKickAreSafe(String game)throws Exception{
        init(game);race(this::kick,()->leave(target),()->{if(kind.equals("dots"))dots.disconnected(target,"target");else quiz.disconnected(target,"target");},this::kick);
        assertEquals(1,room.members().size());assertEquals(host.playerId(),room.host());
    }
    @ParameterizedTest @ValueSource(strings={"bhajan","maths","dots"}) void currentHostIsRevalidatedUnderRoomMonitor(String game){
        init(game);if(room instanceof Room r)r.hostId=target.playerId();else ((DotsRoom)room).hostId=target.playerId();
        rejected(403,this::kick);moderation.kickPlayer(host.roomCode(),target,host.playerId());assertEquals(target.playerId(),room.host());
    }
    @Test void globalGuestAuthenticationDoesNotAcceptClientSuppliedIds(){var identities=new GuestIdentityService(clock);var issued=identities.issue();assertEquals(issued.id(),identities.authenticate(issued.token()).id());rejected(401,()->identities.authenticate(issued.id().toString()));assertNull(identities.optional(null));}
    @ParameterizedTest @ValueSource(strings={"bhajan","maths","dots"}) void revokedSocketsOnlyReceiveTheTrustedPrivateRemoval(String game){
        init(game);
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<GameService> qp=mock(org.springframework.beans.factory.ObjectProvider.class);
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<DotsService> dp=mock(org.springframework.beans.factory.ObjectProvider.class);
        when(qp.getObject()).thenReturn(quiz);when(dp.getObject()).thenReturn(dots);
        var gate=new RoomChannelInterceptor(sessions,qp,new com.kheloyaar.battle.security.RateLimiter(clock));gate.dots(dp);
        var issued=sessions.issue(target.playerId(),target.roomCode());
        var connect=org.springframework.messaging.simp.stomp.StompHeaderAccessor.create(org.springframework.messaging.simp.stomp.StompCommand.CONNECT);
        connect.setSessionId("socket");connect.setNativeHeader("Authorization","Bearer "+issued.token());connect.setLeaveMutable(true);
        gate.preSend(org.springframework.messaging.support.MessageBuilder.createMessage(new byte[0],connect.getMessageHeaders()),null);
        kick();
        var h=org.springframework.messaging.simp.SimpMessageHeaderAccessor.create(org.springframework.messaging.simp.SimpMessageType.MESSAGE);
        h.setLeaveMutable(true);h.setSessionId("socket");h.setDestination("/topic/rooms/"+target.roomCode());
        assertNull(gate.authorizeOutbound(org.springframework.messaging.support.MessageBuilder.createMessage(new byte[0],h.getMessageHeaders()),null));
        h.setDestination("/queue/game-events-usersocket");h.setNativeHeader("roomRemoval","forged");
        assertNull(gate.authorizeOutbound(org.springframework.messaging.support.MessageBuilder.createMessage(new byte[0],h.getMessageHeaders()),null));
        h.setHeader("roomRemoval",new RoomModerationService.RemovalDelivery(target.playerId(),target.roomCode(),room.access().roomId));
        assertNotNull(gate.authorizeOutbound(org.springframework.messaging.support.MessageBuilder.createMessage(new byte[0],h.getMessageHeaders()),null));
        h.setHeader("roomRemoval",new RoomModerationService.RemovalDelivery(host.playerId(),target.roomCode(),room.access().roomId));
        assertNull(gate.authorizeOutbound(org.springframework.messaging.support.MessageBuilder.createMessage(new byte[0],h.getMessageHeaders()),null));
        for(var command:List.of(org.springframework.messaging.simp.stomp.StompCommand.SUBSCRIBE,org.springframework.messaging.simp.stomp.StompCommand.SEND)){
            var inbound=org.springframework.messaging.simp.stomp.StompHeaderAccessor.create(command);inbound.setSessionId("socket");inbound.setUser(target);inbound.setDestination(command==org.springframework.messaging.simp.stomp.StompCommand.SUBSCRIBE?"/topic/rooms/"+target.roomCode():"/app/rooms/"+target.roomCode()+"/ready");
            rejected(403,()->gate.preSend(org.springframework.messaging.support.MessageBuilder.createMessage(new byte[0],inbound.getMessageHeaders()),null));
        }
    }
    void race(Runnable... actions)throws Exception{var gate=new CountDownLatch(1);try(var pool=Executors.newFixedThreadPool(actions.length)){var futures=Arrays.stream(actions).map(a->pool.submit(()->{try{gate.await();a.run();}catch(GameException expected){}catch(InterruptedException e){throw new RuntimeException(e);}})).toList();gate.countDown();for(var f:futures)f.get(5,TimeUnit.SECONDS);}}
}
