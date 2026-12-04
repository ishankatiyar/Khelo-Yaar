package com.kheloyaar.battle.room;
import com.kheloyaar.battle.player.Player;
import java.time.Instant;
import java.util.*;

/** A new game implements this contract and registers its snapshot/roster callbacks once. */
public interface ManagedRoom {
    String roomCode();
    String gameType();
    UUID host();
    boolean inLobby();
    Map<UUID,Player> members();
    RoomAccess access();
    long advanceVersion();

    // Read-only monitoring accessors (call while holding the room monitor). Defaults keep new games listable.
    /** LOBBY, PLAYING or FINISHED. */
    default String phase() { return inLobby() ? "LOBBY" : "PLAYING"; }
    default String statusName() { return phase(); }
    default UUID currentMatchId() { return null; }
    default Instant createdAt() { return null; }
    default Instant lastActivityAt() { return null; }
    default Instant matchStartedAt() { return null; }
    default int capacity() { return 0; }
    /** The game's own settings object; must not contain answers or other secrets. */
    default Object settingsSnapshot() { return null; }
    /** Human-readable progress (round, question or move number). Never discloses answers. */
    default String progress() { return null; }
}
