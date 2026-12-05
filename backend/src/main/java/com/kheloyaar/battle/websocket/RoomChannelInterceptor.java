package com.kheloyaar.battle.websocket;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.game.GameService;
import com.kheloyaar.battle.player.PlayerSessionService;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.security.RateLimiter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.stereotype.Component;

@Component
public class RoomChannelInterceptor implements ChannelInterceptor {
    private final java.util.Map<String,Session> sockets=new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong connects=new java.util.concurrent.atomic.AtomicLong(),connectFailures=new java.util.concurrent.atomic.AtomicLong();
    /** Authenticated STOMP sessions currently open (monitoring). */
    public int activeSessions(){return sockets.size();}
    public long acceptedConnections(){return connects.get();}
    public long rejectedConnections(){return connectFailures.get();}
    private final PlayerSessionService sessions;
    private final ObjectProvider<GameService> games;
    private final RateLimiter limiter;
    private ObjectProvider<com.kheloyaar.battle.dots.service.DotsService> dots;
    @org.springframework.beans.factory.annotation.Autowired
    public void dots(ObjectProvider<com.kheloyaar.battle.dots.service.DotsService> dots) {this.dots=dots;}
    private ObjectProvider<com.kheloyaar.battle.uttt.service.UtttService> uttt;
    @org.springframework.beans.factory.annotation.Autowired
    public void uttt(ObjectProvider<com.kheloyaar.battle.uttt.service.UtttService> uttt) {this.uttt=uttt;}
    private ObjectProvider<com.kheloyaar.battle.codebreaker.service.CodeService> codes;
    @org.springframework.beans.factory.annotation.Autowired public void codes(ObjectProvider<com.kheloyaar.battle.codebreaker.service.CodeService> codes){this.codes=codes;}
    private boolean isCode(Session s){return codes!=null&&codes.getObject().owns(s.roomCode());}
    private boolean isDots(Session s) {return dots!=null&&dots.getObject().owns(s.roomCode());}
    private boolean isUttt(Session s) {return uttt!=null&&uttt.getObject().owns(s.roomCode());}
    private void authorize(Session s) {
        if(isCode(s)){codes.getObject().authorize(s);return;}
        if(isDots(s)){dots.getObject().authorize(s);return;}
        if(isUttt(s)){uttt.getObject().authorize(s);return;}
        var r=games.getObject().room(s.roomCode());synchronized(r){games.getObject().member(r,s);}
    }
    public RoomChannelInterceptor(PlayerSessionService sessions,ObjectProvider<GameService> games,RateLimiter limiter) {this.sessions=sessions;this.games=games;this.limiter=limiter;}
    @Override public Message<?> preSend(Message<?> message,MessageChannel channel) {
        var h=MessageHeaderAccessor.getAccessor(message,StompHeaderAccessor.class);if(h==null || h.getCommand()==null)return message;
        if(h.getCommand()==StompCommand.CONNECT){
            try{
                var session=sessions.authenticate(h.getFirstNativeHeader("Authorization"));h.setUser(session);
                if(isCode(session))codes.getObject().connected(session,h.getSessionId());else if(isDots(session))dots.getObject().connected(session,h.getSessionId());else if(isUttt(session))uttt.getObject().connected(session,h.getSessionId());else games.getObject().connected(session,h.getSessionId());
                sockets.put(h.getSessionId(),session);connects.incrementAndGet();return message;
            }catch(RuntimeException rejected){connectFailures.incrementAndGet();throw rejected;}
        }
        if(h.getCommand()==StompCommand.DISCONNECT || h.getCommand()==StompCommand.UNSUBSCRIBE)return message;
        if(!(h.getUser() instanceof Session session))throw GameException.denied();sessions.verify(session);
        limiter.check("stomp:"+session.playerId(),60,10);
        authorize(session);
        String dest=h.getDestination();
        if(h.getCommand()==StompCommand.SUBSCRIBE) {
            if(!("/topic/rooms/"+session.roomCode()).equals(dest) && !"/user/queue/game-events".equals(dest))throw GameException.denied();
        } else if(h.getCommand()==StompCommand.SEND) {
            String prefix="/app/rooms/"+session.roomCode()+"/";
            var allowed=isCode(session)?java.util.Set.of("ready","start","code-breaker/secret","code-breaker/guess","rematch","resign","lobby"):isDots(session)?java.util.Set.of("ready","start","dots-and-boxes/move","rematch","resign","lobby")
                    :isUttt(session)?java.util.Set.of("ready","start","ultimate-tic-tac-toe/move","rematch","resign","lobby")
                    :java.util.Set.of("ready","start","answer","play-again");
            if(dest==null || !dest.startsWith(prefix) || !allowed.contains(dest.substring(prefix.length())))throw GameException.denied();
        } else if(h.getCommand()!=StompCommand.ACK && h.getCommand()!=StompCommand.NACK)throw GameException.denied();
        return message;
    }
    @org.springframework.context.event.EventListener
    public void disconnected(org.springframework.web.socket.messaging.SessionDisconnectEvent event){sockets.remove(event.getSessionId());}
    /** Re-check existing subscriptions after leave, room expiry, or token expiry. */
    public Message<?> authorizeOutbound(Message<?> message,MessageChannel channel) {
        var h=org.springframework.messaging.simp.SimpMessageHeaderAccessor.wrap(message);
        if(h.getMessageType()!=org.springframework.messaging.simp.SimpMessageType.MESSAGE)return message;
        if(h.getSessionId()==null)return null;
        var session=sockets.get(h.getSessionId());if(session==null)return null;
        // Only our server-created, typed header can bypass revoked room access, and only
        // for this player's private removal notice. A native header from STOMP is a String.
        if(h.getHeader("roomRemoval") instanceof com.kheloyaar.battle.room.RoomModerationService.RemovalDelivery notice
                &&notice.playerId().equals(session.playerId())&&notice.roomCode().equals(session.roomCode())
                &&h.getDestination()!=null&&h.getDestination().startsWith("/queue/game-events-user")){
            try{sessions.verify(session);return message;}catch(GameException expired){return null;}
        }
        try {authorize(session);return message;}
        catch(GameException denied){return null;}
    }
}
