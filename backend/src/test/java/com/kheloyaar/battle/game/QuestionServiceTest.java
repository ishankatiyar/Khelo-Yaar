package com.kheloyaar.battle.game;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.question.*;
import com.kheloyaar.battle.room.RoomSettings;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class QuestionServiceTest {
    private final QuestionService service=new QuestionService(null,GameServiceTest.properties());
    List<Question> pool(){var list=new ArrayList<Question>();for(int i=0;i<60;i++)list.add(GameServiceTest.question(i,i%3==0?"EASY":i%3==1?"MEDIUM":"HARD"));return list;}
    @Test void selectionHasCorrectDifficultyNoRepeatsAndReservedTiebreaks(){var d=service.selectFrom(pool(),RoomSettings.defaults(),5);assertEquals(10,d.roundOne().size());assertEquals(10,d.roundTwo().size());assertEquals(5,d.tieBreak().size());assertTrue(d.roundOne().stream().noneMatch(q->q.difficulty().equals("HARD")));assertTrue(d.roundTwo().stream().noneMatch(q->q.difficulty().equals("EASY")));assertEquals(25,Stream.of(d.roundOne(),d.roundTwo(),d.tieBreak()).flatMap(List::stream).map(Question::id).distinct().count());}
    @Test void optionsRandomizeWithoutChangingCorrectness(){var pool=pool();var positions=new HashSet<Integer>();for(int i=0;i<20;i++){var deck=service.selectFrom(pool,RoomSettings.defaults(),5);deck.roundOne().forEach(q->{var correct=q.options().stream().filter(Question.Option::correct).findFirst().orElseThrow();positions.add(q.options().indexOf(correct));assertTrue(pool.stream().filter(p->p.id().equals(q.id())).findFirst().orElseThrow().options().contains(correct));});}assertTrue(positions.size()>1);}
    @Test void unsupportedCategoriesAndInsufficientPoolsAreRejected(){assertThrows(GameException.class,()->service.selectFrom(pool(),new RoomSettings(10,15,20,"MANGALACHARAN"),5));assertThrows(GameException.class,()->service.selectFrom(pool().subList(0,8),RoomSettings.defaults(),5));}
    @Test void invalidQuestionOptionsAreRejected(){var q=GameServiceTest.question(1,"EASY");assertThrows(GameException.class,()->QuestionService.validate(new Question(q.id(),q.text(),q.category(),q.difficulty(),q.explanation(),q.sourceTitle(),q.sourceAuthor(),q.sourceReference(),q.rightsStatus(),q.language(),q.options().subList(0,3))));}
}
