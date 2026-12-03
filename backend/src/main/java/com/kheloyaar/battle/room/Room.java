package com.kheloyaar.battle.room;

import com.kheloyaar.battle.game.GameState;
import com.kheloyaar.battle.player.Player;
import com.kheloyaar.battle.question.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ScheduledFuture;

/** Aggregate lock: all reads, commands, expiry callbacks and publication synchronize on this object. */
public class Room implements ManagedRoom {
    public final RoomAccess access=new RoomAccess();
    public String roomCode(){return code;}
    public UUID host(){return hostId;}
    public boolean inLobby(){return state==GameState.WAITING_FOR_PLAYERS;}
    public Map<UUID,Player> members(){return players;}
    public RoomAccess access(){return access;}
    public long advanceVersion(){return ++version;}
    public final String code;
    public final Map<UUID,Player> players=new LinkedHashMap<>();
    public RoomSettings settings;
    public com.kheloyaar.battle.game.QuizQuestionProvider provider;
    public Instant completedAt;
    public String gameType(){return provider==null?"BHAJAN_BATTLE":provider.gameType();}
    public UUID hostId;
    public GameState state=GameState.WAITING_FOR_PLAYERS;
    public long version;
    public long timerGeneration;
    public long acceptanceOrder;
    public Instant lastActivity;
    public Instant deadline;
    public Instant openedAt;
    public Instant startedAt;
    public UUID gameId;
    public QuestionService.Deck deck;
    public Question question;
    public int round;
    public int questionNumber;
    public int tieIndex;
    public final Set<UUID> contenders=new HashSet<>();
    public final List<UUID> winners=new ArrayList<>();
    public UUID questionWinner;
    public final Map<UUID,Attempt> currentAttempts=new HashMap<>();
    public final Map<String,Attempt> submissions=new HashMap<>();
    public final List<Attempt> attempts=new ArrayList<>();
    public final List<QuestionResult> results=new ArrayList<>();
    public ScheduledFuture<?> timer;
    public boolean persisted;
    public Room(String code,RoomSettings settings,Instant now) {this.code=code;this.settings=settings;lastActivity=now;}
    public void transition(GameState next) {
        if(!state.canTransitionTo(next)) throw new IllegalStateException("Invalid game transition: "+state+" -> "+next);
        state=next;
    }
    public record Attempt(UUID playerId,UUID questionId,UUID submissionId,UUID optionId,Instant acceptedAt,long order,boolean correct) {}
    public record QuestionResult(UUID questionId,int round,int number,UUID winner,int points,Instant openedAt,Instant closedAt) {}
}
