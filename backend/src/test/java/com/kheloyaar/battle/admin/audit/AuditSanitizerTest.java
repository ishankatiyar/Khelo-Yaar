package com.kheloyaar.battle.admin.audit;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AuditSanitizerTest {
    @Test @SuppressWarnings("unchecked")
    void credentialLikeKeysAreNeverStored() {
        var input = new LinkedHashMap<String,Object>();
        input.put("password", "x"); input.put("newPassword", "y"); input.put("passwordHash", "$2a$..."); input.put("token", "t");
        input.put("recoveryCodes", List.of("a")); input.put("code", "123456"); input.put("totpSecret", "s"); input.put("sessionCookie", "c");
        input.put("roomCode", "AB23CD"); input.put("status", "DISABLED"); input.put("nested", Map.of("apiKey", "k", "reason", "ok"));
        var clean = (Map<String,Object>) AuditService.sanitize(input);
        assertEquals(Set.of("roomCode", "status", "nested"), clean.keySet());
        assertEquals(Map.of("reason", "ok"), clean.get("nested"));
    }
}
