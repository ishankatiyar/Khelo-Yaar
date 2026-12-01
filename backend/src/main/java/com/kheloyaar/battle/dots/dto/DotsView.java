package com.kheloyaar.battle.dots.dto;

import com.kheloyaar.battle.dots.model.*;
import java.time.*;
import java.util.*;

public record DotsView(String gameType,String roomCode,UUID gameId,long version,Instant serverTime,
        DotsRoom.Status status,UUID hostId,DotsSettings settings,List<PlayerView> players,
        int[][] horizontalEdges,int[][] verticalEdges,int[][] boxOwners,UUID currentPlayerId,
        int moveCount,int totalBoxes,int claimedBoxes,Instant deadline,Instant reconnectDeadline,
        Instant startedAt,Instant completedAt,long durationSeconds,UUID winnerId,String completionReason,
        DotsRoom.LastMove lastMove,List<UUID> rematchVotes,boolean resultsSaved) {
    public record PlayerView(UUID id,String name,String avatar,int seat,boolean connected,boolean ready,boolean left,
            int score,int moves,int doubleBoxes,int bestStreak,int timeouts) {}
    public static DotsView of(DotsRoom room,Instant now,int graceSeconds) {
        var m=room.match;var board=m==null?null:m.board;
        var ids=m==null?new ArrayList<>(room.players.keySet()):m.players;
        var players=new ArrayList<PlayerView>();
        for (var p:room.players.values()) {
            int i=ids.indexOf(p.id);
            players.add(new PlayerView(p.id,p.name,p.avatar,i+1,p.connected(),p.ready,p.left,
                    board==null?0:board.scores()[i],board==null?0:board.moves()[i],board==null?0:board.doubles()[i],board==null?0:board.bestStreaks()[i],m==null?0:m.timeouts[i]));
        }
        Instant reconnect=room.players.values().stream().filter(p->!p.left&&!p.connected()&&p.disconnectedAt!=null)
                .map(p->p.disconnectedAt.plusSeconds(graceSeconds)).min(Instant::compareTo).orElse(null);
        return new DotsView("DOTS_AND_BOXES",room.code,m==null?null:m.id,room.version,now,room.status,room.hostId,room.settings,List.copyOf(players),
                board==null?null:board.horizontal(),board==null?null:board.vertical(),board==null?null:board.owners(),
                board==null||room.status.terminal()?null:ids.get(board.current()-1),board==null?0:board.moveCount(),(room.settings.rows()-1)*(room.settings.columns()-1),board==null?0:board.claimed(),room.deadline,reconnect,
                m==null?null:m.startedAt,m==null?null:m.completedAt,m==null?0:Duration.between(m.startedAt,m.completedAt==null?now:m.completedAt).toSeconds(),
                m==null?null:m.winnerId,m==null?null:m.reason,m==null?null:m.lastMove,List.copyOf(room.rematchVotes),m!=null&&m.saved);
    }
}
