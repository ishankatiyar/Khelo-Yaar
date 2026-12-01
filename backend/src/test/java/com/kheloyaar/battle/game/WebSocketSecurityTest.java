package com.kheloyaar.battle.game;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.player.PlayerSessionService;
import com.kheloyaar.battle.security.RateLimiter;
import com.kheloyaar.battle.websocket.RoomChannelInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.MessageBuilder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WebSocketSecurityTest extends GameServiceTest {
    @Test void existingSubscriptionLosesAccessAfterLeaving(){
        @SuppressWarnings("unchecked") ObjectProvider<GameService> provider=mock(ObjectProvider.class);when(provider.getObject()).thenReturn(service);
        var interceptor=new RoomChannelInterceptor(sessions,provider,new RateLimiter(clock));
        var connect=StompHeaderAccessor.create(StompCommand.CONNECT);connect.setSessionId("test");connect.setNativeHeader("Authorization","Bearer "+host.token());connect.setLeaveMutable(true);
        interceptor.preSend(MessageBuilder.createMessage(new byte[0],connect.getMessageHeaders()),null);
        var outbound=org.springframework.messaging.simp.SimpMessageHeaderAccessor.create(org.springframework.messaging.simp.SimpMessageType.MESSAGE);outbound.setSessionId("test");
        var message=MessageBuilder.createMessage(new byte[0],outbound.getMessageHeaders());
        assertNotNull(interceptor.authorizeOutbound(message,null));service.leave(room.code,hs);assertNull(interceptor.authorizeOutbound(message,null));
    }
    @Test void subscriptionsAndCommandsCannotCrossRoomBoundary(){
        @SuppressWarnings("unchecked") ObjectProvider<GameService> provider=mock(ObjectProvider.class);when(provider.getObject()).thenReturn(service);
        var interceptor=new RoomChannelInterceptor(sessions,provider,new RateLimiter(clock));
        for(var command:new StompCommand[]{StompCommand.SUBSCRIBE,StompCommand.SEND}){
            var headers=StompHeaderAccessor.create(command);headers.setSessionId("test");headers.setUser(hs);headers.setDestination(command==StompCommand.SUBSCRIBE?"/topic/rooms/ZZZZZZ":"/app/rooms/ZZZZZZ/start");
            var message=MessageBuilder.createMessage(new byte[0],headers.getMessageHeaders());assertThrows(GameException.class,()->interceptor.preSend(message,null));
        }
        var valid=StompHeaderAccessor.create(StompCommand.SUBSCRIBE);valid.setSessionId("test");valid.setUser(hs);valid.setDestination("/topic/rooms/"+room.code);assertNotNull(interceptor.preSend(MessageBuilder.createMessage(new byte[0],valid.getMessageHeaders()),null));
    }
    @Test void missingOrForgedConnectTokenRejected(){
        @SuppressWarnings("unchecked") ObjectProvider<GameService> provider=mock(ObjectProvider.class);
        var interceptor=new RoomChannelInterceptor(sessions,provider,new RateLimiter(clock));var h=StompHeaderAccessor.create(StompCommand.CONNECT);h.setNativeHeader("Authorization","Bearer forged");
        assertThrows(GameException.class,()->interceptor.preSend(MessageBuilder.createMessage(new byte[0],h.getMessageHeaders()),null));
    }
}
