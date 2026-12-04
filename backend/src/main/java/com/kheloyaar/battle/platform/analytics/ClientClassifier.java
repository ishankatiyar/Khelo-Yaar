package com.kheloyaar.battle.platform.analytics;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Coarse, privacy-preserving request classification. Only a device class, a browser family and a referring host are
 * derived; the raw User-Agent, full referrer URL and IP address are never stored.
 */
public final class ClientClassifier {
    private static final Pattern PATH = Pattern.compile("^/[a-z0-9/-]{0,99}$");
    private static final Pattern ROOM_SEGMENT = Pattern.compile("/room/[A-Za-z0-9]{6}(?=/|$)");
    private ClientClassifier() {}

    public static String device(String ua) {
        if (ua == null) return "unknown";
        String s = ua.toLowerCase(Locale.ROOT);
        if (s.contains("bot") || s.contains("spider") || s.contains("crawl") || s.contains("headless")) return "bot";
        if (s.contains("ipad") || s.contains("tablet") || (s.contains("android") && !s.contains("mobile"))) return "tablet";
        if (s.contains("mobi") || s.contains("iphone") || s.contains("android")) return "mobile";
        return "desktop";
    }

    public static String browser(String ua) {
        if (ua == null) return "Other";
        if (ua.contains("Edg/")) return "Edge";
        if (ua.contains("OPR/") || ua.contains("Opera")) return "Opera";
        if (ua.contains("SamsungBrowser")) return "Samsung Internet";
        if (ua.contains("Firefox/") || ua.contains("FxiOS")) return "Firefox";
        if (ua.contains("Chrome/") || ua.contains("CriOS")) return "Chrome";
        if (ua.contains("Safari/")) return "Safari";
        return "Other";
    }

    /** Referring host only; same-site navigation and unparsable values become null. */
    public static String referrerHost(String referrer, String ownHost) {
        if (referrer == null || referrer.isBlank() || referrer.length() > 500) return null;
        try {
            String host = URI.create(referrer).getHost();
            if (host == null) return null;
            host = host.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
            if (ownHost != null && host.equals(ownHost.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", ""))) return null;
            return host.length() > 100 ? host.substring(0, 100) : host;
        } catch (RuntimeException e) { return null; }
    }

    /** A route template (room codes replaced) so paths cannot carry identifiers or query strings. */
    public static String path(String path) {
        if (path == null || path.isEmpty()) return null;
        String clean = ROOM_SEGMENT.matcher(path.split("[?#]", 2)[0]).replaceAll("/room/code").toLowerCase(Locale.ROOT);
        return PATH.matcher(clean).matches() ? clean.replace("/room/code", "/room/:code") : null;
    }

    public static String token(String value, int max) {
        if (value == null) return null;
        String clean = value.toLowerCase(Locale.ROOT).strip();
        return clean.matches("[a-z0-9_.-]{1," + max + "}") ? clean : null;
    }
}
