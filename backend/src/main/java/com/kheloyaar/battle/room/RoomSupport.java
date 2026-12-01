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
    public synchronized void release(String code) { codes.remove(code); }
    public static String name(String name) {
        String clean=Normalizer.normalize(name==null?"":name.trim(),Normalizer.Form.NFC);
        if (clean.isEmpty() || clean.length()>24 || !clean.matches("[\\p{L}\\p{M}\\p{N} '\\-]+"))
            throw GameException.bad("INVALID_NAME","Use 1–24 letters, numbers, spaces, apostrophes or hyphens.");
        return clean;
    }
    public static void avatar(String avatar) {
        if (avatar==null || !Set.of("lotus","flute","diya","feather","sun","temple").contains(avatar))
            throw GameException.bad("INVALID_AVATAR","Choose one of the available avatars.");
    }
}
