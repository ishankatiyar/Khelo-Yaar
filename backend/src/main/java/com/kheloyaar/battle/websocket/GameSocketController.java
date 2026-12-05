package com.kheloyaar.battle.websocket;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.game.GameService;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import java.security.Principal;
import java.time.Instant;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.handler.annotation.*;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Controller
public class GameSocketController {
    private final GameService games;
    private final com.kheloyaar.battle.dots.service.DotsService dots;
    private final com.kheloyaar.battle.uttt.service.UtttService uttt;
    public GameSocketController(GameService games,com.kheloyaar.battle.dots.service.DotsService dots,com.kheloyaar.battle.uttt.service.UtttService uttt){this.games=games;this.dots=dots;this.uttt=uttt;}
    @org.springframework.beans.factory.annotation.Autowired private com.kheloyaar.battle.codebreaker.service.CodeService codes;
    public record Ready(boolean ready) {}
    private final java.util.concurrent.atomic.AtomicLong rejectedCommands=new java.util.concurrent.atomic.AtomicLong(),failedCommands=new java.util.concurrent.atomic.AtomicLong();
    /** Commands refused by game rules (expected) vs. commands that failed unexpectedly. */
    public long rejectedCommands(){return rejectedCommands.get();}
    public long failedCommands(){return failedCommands.get();}
    @MessageMapping("/rooms/{code}/ready") public void ready(@DestinationVariable String code,Ready request,Principal user){if(codes!=null&&codes.owns(code))codes.ready(code,(Session)user,request.ready());else if(dots.owns(code))dots.ready(code,(Session)user,request.ready());else if(uttt.owns(code))uttt.ready(code,(Session)user,request.ready());else games.ready(code,(Session)user,request.ready());}
    @MessageMapping("/rooms/{code}/start") public void start(@DestinationVariable String code,Principal user){if(codes!=null&&codes.owns(code))codes.start(code,(Session)user);else if(dots.owns(code))dots.start(code,(Session)user);else if(uttt.owns(code))uttt.start(code,(Session)user);else games.start(code,(Session)user);}
    @MessageMapping("/rooms/{code}/answer") public void answer(@DestinationVariable String code,GameService.Answer answer,Principal user){games.answer(code,(Session)user,answer);}
    @MessageMapping("/rooms/{code}/play-again") public void again(@DestinationVariable String code,Principal user){games.playAgain(code,(Session)user);}
    @MessageMapping("/rooms/{code}/dots-and-boxes/move") public void move(@DestinationVariable String code,com.kheloyaar.battle.dots.model.DotsRoom.Move move,Principal user){dots.move(code,(Session)user,move);}
    @MessageMapping("/rooms/{code}/ultimate-tic-tac-toe/move") public void move(@DestinationVariable String code,com.kheloyaar.battle.uttt.model.UtttRoom.Move move,Principal user){uttt.move(code,(Session)user,move);}
    @MessageMapping("/rooms/{code}/rematch") public void rematch(@DestinationVariable String code,Principal user){if(codes!=null&&codes.owns(code))codes.rematch(code,(Session)user);else if(dots.owns(code))dots.rematch(code,(Session)user);else uttt.rematch(code,(Session)user);}
    @MessageMapping("/rooms/{code}/resign") public void resign(@DestinationVariable String code,Principal user){if(codes!=null&&codes.owns(code))codes.resign(code,(Session)user);else if(dots.owns(code))dots.resign(code,(Session)user);else uttt.resign(code,(Session)user);}
    @MessageMapping("/rooms/{code}/lobby") public void lobby(@DestinationVariable String code,Principal user){if(codes!=null&&codes.owns(code))codes.returnToLobby(code,(Session)user);else if(dots.owns(code))dots.returnToLobby(code,(Session)user);else uttt.returnToLobby(code,(Session)user);}
    @MessageMapping("/rooms/{code}/code-breaker/secret") public void secret(@DestinationVariable String code,com.kheloyaar.battle.codebreaker.model.CodeRoom.Submission request,Principal user){codes.secret(code,(Session)user,request);}
    @MessageMapping("/rooms/{code}/code-breaker/guess") public void guess(@DestinationVariable String code,com.kheloyaar.battle.codebreaker.model.CodeRoom.Submission request,Principal user){codes.guess(code,(Session)user,request);}
    @MessageExceptionHandler(Exception.class) @SendToUser(value="/queue/game-events",broadcast=false)
    public Object error(Exception e,Principal user){
        if(e instanceof GameException)rejectedCommands.incrementAndGet();else failedCommands.incrementAndGet();
        if(user instanceof Session session&&codes!=null&&codes.owns(session.roomCode()))return codes.rejection(session,e);
        if(user instanceof Session session&&dots.owns(session.roomCode()))return dots.rejection(session,e);
        if(user instanceof Session session&&uttt.owns(session.roomCode()))return uttt.rejection(session,e);
        var data=Map.of("code",e instanceof GameException g?g.code:"INVALID_COMMAND","message",e instanceof GameException?e.getMessage():"The command could not be processed.");
        if(user instanceof Session session)try{var r=games.room(session.roomCode());synchronized(r){games.member(r,session);return new GameEventPublisher.Event("ANSWER_REJECTED",r.code,r.gameId,r.version,Instant.now(),null,data);}}catch(GameException ignored){}
        return Map.of("type","ANSWER_REJECTED","timestamp",Instant.now(),"data",data);
    }
    @EventListener public void disconnect(SessionDisconnectEvent event){if(event.getUser() instanceof Session session){if(codes!=null&&codes.owns(session.roomCode()))codes.disconnected(session,event.getSessionId());else if(dots.owns(session.roomCode()))dots.disconnected(session,event.getSessionId());else if(uttt.owns(session.roomCode()))uttt.disconnected(session,event.getSessionId());else games.disconnected(session,event.getSessionId());}}
}
