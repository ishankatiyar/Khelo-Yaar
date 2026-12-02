package com.kheloyaar.battle.websocket;

import com.kheloyaar.battle.game.GameView;
import com.kheloyaar.battle.room.Room;
import java.time.*;
import java.util.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
public class GameEventPublisher {
    public record Event(String type,String roomCode,UUID gameId,long version,Instant timestamp,Object state,Object data) {}
    private final SimpMessagingTemplate messaging;
    private final Clock clock;
    public GameEventPublisher(SimpMessagingTemplate messaging,Clock clock) {this.messaging=messaging;this.clock=clock;}
    public void room(Room r,String type) {
        r.version++;
        messaging.convertAndSend("/topic/rooms/"+r.code,new Event(type,r.code,r.gameId,r.version,clock.instant(),r.provider==null?GameView.of(r,clock.instant()):com.kheloyaar.battle.maths.dto.MathsView.of(r,clock.instant()),null));
    }
    public void player(Room r,UUID player,String type,Object data) {
        messaging.convertAndSendToUser(player.toString(),"/queue/game-events",new Event(type,r.code,r.gameId,r.version,clock.instant(),null,data));
    }
}
