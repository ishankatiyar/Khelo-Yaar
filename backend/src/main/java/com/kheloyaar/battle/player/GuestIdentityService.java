package com.kheloyaar.battle.player;
import com.kheloyaar.battle.common.GameException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Global anonymous identity is separate from every room membership credential. */
@Service
public class GuestIdentityService {
    public record Guest(UUID id,Instant expiresAt) {}
    public record Issued(String token,UUID id,Instant expiresAt) {}
    private final Map<String,Guest> guests=new ConcurrentHashMap<>();private final Clock clock;private final SecureRandom random=new SecureRandom();
    public GuestIdentityService(Clock clock){this.clock=clock;}
    public Issued issue(){var bytes=new byte[32];random.nextBytes(bytes);String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);var guest=new Guest(UUID.randomUUID(),clock.instant().plus(Duration.ofDays(30)));guests.put(hash(token),guest);return new Issued(token,guest.id(),guest.expiresAt());}
    public UUID optional(String token){if(token==null)return null;return authenticate(token).id();}
    public Guest authenticate(String token){var guest=token==null||token.length()>100?null:guests.get(hash(token));if(guest==null||!clock.instant().isBefore(guest.expiresAt()))throw new GameException(HttpStatus.UNAUTHORIZED,"GUEST_IDENTITY_EXPIRED","Your guest identity has expired. Please try again.");return guest;}
    @Scheduled(fixedDelay=60000) public void cleanup(){guests.entrySet().removeIf(e->!clock.instant().isBefore(e.getValue().expiresAt()));}
    private static String hash(String token){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
