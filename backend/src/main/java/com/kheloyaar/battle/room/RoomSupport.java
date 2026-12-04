package com.kheloyaar.battle.room;

import com.kheloyaar.battle.common.GameException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Shared invitation namespace and guest-profile validation for all games. */
@Component
public class RoomSupport {
    private final SecureRandom random = new SecureRandom();
    private final Set<String> codes = new HashSet<>();
    public record Entry(ManagedRoom room,Runnable rosterChanged,java.util.function.Supplier<Object> snapshot) {}
    private final java.util.Map<String,Entry> managed=new java.util.concurrent.ConcurrentHashMap<>();
    public void attach(ManagedRoom room,Runnable rosterChanged,java.util.function.Supplier<Object> snapshot){if(managed.putIfAbsent(room.roomCode(),new Entry(room,rosterChanged,snapshot))!=null)throw new IllegalStateException("Room already registered");}
    public Entry managed(String code){var entry=managed.get(code);if(entry==null)throw GameException.missing();return entry;}
    public boolean current(Entry entry){return managed.get(entry.room().roomCode())==entry;}
    /** Snapshot of every live room across all games (monitoring only; lock each room before reading it). */
    public java.util.List<Entry> entries(){return java.util.List.copyOf(managed.values());}
    public java.util.Optional<Entry> find(String code){return java.util.Optional.ofNullable(code==null?null:managed.get(code));}
    public synchronized String reserve(int limit) {
        if (codes.size() >= limit) throw new GameException(HttpStatus.SERVICE_UNAVAILABLE,"ROOM_LIMIT","The arcade is full. Try again shortly.");
        String code;
        do {
            var value = new StringBuilder();
            for (int i=0;i<6;i++) value.append("ABCDEFGHJKLMNPQRSTUVWXYZ23456789".charAt(random.nextInt(32)));
            code=value.toString();
        } while (!codes.add(code));
        return code;
    }
    public synchronized void release(String code) { codes.remove(code);managed.remove(code); }
    public static String name(String name) {
        String clean=Normalizer.normalize(name==null?"":name.trim(),Normalizer.Form.NFC);
        if (clean.isEmpty() || clean.length()>24 || !clean.matches("[\\p{L}\\p{M}\\p{N} '\\-]+"))
            throw GameException.bad("INVALID_NAME","Use 1–24 letters, numbers, spaces, apostrophes or hyphens.");
        return clean;
    }
    public static void avatar(String avatar) {
        if (avatar==null || !Set.of("lotus","flute","diya","feather","sun","temple","pi","compass","abacus","calculator","ruler","cube","bolt","spark","flame","comet","circuit","medal").contains(avatar))
            throw GameException.bad("INVALID_AVATAR","Choose one of the available avatars.");
    }
}
