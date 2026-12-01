package com.kheloyaar.battle.websocket;

import com.kheloyaar.battle.config.BattleProperties;
import org.springframework.context.annotation.*;
import org.springframework.messaging.simp.config.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.*;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final BattleProperties properties;
    private final RoomChannelInterceptor interceptor;
    public WebSocketConfig(BattleProperties properties,RoomChannelInterceptor interceptor) {this.properties=properties;this.interceptor=interceptor;}
    @Bean public ThreadPoolTaskScheduler brokerScheduler(){var s=new ThreadPoolTaskScheduler();s.setPoolSize(2);s.setThreadNamePrefix("stomp-heartbeat-");return s;}
    @Override public void registerStompEndpoints(StompEndpointRegistry registry){registry.addEndpoint("/ws").setAllowedOrigins(properties.allowedOrigins().split(","));}
    @Override public void configureMessageBroker(MessageBrokerRegistry registry){registry.setApplicationDestinationPrefixes("/app");registry.setUserDestinationPrefix("/user");registry.enableSimpleBroker("/topic","/queue").setHeartbeatValue(new long[]{10000,10000}).setTaskScheduler(brokerScheduler());registry.setPreservePublishOrder(true);}
    @Override public void configureClientInboundChannel(ChannelRegistration registration){registration.interceptors(interceptor);}
    @Override public void configureClientOutboundChannel(ChannelRegistration registration){registration.interceptors(new org.springframework.messaging.support.ChannelInterceptor(){
        @Override public org.springframework.messaging.Message<?> preSend(org.springframework.messaging.Message<?> message,org.springframework.messaging.MessageChannel channel){return interceptor.authorizeOutbound(message,channel);}
    });}
    @Override public void configureWebSocketTransport(WebSocketTransportRegistration registration){registration.setMessageSizeLimit(8192).setSendBufferSizeLimit(256*1024).setSendTimeLimit(10000).setTimeToFirstMessage(10000);}
}
