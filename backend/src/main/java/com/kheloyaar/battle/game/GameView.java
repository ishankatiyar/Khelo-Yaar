package com.kheloyaar.battle.game;

import com.kheloyaar.battle.room.*;
import java.time.Instant;
import java.util.*;

/** Explicit allow-list DTOs prevent accidental answer disclosure. */
public record GameView(String roomCode,UUID gameId,GameState state,long version,Instant serverTime,
        UUID hostId,RoomSettings settings,List<PlayerView> players,int round,int questionNumber,
        Instant deadline,QuestionView question,List<UUID> contenders,List<UUID> winners,boolean resultsSaved) {
    public record PlayerView(UUID id,String name,String avatar,boolean connected,boolean ready,boolean left,int score,int rank,int correctAnswers,int questionsWon) {}
    public record OptionView(UUID id,String text) {}
    public record QuestionView(UUID id,String text,String category,String difficulty,String language,List<OptionView> options,
            Instant startedAt,Instant deadline,UUID correctOptionId,UUID winnerId,String explanation,String sourceTitle,String sourceAuthor,String sourceReference,String rightsStatus) {}
    public static GameView of(Room r,Instant now) {
        var sorted=r.players.values().stream().sorted(Comparator.comparingInt((com.kheloyaar.battle.player.Player p)->p.score).reversed().thenComparing(p->p.joinedAt)).toList();
        var players=sorted.stream().map(p->new PlayerView(p.id,p.name,p.avatar,p.connected(),p.ready,p.left,p.score,
                1+(int)sorted.stream().filter(other->other.score>p.score).count(),p.wins,p.wins)).toList();
        QuestionView question=null;
        if(r.question!=null) {
            boolean reveal=r.state==GameState.QUESTION_REVEAL || r.state==GameState.GAME_COMPLETED;
            var q=r.question;
            question=new QuestionView(q.id(),q.text(),q.category(),q.difficulty(),q.language(),q.options().stream().map(o->new OptionView(o.id(),o.text())).toList(),
                    r.openedAt,r.openedAt.plusSeconds(r.settings.questionSeconds()),
                    reveal?q.options().stream().filter(o->o.correct()).findFirst().orElseThrow().id():null,
                    reveal?r.questionWinner:null,reveal?q.explanation():null,reveal?q.sourceTitle():null,reveal?q.sourceAuthor():null,reveal?q.sourceReference():null,reveal?q.rightsStatus():null);
        }
        return new GameView(r.code,r.gameId,r.state,r.version,now,r.hostId,r.settings,players,r.round,r.questionNumber,r.deadline,question,List.copyOf(r.contenders),List.copyOf(r.winners),r.persisted);
    }
}
