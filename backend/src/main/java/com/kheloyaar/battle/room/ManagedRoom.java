package com.kheloyaar.battle.room;
import com.kheloyaar.battle.player.Player;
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
}
