package com.kheloyaar.battle.player;
import com.kheloyaar.battle.common.GameException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Global anonymous identity is separate from every room membership credential. When a database is available the
 * identity (never the raw token, only its SHA-256 digest) is persisted so it survives restarts; the in-memory map
 * is a cache in front of it.
 */
@Service
public class GuestIdentityService {
    public record Guest(UUID id,Instant expiresAt) {}
    public record Issued(String token,UUID id,Instant expiresAt) {}
    private final Map<String,Guest> guests=new ConcurrentHashMap<>();private final Clock clock;private final SecureRandom random=new SecureRandom();
    private JdbcTemplate jdbc;
    private boolean requireForRooms;
    private java.util.function.Consumer<UUID> onIssued=id->{};
    public GuestIdentityService(Clock clock){this.clock=clock;}
    /** Optional persistence; without it identities live only in memory (unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void persistence(JdbcTemplate jdbc,@org.springframework.beans.factory.annotation.Value("${battle.require-guest-identity:true}") boolean requireForRooms){this.jdbc=jdbc;this.requireForRooms=requireForRooms;}
    public void onIssued(java.util.function.Consumer<UUID> listener){onIssued=listener==null?id->{}:listener;}
    public Issued issue(){
        var bytes=new byte[32];random.nextBytes(bytes);String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var now=clock.instant();var guest=new Guest(UUID.randomUUID(),now.plus(Duration.ofDays(30)));
        if(jdbc!=null)jdbc.update("INSERT INTO guest_identities(id,token_hash,created_at,expires_at,last_seen_at) VALUES(?,?,?,?,?)",guest.id(),hash(token),Timestamp.from(now),Timestamp.from(guest.expiresAt()),Timestamp.from(now));
        guests.put(hash(token),guest);onIssued.accept(guest.id());return new Issued(token,guest.id(),guest.expiresAt());
    }
    public UUID optional(String token){if(token==null)return null;return authenticate(token).id();}
    /**
     * Identity used when creating or joining a room. Official clients always send one; requiring it keeps per-identity
     * moderation meaningful (it is still an anonymous browser credential, so it can be discarded and replaced).
     */
    public UUID roomEntry(String token){
        if(token==null&&requireForRooms)throw new GameException(HttpStatus.UNAUTHORIZED,"GUEST_IDENTITY_EXPIRED","Your guest identity has expired. Please try again.");
        return optional(token);
    }
    public Guest authenticate(String token){
        Guest guest=null;
        if(token!=null&&token.length()<=100){
            String key=hash(token);guest=guests.get(key);
            if(guest==null&&jdbc!=null){
                try{var rows=jdbc.query("SELECT id,expires_at FROM guest_identities WHERE token_hash=?",(rs,i)->new Guest(rs.getObject("id",UUID.class),rs.getTimestamp("expires_at").toInstant()),key);
                    if(!rows.isEmpty()){guest=rows.getFirst();guests.put(key,guest);}}
                catch(RuntimeException e){LoggerFactory.getLogger(getClass()).warn("Guest identity lookup failed",e);}
            }
        }
        if(guest==null||!clock.instant().isBefore(guest.expiresAt()))throw new GameException(HttpStatus.UNAUTHORIZED,"GUEST_IDENTITY_EXPIRED","Your guest identity has expired. Please try again.");
        return guest;
    }
    @Scheduled(fixedDelay=60000) public void cleanup(){guests.entrySet().removeIf(e->!clock.instant().isBefore(e.getValue().expiresAt()));}
    private static String hash(String token){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
