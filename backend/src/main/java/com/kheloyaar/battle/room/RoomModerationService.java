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
            notifyRemoval(r,target.id,version,"HOST_KICKED","You have been removed from the room by the host.");
            var data=Map.of("playerId",target.id,"playerName",target.name,"kickedBy",actor.playerId());var snapshot=entry.snapshot().get();
            messaging.convertAndSend("/topic/rooms/"+code,new Event("PLAYER_KICKED",code,r.access().roomId,r.gameType(),version,now,snapshot,data));
            messaging.convertAndSend("/topic/rooms/"+code,new Event("ROOM_UPDATED",code,r.access().roomId,r.gameType(),version,now,snapshot,null));
        }
    }
    /**
     * Private, server-authored removal notice. Carries the trusted {@link RemovalDelivery} header so it is still
     * delivered after the player's room access (or the whole room) has been revoked.
     */
    public void notifyRemoval(ManagedRoom r,UUID playerId,long version,String reason,String message){
        var headers=SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);headers.setHeader("roomRemoval",new RemovalDelivery(playerId,r.roomCode(),r.access().roomId));headers.setLeaveMutable(true);
        var data=Map.of("playerId",playerId,"reason",reason,"message",message);
        messaging.convertAndSendToUser(playerId.toString(),"/queue/game-events",new Event("REMOVED_FROM_ROOM",r.roomCode(),r.access().roomId,r.gameType(),version,clock.instant(),null,data),headers.getMessageHeaders());
    }
}
