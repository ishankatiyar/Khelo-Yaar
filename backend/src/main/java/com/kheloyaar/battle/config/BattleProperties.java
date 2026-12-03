package com.kheloyaar.battle.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@ConfigurationProperties("battle")
public record BattleProperties(String allowedOrigins, int tokenHours, int reconnectSeconds,
        int roomIdleSeconds, int emptyRoomSeconds, int maxRooms, int maxPlayers,
        int startSeconds, int revealSeconds, int transitionSeconds, int tieBreakLimit,
        String questionImport, String rapidFireQuestionImport) {
    @Configuration
    @EnableConfigurationProperties(BattleProperties.class)
    static class Registration {}
}
