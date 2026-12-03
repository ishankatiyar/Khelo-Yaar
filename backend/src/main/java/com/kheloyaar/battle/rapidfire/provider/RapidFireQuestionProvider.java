package com.kheloyaar.battle.rapidfire.provider;

import com.kheloyaar.battle.game.QuizQuestionProvider;
import com.kheloyaar.battle.question.Question;
import com.kheloyaar.battle.question.QuestionService.Deck;
import com.kheloyaar.battle.rapidfire.dto.RapidFireView;
import com.kheloyaar.battle.rapidfire.model.RapidFireSettings;
import com.kheloyaar.battle.rapidfire.question.RapidFireQuestionService;
import com.kheloyaar.battle.room.Room;
import com.kheloyaar.battle.room.RoomSettings;
import java.time.Instant;
import java.util.*;

public final class RapidFireQuestionProvider implements QuizQuestionProvider {
    private final RapidFireSettings settings;
    private final RapidFireQuestionService questions;
    private Map<String,List<UUID>> audit=Map.of();
    public RapidFireQuestionProvider(RapidFireSettings settings,RapidFireQuestionService questions){this.settings=settings;this.questions=questions;}
    public String gameType(){return "RAPID_FIRE";}
    public RapidFireSettings settings(){return settings;}
    public Map<String,List<UUID>> audit(){return audit;}
    public Deck select(RoomSettings ignored){
        var deck=questions.select(settings);
        audit=Map.of("roundOne",ids(deck.roundOne()),"roundTwo",ids(deck.roundTwo()),"tieBreak",ids(deck.tieBreak()));
        return deck;
    }
    private List<UUID> ids(List<Question> list){return list.stream().map(Question::id).toList();}
    public Object view(Room r,Instant now){return RapidFireView.of(r,now);}
}
