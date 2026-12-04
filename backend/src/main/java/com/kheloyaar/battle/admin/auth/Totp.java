package com.kheloyaar.battle.admin.auth;

import java.nio.ByteBuffer;
import java.security.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** RFC 6238 time-based one-time passwords (HMAC-SHA1, 30-second steps, 6 digits) with RFC 4648 Base32. */
public final class Totp {
    public static final int STEP_SECONDS = 30, DIGITS = 6;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private Totp() {}

    public static byte[] newSecret(SecureRandom random) { var bytes = new byte[20]; random.nextBytes(bytes); return bytes; }

    public static String code(byte[] secret, long step) {
        try {
            var mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int offset = hash[hash.length - 1] & 0xf;
            int binary = ((hash[offset] & 0x7f) << 24) | ((hash[offset + 1] & 0xff) << 16) | ((hash[offset + 2] & 0xff) << 8) | (hash[offset + 3] & 0xff);
            return String.format("%0" + DIGITS + "d", binary % 1_000_000);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    /**
     * Returns the matched time step (allowing one step of clock drift either way), or -1. Callers must reject a
     * step at or below the last accepted one so a code cannot be replayed.
     */
    public static long verify(byte[] secret, String code, long epochSeconds) {
        if (code == null || !code.matches("\\d{6}")) return -1;
        long current = epochSeconds / STEP_SECONDS;
        for (long step = current - 1; step <= current + 1; step++)
            if (MessageDigest.isEqual(code(secret, step).getBytes(), code.getBytes())) return step;
        return -1;
    }

    public static String base32(byte[] data) {
        var out = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff); bits += 8;
            while (bits >= 5) { out.append(ALPHABET.charAt((buffer >> (bits - 5)) & 31)); bits -= 5; }
        }
        if (bits > 0) out.append(ALPHABET.charAt((buffer << (5 - bits)) & 31));
        return out.toString();
    }

    public static byte[] fromBase32(String text) {
        var clean = text.replace("=", "").replace(" ", "").toUpperCase();
        var out = new java.io.ByteArrayOutputStream();
        int buffer = 0, bits = 0;
        for (char c : clean.toCharArray()) {
            int value = ALPHABET.indexOf(c);
            if (value < 0) throw new IllegalArgumentException("Invalid Base32");
            buffer = (buffer << 5) | value; bits += 5;
            if (bits >= 8) { out.write((buffer >> (bits - 8)) & 0xff); bits -= 8; }
        }
        return out.toByteArray();
    }
}
