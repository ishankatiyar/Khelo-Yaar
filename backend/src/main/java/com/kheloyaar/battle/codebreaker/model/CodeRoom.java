package com.kheloyaar.battle.codebreaker.model;
import com.kheloyaar.battle.player.Player;
import com.kheloyaar.battle.room.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ScheduledFuture;
/** Internal aggregate. Never serialize this object. All access is under its monitor. */
public final class CodeRoom implements ManagedRoom {
    public enum Phase { WAITING_FOR_PLAYERS,LOBBY,SECRET_CODE_SELECTION,COUNTDOWN,IN_PROGRESS,FINAL_GUESS,PAUSED,COMPLETED,CANCELLED;
        public boolean lobby(){return this==WAITING_FOR_PLAYERS||this==LOBBY;} public boolean terminal(){return this==COMPLETED||this==CANCELLED;}}
    public record Guess(UUID id,int turn,String code,int exact,int misplaced,String status,Instant submittedAt,long responseMillis){}
    public record Submission(UUID gameId,UUID turnId,UUID submissionId,long expectedVersion,String code){}
    public static final class Match {
        public final UUID id=UUID.randomUUID();public final List<UUID> players;public final UUID starter;public final Instant startedAt;
        public final Map<UUID,String> secrets=new HashMap<>();public final Set<UUID> generated=new HashSet<>();
        public final Map<UUID,List<Guess>> history=new LinkedHashMap<>();public final Map<UUID,Integer> timeouts=new HashMap<>();
        public final Map<UUID,Long> pauseRemaining=new HashMap<>();public final Map<String,Submission> accepted=new HashMap<>();
        public UUID active,turnId,potentialWinner,winner;public Instant openedAt,completedAt;public String reason;public boolean saved;
        public Match(List<UUID> players,UUID starter,Instant now,int grace){this.players=players;this.starter=starter;this.active=starter;this.startedAt=now;for(UUID id:players){history.put(id,new ArrayList<>());timeouts.put(id,0);pauseRemaining.put(id,grace*1000L);}}
        public UUID opponent(UUID id){return players.get(0).equals(id)?players.get(1):players.get(0);}
    }
    public final String code;public final Instant created;public Instant activity,deadline,pausedAt;
    public final RoomAccess access=new RoomAccess();public final Map<UUID,Player> players=new LinkedHashMap<>();public final Set<UUID> rematchVotes=new HashSet<>();
    public final Map<UUID,Instant> pauseEnds=new HashMap<>();public CodeSettings settings;public Phase phase=Phase.WAITING_FOR_PLAYERS,resumePhase;
    public UUID hostId,lastStarter;public long version,generation,remainingMillis;public int matchesStarted;public ScheduledFuture<?> timer;public Match match;
    public CodeRoom(String code,CodeSettings settings,Instant now){this.code=code;this.settings=settings;created=now;activity=now;}
    public String roomCode(){return code;}public String gameType(){return "CODE_BREAKER";}public UUID host(){return hostId;}public boolean inLobby(){return phase.lobby();}
    public Map<UUID,Player> members(){return players;}public RoomAccess access(){return access;}public long advanceVersion(){return ++version;}
    public String phase(){return inLobby()?"LOBBY":phase.terminal()?"FINISHED":"PLAYING";}public String statusName(){return phase.name();}
    public UUID currentMatchId(){return match==null?null:match.id;}public Instant createdAt(){return created;}public Instant lastActivityAt(){return activity;}
    public Instant matchStartedAt(){return match==null?null:match.startedAt;}public int capacity(){return 2;}public Object settingsSnapshot(){return settings;}
    public String progress(){return match==null?null:match.history.values().stream().mapToInt(List::size).sum()+" turns consumed";}
}
