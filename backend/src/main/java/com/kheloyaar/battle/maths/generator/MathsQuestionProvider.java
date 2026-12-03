package com.kheloyaar.battle.maths.generator;

import com.kheloyaar.battle.game.QuizQuestionProvider;
import com.kheloyaar.battle.maths.model.MathsSettings;
import com.kheloyaar.battle.question.*;
import com.kheloyaar.battle.room.RoomSettings;
import java.util.*;

public final class MathsQuestionProvider implements QuizQuestionProvider {
    private final MathsSettings settings;
    private final QuestionGenerator generator;
    private final Random random;
    private final int tieLimit;
    private final Map<Category,Integer> weights;
    private List<GeneratedQuestion> audit=List.of();
    public MathsQuestionProvider(MathsSettings settings,QuestionGenerator generator,Random random,int tieLimit,Map<Category,Integer> weights){this.settings=settings;this.generator=generator;this.random=random;this.tieLimit=tieLimit;this.weights=Map.copyOf(weights);}
    public String gameType(){return "MATHS_MAYHEM";}
    public MathsSettings settings(){return settings;}
    public List<GeneratedQuestion> audit(){return audit;}
    public Object view(com.kheloyaar.battle.room.Room r,java.time.Instant now){return com.kheloyaar.battle.maths.dto.MathsView.of(r,now);}
    public QuestionService.Deck select(RoomSettings ignored){
        var seen=new HashSet<String>();var generated=new ArrayList<GeneratedQuestion>();var rounds=new ArrayList<List<Question>>();int count=settings.questionsPerRound();
        var speed=EnumSet.of(Category.ADDITION,Category.SUBTRACTION,Category.MULTIPLICATION,Category.DIVISION,Category.SQUARE,Category.MISSING_NUMBER);
        for(int round=1;round<=3;round++){
            var categories=new ArrayList<Category>();for(var c:settings.categories())if(round==3||(round==1)==speed.contains(c))categories.add(c);
            if(categories.isEmpty())categories.addAll(settings.categories());
            var bag=new ArrayList<Category>();for(var c:categories)for(int w=0;w<weights.getOrDefault(c,1);w++)bag.add(c);Collections.shuffle(bag,random);
            var list=new ArrayList<Question>();for(int i=0;i<(round==3?tieLimit:count);i++){
                var difficulty=settings.difficulty();if(difficulty==Difficulty.MIXED){int index=(round-1)*count+i;difficulty=round==3?Difficulty.HARD:Difficulty.values()[Math.min(2,index*3/(2*count))];}
                GeneratedQuestion next=null;for(int retry=0;retry<1000;retry++){
                    try {
                        var candidate=generator.generate(bag.get(i%bag.size()),difficulty,round,random);candidate.validate();
                        if(seen.add(candidate.question().text())){next=candidate;break;}
                    } catch(IllegalArgumentException invalid) { /* Bounded regeneration; never expose invalid content. */ }
                }
                if(next==null)throw new IllegalStateException("Could not generate a unique valid maths question within retry limit");
                generated.add(next);list.add(next.question());
            }rounds.add(List.copyOf(list));
        }
        audit=List.copyOf(generated);return new QuestionService.Deck(rounds.get(0),rounds.get(1),rounds.get(2));
    }
}
