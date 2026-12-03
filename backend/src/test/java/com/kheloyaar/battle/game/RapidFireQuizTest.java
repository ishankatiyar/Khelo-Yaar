package com.kheloyaar.battle.game;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.question.Question;
import com.kheloyaar.battle.question.QuestionService.Deck;
import com.kheloyaar.battle.rapidfire.dto.RapidFireView;
import com.kheloyaar.battle.rapidfire.model.*;
import com.kheloyaar.battle.rapidfire.provider.RapidFireQuestionProvider;
import com.kheloyaar.battle.rapidfire.question.RapidFireQuestionService;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Runs the complete shared engine contract with a DB-backed provider, not a second engine. */
class RapidFireQuizTest extends GameServiceTest {
    static Question rfQuestion(int n,String difficulty){
        var options=new ArrayList<Question.Option>();for(int i=0;i<4;i++)options.add(new Question.Option(UUID.randomUUID(),"option "+n+"-"+i,i==0));
        return new Question(UUID.randomUUID(),"RF Question "+n,"HISTORY",difficulty,"Explanation","Title","Author","https://example.org/source","ORIGINAL","en",options);
    }
    static Deck basicDeck(){
        var first=new ArrayList<Question>();var second=new ArrayList<Question>();var tie=new ArrayList<Question>();
        first.add(rfQuestion(0,"EASY"));second.add(rfQuestion(20,"HARD"));
        for(int i=50;i<55;i++)tie.add(rfQuestion(i,"HARD"));
        return new Deck(first,second,tie);
    }
    static RapidFireQuestionProvider providerWithDeck(Deck deck){
        var questions=mock(RapidFireQuestionService.class);
        when(questions.select(any())).thenReturn(deck);
        return new RapidFireQuestionProvider(new RapidFireSettings(Difficulty.MIXED,List.of(Category.HISTORY),1,15,20),questions);
    }
    @BeforeEach void useRapidFireProvider(){room.provider=providerWithDeck(basicDeck());}
    @Override GameService.Answer answer(boolean correct){return new GameService.Answer(room.gameId,room.question.id(),room.question.options().stream().filter(o->o.correct()==correct).findFirst().orElseThrow().id(),UUID.randomUUID());}
    @Override @Test void roomCreationJoiningAndCapacity(){
        var settings=new RapidFireSettings(Difficulty.EASY,List.of(Category.HISTORY),1,15,2);
        service.settings(room.code,hs,settings.quiz(),providerWithDeck(basicDeck()));
        assertEquals(2,room.players.size());assertThrows(com.kheloyaar.battle.common.GameException.class,()->service.join(room.code,"Third","sun"));
    }
    @Override @Test void clientSubmissionIdCannotBeReusedForDifferentOption(){start();var first=answer(false);service.answer(room.code,gs,first);var correct=answer(true);assertThrows(com.kheloyaar.battle.common.GameException.class,()->service.answer(room.code,gs,new GameService.Answer(first.gameId(),first.questionId(),correct.optionId(),first.submissionId())));}
    @Test void activeRapidFireDtoOmitsAllAnswerFields() throws Exception {
        start();var json=new ObjectMapper().findAndRegisterModules();var active=json.readTree(json.writeValueAsString(RapidFireView.of(room,clock.instant()))).get("question");
        for(String forbidden:List.of("correctOptionId","explanation","sourceReference"))assertTrue(active.get(forbidden)==null||active.get(forbidden).isNull(),forbidden);
        win(hs);var reveal=json.readTree(json.writeValueAsString(RapidFireView.of(room,clock.instant()))).get("question");assertTrue(reveal.hasNonNull("correctOptionId"));assertTrue(reveal.hasNonNull("explanation"));
    }
    @Test void statsSeparateWrongAndUnsubmittedQuestions(){start();service.answer(room.code,gs,answer(false));win(hs);scheduler.fire(room);scheduler.fire(room);win(hs);scheduler.fire(room);
        var stats=RapidFireView.of(room,clock.instant()).statistics();assertEquals(1,stats.get(gs.playerId()).incorrectAnswers());assertEquals(1,stats.get(gs.playerId()).questionsClosedWithoutSubmission());assertEquals(2,stats.get(hs.playerId()).longestStreak());assertEquals(List.of(100,100,0),stats.get(hs.playerId()).roundScores());
    }
}
