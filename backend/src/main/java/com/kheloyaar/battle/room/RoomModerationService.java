package com.kheloyaar.battle.room;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.player.PlayerSessionService;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.*;
import org.springframework.stereotype.Service;

@Service
public class RoomModerationService {
    /** Trusted Java header, never accepted from a client's native STOMP headers. */
    public record RemovalDelivery(UUID playerId,String roomCode,UUID roomId) {}
    public record Event(String type,String roomCode,UUID roomId,String gameType,long version,Instant timestamp,Object state,Object data) {}
    private final RoomSupport rooms;private final PlayerSessionService sessions;private final SimpMessagingTemplate messaging;private final Clock clock;
    public RoomModerationService(RoomSupport rooms,PlayerSessionService sessions,SimpMessagingTemplate messaging,Clock clock){this.rooms=rooms;this.sessions=sessions;this.messaging=messaging;this.clock=clock;}
    public void kickPlayer(String code,Session actor,UUID targetId){
        sessions.verify(actor);var entry=rooms.managed(code);var r=entry.room();
        synchronized(r){
            if(!rooms.current(entry)||!code.equals(actor.roomCode()))throw GameException.denied();
            r.access().requireMembership(actor.playerId());var host=r.members().get(actor.playerId());
            if(host==null||host.left||!actor.playerId().equals(r.host()))throw GameException.denied();
            if(!r.inLobby())throw new GameException(HttpStatus.CONFLICT,"NOT_IN_LOBBY","Players can only be removed while the room is in the lobby.");
            if(targetId==null||targetId.equals(r.host()))throw GameException.bad("INVALID_TARGET","The host cannot remove themselves.");
            var target=r.members().get(targetId);
            if(target==null||target.left)throw new GameException(HttpStatus.NOT_FOUND,"PLAYER_NOT_FOUND","That player is no longer in this room.");
            r.access().remove(target.id,target.guestId);r.members().remove(targetId);
            target.ready=false;target.left=true;target.sockets.clear();target.disconnectedAt=clock.instant();
            entry.rosterChanged().run();long version=r.advanceVersion();var now=clock.instant();
            var privateData=Map.of("playerId",target.id,"reason","HOST_KICKED","message","You have been removed from the room by the host.");
            var headers=SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);headers.setHeader("roomRemoval",new RemovalDelivery(target.id,code,r.access().roomId));headers.setLeaveMutable(true);
            messaging.convertAndSendToUser(target.id.toString(),"/queue/game-events",new Event("REMOVED_FROM_ROOM",code,r.access().roomId,r.gameType(),version,now,null,privateData),headers.getMessageHeaders());
            var data=Map.of("playerId",target.id,"playerName",target.name,"kickedBy",actor.playerId());var snapshot=entry.snapshot().get();
            messaging.convertAndSend("/topic/rooms/"+code,new Event("PLAYER_KICKED",code,r.access().roomId,r.gameType(),version,now,snapshot,data));
            messaging.convertAndSend("/topic/rooms/"+code,new Event("ROOM_UPDATED",code,r.access().roomId,r.gameType(),version,now,snapshot,null));
        }
    }
}
