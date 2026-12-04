package com.kheloyaar.battle.dots.model;

import com.kheloyaar.battle.dots.engine.Board;
import com.kheloyaar.battle.player.Player;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ScheduledFuture;

/** All mutable fields are protected by this room's monitor. Room identity outlives matches. */
public class DotsRoom implements com.kheloyaar.battle.room.ManagedRoom {
    public final com.kheloyaar.battle.room.RoomAccess access=new com.kheloyaar.battle.room.RoomAccess();
    public String roomCode(){return code;}
    public String gameType(){return "DOTS_AND_BOXES";}
    public UUID host(){return hostId;}
    public boolean inLobby(){return status.lobby();}
    public Map<UUID,Player> members(){return players;}
    public com.kheloyaar.battle.room.RoomAccess access(){return access;}
    public long advanceVersion(){return ++version;}
    public String phase(){return status.lobby()?"LOBBY":status.terminal()?"FINISHED":"PLAYING";}
    public String statusName(){return status.name();}
    public UUID currentMatchId(){return match==null?null:match.id;}
    public Instant createdAt(){return createdAt;}
    public Instant lastActivityAt(){return activity;}
    public Instant matchStartedAt(){return match==null?null:match.startedAt;}
    public int capacity(){return 2;}
    public Object settingsSnapshot(){return settings;}
    public String progress(){return match==null?null:"Move "+match.board.moveCount()+" · boxes "+match.board.claimed()+"/"+(settings.rows()-1)*(settings.columns()-1);}
    public Instant createdAt;
    /** Matches started in this room (a value above zero before a start means the start is a rematch). */
    public int matchesStarted;
    public enum Status {
        WAITING_FOR_PLAYERS, READY, STARTING, IN_PROGRESS, PAUSED, COMPLETED, ABANDONED, CANCELLED;
        public boolean terminal() { return this==COMPLETED || this==ABANDONED || this==CANCELLED; }
        public boolean lobby() { return this==WAITING_FOR_PLAYERS || this==READY; }
        public boolean permits(Status next) {
            if (next==CANCELLED) return !terminal();
            return switch(this) {
                case WAITING_FOR_PLAYERS -> next==READY;
                case READY -> next==WAITING_FOR_PLAYERS || next==STARTING;
                case STARTING -> next==IN_PROGRESS || next==PAUSED || next==COMPLETED || next==ABANDONED;
                case IN_PROGRESS -> next==PAUSED || next==COMPLETED || next==ABANDONED;
                case PAUSED -> next==STARTING || next==IN_PROGRESS || next==COMPLETED || next==ABANDONED;
                case COMPLETED, ABANDONED, CANCELLED -> next==WAITING_FOR_PLAYERS;
            };
        }
    }
    public record Move(UUID gameId, Board.Orientation orientation, int row, int column, UUID clientMoveId, long expectedVersion) {}
    public record Accepted(UUID playerId, Move move) {}
    public record LastMove(UUID playerId, Board.Orientation orientation, int row, int column, UUID clientMoveId, List<Board.Box> boxes, boolean extraTurn) {}
    public static class Match {
        public final UUID id=UUID.randomUUID();
        public final List<UUID> players;
        public final Board board;
        public final Instant startedAt;
        public final Map<String,Accepted> accepted=new HashMap<>();
        public final int[] timeouts=new int[2], consecutiveTimeouts=new int[2];
        public Instant completedAt;
        public UUID winnerId;
        public String reason;
        public LastMove lastMove;
        public boolean saved;
        public Match(List<UUID> players, Board board, Instant now) { this.players=List.copyOf(players);this.board=board;startedAt=now; }
    }
    public final String code;
    public final LinkedHashMap<UUID,Player> players=new LinkedHashMap<>();
    public final Set<UUID> rematchVotes=new HashSet<>();
    public DotsSettings settings;
    public Status status=Status.WAITING_FOR_PLAYERS, resumeStatus;
    public UUID hostId, lastStarter;
    public Match match;
    public Instant activity, deadline;
    public long version, generation, remainingMillis;
    public ScheduledFuture<?> timer;
    public DotsRoom(String code,DotsSettings settings,Instant now) {this.code=code;this.settings=settings;activity=now;createdAt=now;}
    public void transition(Status next) { if (next==status) return;if(!status.permits(next))throw new IllegalStateException(status+" -> "+next);status=next; }
}
