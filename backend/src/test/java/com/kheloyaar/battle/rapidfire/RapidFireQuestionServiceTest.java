package com.kheloyaar.battle.rapidfire;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.question.Question;
import com.kheloyaar.battle.rapidfire.model.*;
import com.kheloyaar.battle.rapidfire.question.RapidFireQuestionService;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RapidFireQuestionServiceTest {
    private final RapidFireQuestionService service = new RapidFireQuestionService(null, properties());
    static BattleProperties properties(){return new BattleProperties("http://localhost:3000",12,60,1800,120,500,20,3,4,8,5,"","");}
    static Question question(int n,String category,String difficulty){
        var options=new ArrayList<Question.Option>();for(int i=0;i<4;i++)options.add(new Question.Option(UUID.randomUUID(),"option "+n+"-"+i,i==0));
        return new Question(UUID.randomUUID(),"Question "+n,category,difficulty,"Explanation","Title","Author","https://example.org/source","ORIGINAL","en",options);
    }
    List<Question> pool(){
        var list=new ArrayList<Question>();int n=0;
        for(var c:Category.values())for(int i=0;i<20;i++)list.add(question(n++,c.name(),i%3==0?"EASY":i%3==1?"MEDIUM":"HARD"));
        return list;
    }
    @Test void selectionHasCorrectDifficultyNoRepeatsAndReservedTiebreaks(){
        var d=service.selectFrom(pool(),RapidFireSettings.defaults(),5);
        assertEquals(10,d.roundOne().size());assertEquals(10,d.roundTwo().size());assertEquals(5,d.tieBreak().size());
        assertTrue(d.roundOne().stream().noneMatch(q->q.difficulty().equals("HARD")));
        assertTrue(d.roundTwo().stream().noneMatch(q->q.difficulty().equals("EASY")));
        assertEquals(25,Stream.of(d.roundOne(),d.roundTwo(),d.tieBreak()).flatMap(List::stream).map(Question::id).distinct().count());
    }
    @Test void distributesEvenlyAcrossSelectedCategories(){
        var settings=new RapidFireSettings(Difficulty.MIXED,List.of(Category.GEOGRAPHY,Category.HISTORY),10,10,20);
        var d=service.selectFrom(pool(),settings,5);
        var byCategory=d.roundOne().stream().collect(Collectors.groupingBy(Question::category,Collectors.counting()));
        assertEquals(2,byCategory.size());
        assertTrue(byCategory.values().stream().allMatch(count->Math.abs(count-5)<=1));
    }
    @Test void fixedDifficultyUsesSameDifficultyBothRounds(){
        var hardPool=new ArrayList<Question>();for(int i=0;i<30;i++)hardPool.add(question(i,"HISTORY","HARD"));
        var settings=new RapidFireSettings(Difficulty.HARD,List.of(Category.HISTORY),5,10,20);
        var d=service.selectFrom(hardPool,settings,5);
        assertEquals(5,d.roundOne().size());assertEquals(5,d.roundTwo().size());
        assertTrue(Stream.concat(d.roundOne().stream(),d.roundTwo().stream()).allMatch(q->q.difficulty().equals("HARD")));
    }
    @Test void insufficientPoolsAreRejectedWithClearError(){
        assertThrows(GameException.class,()->service.selectFrom(pool().subList(0,8),RapidFireSettings.defaults(),5));
    }
    @Test void optionsRandomizeWithoutChangingCorrectness(){
        var pool=pool();var positions=new HashSet<Integer>();
        for(int i=0;i<20;i++){
            var deck=service.selectFrom(pool,RapidFireSettings.defaults(),5);
            deck.roundOne().forEach(q->{
                var correct=q.options().stream().filter(Question.Option::correct).findFirst().orElseThrow();
                positions.add(q.options().indexOf(correct));
                assertTrue(pool.stream().filter(p->p.id().equals(q.id())).findFirst().orElseThrow().options().contains(correct));
            });
        }
        assertTrue(positions.size()>1);
    }
    @Test void invalidQuestionOptionsAreRejected(){
        var q=question(1,"HISTORY","EASY");
        assertThrows(GameException.class,()->RapidFireQuestionService.validate(new Question(q.id(),q.text(),q.category(),q.difficulty(),q.explanation(),q.sourceTitle(),q.sourceAuthor(),q.sourceReference(),q.rightsStatus(),q.language(),q.options().subList(0,3))));
    }
}
