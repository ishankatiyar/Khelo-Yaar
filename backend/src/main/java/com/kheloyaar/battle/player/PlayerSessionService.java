package com.kheloyaar.battle.player;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class PlayerSessionService {
    public record Session(UUID playerId,String roomCode,Instant expiresAt) implements Principal {
        public String getName() {return playerId.toString();}
    }
    public record Issued(String token,Session session) {}
    private final Map<String,Session> sessions=new ConcurrentHashMap<>();
    private final SecureRandom random=new SecureRandom();
    private final BattleProperties properties;
    private final Clock clock;
    public PlayerSessionService(BattleProperties properties,Clock clock) {this.properties=properties;this.clock=clock;}
    public Issued issue(UUID playerId,String roomCode) {
        var bytes=new byte[32];random.nextBytes(bytes);
        var token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var session=new Session(playerId,roomCode,clock.instant().plus(Duration.ofHours(properties.tokenHours())));
        sessions.put(hash(token),session);return new Issued(token,session);
    }
    public Session authenticate(String authorization) {
        if(authorization==null || !authorization.startsWith("Bearer ") || authorization.length()>100) throw expired();
        var session=sessions.get(hash(authorization.substring(7)));
        if(session==null || !clock.instant().isBefore(session.expiresAt())) throw expired();
        return session;
    }
    public void verify(Session session) {if(session==null || !clock.instant().isBefore(session.expiresAt())) throw expired();}
    public void removeRoom(String code) {sessions.entrySet().removeIf(e->e.getValue().roomCode().equals(code));}
    public void cleanup() {sessions.entrySet().removeIf(e->!clock.instant().isBefore(e.getValue().expiresAt()));}
    private GameException expired() {return new GameException(HttpStatus.UNAUTHORIZED,"SESSION_EXPIRED","Your player session has expired. Please join again.");}
    private static String hash(String token) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException e) {throw new IllegalStateException(e);}
    }
}
