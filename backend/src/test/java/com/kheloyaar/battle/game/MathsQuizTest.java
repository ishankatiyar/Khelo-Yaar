package com.kheloyaar.battle.game;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.maths.dto.MathsView;
import com.kheloyaar.battle.maths.generator.*;
import com.kheloyaar.battle.maths.model.MathsSettings;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Runs the complete shared engine contract with a generated provider, not a second engine. */
class MathsQuizTest extends GameServiceTest {
    @BeforeEach void useGeneratedQuestions(){
        var settings=new MathsSettings(Difficulty.MIXED,List.of(Category.ADDITION,Category.BODMAS),1,15,20);
        room.provider=new MathsQuestionProvider(settings,new MathGenerator(MathGenerator.Config.defaults()),new Random(29),5,Map.of());
    }
    @Override GameService.Answer answer(boolean correct){return new GameService.Answer(room.gameId,room.question.id(),room.question.options().stream().filter(o->o.correct()==correct).findFirst().orElseThrow().id(),UUID.randomUUID());}
    @Override @Test void roomCreationJoiningAndCapacity(){
        var settings=new MathsSettings(Difficulty.EASY,List.of(Category.ADDITION),1,15,2);
        service.settings(room.code,hs,settings.quiz(),new MathsQuestionProvider(settings,new MathGenerator(MathGenerator.Config.defaults()),new Random(3),5,Map.of()));
        assertEquals(2,room.players.size());assertThrows(com.kheloyaar.battle.common.GameException.class,()->service.join(room.code,"Third","sun"));
    }
    @Override @Test void clientSubmissionIdCannotBeReusedForDifferentOption(){start();var first=answer(false);service.answer(room.code,gs,first);var correct=answer(true);assertThrows(com.kheloyaar.battle.common.GameException.class,()->service.answer(room.code,gs,new GameService.Answer(first.gameId(),first.questionId(),correct.optionId(),first.submissionId())));}
    @Test void allWrongAnswersCloseEarlyAndNeverScore(){start();service.answer(room.code,hs,answer(false));assertEquals(GameState.QUESTION_ACTIVE,room.state);service.answer(room.code,gs,answer(false));assertEquals(GameState.QUESTION_REVEAL,room.state);assertEquals(0,room.players.get(hs.playerId()).score);}
    @Test void activeMathsDtoOmitsAllAnswerAndAuditFields() throws Exception {
        start();var json=new ObjectMapper().findAndRegisterModules();var active=json.readTree(json.writeValueAsString(MathsView.of(room,clock.instant()))).get("question");
        for(String forbidden:List.of("correctOptionId","explanation","exactAnswer","operands","seed","sourceReference"))assertFalse(active.has(forbidden),forbidden);
        win(hs);var reveal=json.readTree(json.writeValueAsString(MathsView.of(room,clock.instant()))).get("question");assertTrue(reveal.hasNonNull("correctOptionId"));assertTrue(reveal.hasNonNull("explanation"));
    }
    @Test void statsSeparateWrongAndUnsubmittedQuestions(){start();service.answer(room.code,gs,answer(false));win(hs);scheduler.fire(room);scheduler.fire(room);win(hs);scheduler.fire(room);
        var stats=MathsView.of(room,clock.instant()).statistics();assertEquals(1,stats.get(gs.playerId()).incorrectAnswers());assertEquals(1,stats.get(gs.playerId()).questionsClosedWithoutSubmission());assertEquals(2,stats.get(hs.playerId()).longestStreak());assertEquals(List.of(100,100,0),stats.get(hs.playerId()).roundScores());
    }
}
