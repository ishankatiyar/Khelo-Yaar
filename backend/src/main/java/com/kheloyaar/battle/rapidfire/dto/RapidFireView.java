package com.kheloyaar.battle.rapidfire.dto;
import com.kheloyaar.battle.game.*;
import com.kheloyaar.battle.rapidfire.model.RapidFireSettings;
import com.kheloyaar.battle.room.*;
import java.time.*;
import java.util.*;

public record RapidFireView(String gameType,String roomCode,UUID gameId,GameState state,long version,Instant serverTime,UUID hostId,
        RoomSettings settings,RapidFireSettings rapidFireSettings,List<GameView.PlayerView> players,int round,int questionNumber,Instant deadline,
        GameView.QuestionView question,List<UUID> contenders,List<UUID> winners,boolean resultsSaved,Map<UUID,Stats> statistics,long durationSeconds){
    public record Stats(int incorrectAnswers,int acceptedSubmissions,int questionsClosedWithoutSubmission,double averageResponseMs,int longestStreak,List<Integer> roundScores) {}
    public static RapidFireView of(Room r,Instant now){
        var v=GameView.of(r,now);
        var stats=new LinkedHashMap<UUID,Stats>();
        if(r.state==GameState.GAME_COMPLETED||r.state==GameState.CANCELLED)for(var p:r.players.values()){
            var attempts=r.attempts.stream().filter(a->a.playerId().equals(p.id)).toList();int streak=0,best=0;var rounds=new int[3];long total=0;
            for(var result:r.results){if(p.id.equals(result.winner())){streak++;best=Math.max(best,streak);rounds[result.round()-1]+=result.points();}else streak=0;}
            for(var a:attempts){var result=r.results.stream().filter(qr->qr.questionId().equals(a.questionId())).findFirst();if(result.isPresent())total+=Duration.between(result.get().openedAt(),a.acceptedAt()).toMillis();}
            stats.put(p.id,new Stats((int)attempts.stream().filter(a->!a.correct()).count(),attempts.size(),Math.max(0,r.results.size()-attempts.size()),attempts.isEmpty()?0:(double)total/attempts.size(),best,List.of(rounds[0],rounds[1],rounds[2])));
        }
        return new RapidFireView(r.gameType(),v.roomCode(),v.gameId(),v.state(),v.version(),v.serverTime(),v.hostId(),v.settings(),(RapidFireSettings)r.provider.settings(),v.players(),v.round(),v.questionNumber(),v.deadline(),v.question(),v.contenders(),v.winners(),v.resultsSaved(),Map.copyOf(stats),r.startedAt==null?0:Duration.between(r.startedAt,r.completedAt==null?now:r.completedAt).toSeconds());
    }
}
