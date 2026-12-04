package com.kheloyaar.battle.platform;

import com.kheloyaar.battle.common.GameException;
import java.time.ZoneId;
import java.util.*;

/**
 * Operational settings the platform genuinely applies at runtime. Every numeric value must come from its
 * option list; anything else is rejected. Secrets, credentials and environment variables are never here.
 */
public record PlatformSettings(boolean maintenanceMode, String maintenanceMessage, boolean feedbackEnabled,
        boolean announcementsEnabled, boolean adsEnabled, int reconnectGraceSeconds, int emptyRoomSeconds,
        int roomIdleSeconds, int maxRoomCapacity, int analyticsRetentionDays, String displayTimezone) {

    public static final List<Integer> RECONNECT_OPTIONS = List.of(30, 45, 60, 90, 120, 180, 300);
    public static final List<Integer> EMPTY_ROOM_OPTIONS = List.of(60, 120, 300, 600, 900, 1800);
    public static final List<Integer> IDLE_OPTIONS = List.of(600, 900, 1800, 3600, 7200);
    public static final List<Integer> CAPACITY_OPTIONS = List.of(2, 4, 6, 8, 10, 12, 15, 20);
    public static final List<Integer> RETENTION_OPTIONS = List.of(30, 90, 180, 365, 395, 730);
    public static final List<String> TIMEZONES = List.of("Asia/Kolkata", "UTC", "Asia/Dubai", "Asia/Singapore", "Europe/London", "America/New_York", "America/Los_Angeles", "Australia/Sydney");
    public static final String DEFAULT_MAINTENANCE_MESSAGE = "Khelo Yaar is getting a quick tune-up. New rooms are paused; matches already in progress can finish.";

    public static PlatformSettings defaults(int reconnect, int empty, int idle, int capacity) {
        return new PlatformSettings(false, DEFAULT_MAINTENANCE_MESSAGE, true, true, false,
                nearest(RECONNECT_OPTIONS, reconnect), nearest(EMPTY_ROOM_OPTIONS, empty), nearest(IDLE_OPTIONS, idle),
                nearest(CAPACITY_OPTIONS, Math.min(20, capacity)), 395, "Asia/Kolkata");
    }

    /** Picks the closest permitted option so deployment values outside the list still map to something valid. */
    static int nearest(List<Integer> options, int value) {
        return options.stream().min(Comparator.comparingInt(o -> Math.abs(o - value))).orElseThrow();
    }

    public PlatformSettings validated() {
        String message = maintenanceMessage == null ? "" : maintenanceMessage.strip();
        if (message.isEmpty()) message = DEFAULT_MAINTENANCE_MESSAGE;
        if (message.length() > 240 || message.chars().anyMatch(c -> c < 0x20 && c != '\n'))
            throw GameException.bad("INVALID_SETTINGS", "The maintenance message must be plain text of at most 240 characters.");
        require(RECONNECT_OPTIONS, reconnectGraceSeconds, "reconnect grace period");
        require(EMPTY_ROOM_OPTIONS, emptyRoomSeconds, "empty-room expiry");
        require(IDLE_OPTIONS, roomIdleSeconds, "idle-room expiry");
        require(CAPACITY_OPTIONS, maxRoomCapacity, "maximum room capacity");
        require(RETENTION_OPTIONS, analyticsRetentionDays, "analytics retention");
        if (displayTimezone == null || !TIMEZONES.contains(displayTimezone))
            throw GameException.bad("INVALID_SETTINGS", "Choose one of the supported display timezones.");
        ZoneId.of(displayTimezone);
        return new PlatformSettings(maintenanceMode, message, feedbackEnabled, announcementsEnabled, adsEnabled,
                reconnectGraceSeconds, emptyRoomSeconds, roomIdleSeconds, maxRoomCapacity, analyticsRetentionDays, displayTimezone);
    }

    private static void require(List<Integer> options, int value, String label) {
        if (!options.contains(value)) throw GameException.bad("INVALID_SETTINGS", "Choose a supported " + label + ".");
    }

    public static Map<String,Object> options() {
        var map = new LinkedHashMap<String,Object>();
        map.put("reconnectGraceSeconds", RECONNECT_OPTIONS);
        map.put("emptyRoomSeconds", EMPTY_ROOM_OPTIONS);
        map.put("roomIdleSeconds", IDLE_OPTIONS);
        map.put("maxRoomCapacity", CAPACITY_OPTIONS);
        map.put("analyticsRetentionDays", RETENTION_OPTIONS);
        map.put("displayTimezone", TIMEZONES);
        return map;
    }
}
