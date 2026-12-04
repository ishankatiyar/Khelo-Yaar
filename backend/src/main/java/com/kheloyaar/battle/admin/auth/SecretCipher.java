package com.kheloyaar.battle.admin.auth;

import com.kheloyaar.battle.common.GameException;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** AES-256-GCM for small secrets at rest (the TOTP seed). The key comes only from deployment configuration. */
@Component
public class SecretCipher {
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public SecretCipher(AdminProperties properties) {
        SecretKeySpec parsed = null;
        if (properties.dataKey() != null && !properties.dataKey().isBlank()) {
            byte[] raw = Base64.getDecoder().decode(properties.dataKey().strip());
            if (raw.length != 32) throw new IllegalStateException("ADMIN_DATA_KEY must be 32 random bytes encoded as base64");
            parsed = new SecretKeySpec(raw, "AES");
        }
        key = parsed;
    }

    public boolean configured() { return key != null; }

    public String encrypt(byte[] plain) {
        require();
        try {
            byte[] iv = new byte[12]; random.nextBytes(iv);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] sealed = cipher.doFinal(plain);
            return "v1:" + Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array());
        } catch (Exception e) { throw new IllegalStateException("Secret encryption failed", e); }
    }

    public byte[] decrypt(String stored) {
        require();
        if (stored == null || !stored.startsWith("v1:")) throw new IllegalStateException("Unsupported secret format");
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(3));
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
            return cipher.doFinal(all, 12, all.length - 12);
        } catch (Exception e) { throw new IllegalStateException("Secret decryption failed (was ADMIN_DATA_KEY changed?)", e); }
    }

    private void require() {
        if (key == null) throw new GameException(HttpStatus.CONFLICT, "DATA_KEY_MISSING",
                "Two-factor authentication needs ADMIN_DATA_KEY to be configured on the backend.");
    }
}
