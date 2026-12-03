package com.kheloyaar.battle.room;
import com.kheloyaar.battle.common.GameException;
import java.util.*;
import org.springframework.http.HttpStatus;

/** Room-instance restrictions. Read/write only under the owning room's monitor. */
public final class RoomAccess {
    public final UUID roomId=UUID.randomUUID();
    private final Set<UUID> kickedGuests=new HashSet<>(),kickedPlayers=new HashSet<>();
    public void remove(UUID playerId,UUID guestId){kickedPlayers.add(playerId);kickedGuests.add(guestId);}
    public void requireMembership(UUID playerId){if(kickedPlayers.contains(playerId))throw removed();}
    public void requireJoin(UUID guestId){if(guestId!=null&&kickedGuests.contains(guestId))throw removed();}
    public boolean wasRemoved(UUID playerId){return kickedPlayers.contains(playerId);}
    public static GameException removed(){return new GameException(HttpStatus.FORBIDDEN,"ROOM_REMOVED","You have been removed from this room by the host.");}
}
