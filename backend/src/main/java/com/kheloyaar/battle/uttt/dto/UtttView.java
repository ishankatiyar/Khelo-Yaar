package com.kheloyaar.battle.uttt.dto;

import com.kheloyaar.battle.uttt.model.*;
import java.time.*;
import java.util.*;

public record UtttView(String gameType,String roomCode,UUID gameId,long version,Instant serverTime,
        UtttRoom.Status status,UUID hostId,UtttSettings settings,List<PlayerView> players,
        int[][] cells,int[] microStatus,Integer forcedBoard,UUID currentPlayerId,
        int moveCount,Instant deadline,Instant reconnectDeadline,
        Instant startedAt,Instant completedAt,long durationSeconds,UUID winnerId,String completionReason,
        int[] winningLine,UtttRoom.LastMove lastMove,List<UUID> rematchVotes,boolean resultsSaved) {
    public record PlayerView(UUID id,String name,String avatar,int seat,boolean connected,boolean ready,boolean left,
            int microBoardsWon,int moves,int timeouts) {}
    public static UtttView of(UtttRoom room,Instant now,int graceSeconds) {
        var m=room.match;var board=m==null?null:m.board;
        var ids=m==null?new ArrayList<>(room.players.keySet()):m.players;
        var players=new ArrayList<PlayerView>();
        for (var p:room.players.values()) {
            int i=ids.indexOf(p.id);
            players.add(new PlayerView(p.id,p.name,p.avatar,i+1,p.connected(),p.ready,p.left,
                    board==null?0:board.microWins()[i],board==null?0:board.moves()[i],m==null?0:m.timeouts[i]));
        }
        Instant reconnect=room.players.values().stream().filter(p->!p.left&&!p.connected()&&p.disconnectedAt!=null)
                .map(p->p.disconnectedAt.plusSeconds(graceSeconds)).min(Instant::compareTo).orElse(null);
        return new UtttView("ULTIMATE_TIC_TAC_TOE",room.code,m==null?null:m.id,room.version,now,room.status,room.hostId,room.settings,List.copyOf(players),
                board==null?null:board.cells(),board==null?null:board.microStatus(),
                board==null||room.status.terminal()?null:(board.forcedBoard()==-1?null:board.forcedBoard()),
                board==null||room.status.terminal()?null:ids.get(board.current()-1),board==null?0:board.moveCount(),room.deadline,reconnect,
                m==null?null:m.startedAt,m==null?null:m.completedAt,m==null?0:Duration.between(m.startedAt,m.completedAt==null?now:m.completedAt).toSeconds(),
                m==null?null:m.winnerId,m==null?null:m.reason,board==null?null:board.winningLine(),m==null?null:m.lastMove,List.copyOf(room.rematchVotes),m!=null&&m.saved);
    }
}
