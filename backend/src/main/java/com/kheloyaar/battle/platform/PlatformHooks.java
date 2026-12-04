package com.kheloyaar.battle.platform;

import com.kheloyaar.battle.player.Player;
import com.kheloyaar.battle.room.ManagedRoom;
import java.time.Instant;
import java.util.*;

/**
 * Integration point between the game engines and platform concerns (availability, bans, runtime limits,
 * analytics). Engines call these hooks while holding their room monitor; implementations must be fast,
 * non-blocking and must never call back into a room. {@link #NONE} keeps engines usable without a platform
 * (unit tests, tools).
 */
public interface PlatformHooks {
    PlatformHooks NONE = new PlatformHooks() {};

    // --- Enforcement: throw GameException to reject. ---
    /** A new room is about to be created. {@code settings} is the game's own settings object. */
    default void beforeCreate(String gameType, UUID guestId, Object settings) {}
    default void beforeJoin(String gameType, UUID guestId) {}
    default void beforeSettings(String gameType, Object settings) {}
    default void beforeStart(String gameType, Collection<Player> players) {}
    /** A member's socket is connecting (initial connection or reconnection). */
    default void beforeConnect(String gameType, Player player) {}

    // --- Runtime-adjustable limits (fall back to deployment configuration). ---
    default int reconnectSeconds(int configured) { return configured; }
    default int emptyRoomSeconds(int configured) { return configured; }
    default int roomIdleSeconds(int configured) { return configured; }

    // --- Lifecycle notifications (fire-and-forget). ---
    default void roomCreated(ManagedRoom room, Player host) {}
    default void playerJoined(ManagedRoom room, Player player) {}
    default void playerLeft(ManagedRoom room, Player player) {}
    default void playerConnected(ManagedRoom room, Player player, boolean reconnect) {}
    default void playerDisconnected(ManagedRoom room, Player player) {}
    default void matchStarted(ManagedRoom room, UUID matchId, boolean rematch) {}
    /** outcome is COMPLETED, CANCELLED or ABANDONED. */
    default void matchEnded(ManagedRoom room, UUID matchId, String outcome, String reason, Instant startedAt) {}
    default void roomClosed(ManagedRoom room, String reason) {}
    default void scheduledStepFailed(ManagedRoom room) {}
}
