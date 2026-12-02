package com.kheloyaar.battle.maths.generator;
import com.kheloyaar.battle.question.Question;
import java.util.*;

/** Internal audit only. Never expose operands, exact answer, or the seed in active DTOs. */
public record GeneratedQuestion(Question question,List<Long> operands,Rational exactAnswer,String generatorVersion) {
    public GeneratedQuestion {operands=List.copyOf(operands);}
    public void validate(){
        if(question.text().isBlank()||question.explanation().isBlank()||!question.explanation().endsWith("= "+exactAnswer)||question.options().size()!=4||question.options().stream().filter(Question.Option::correct).count()!=1||question.options().stream().map(Question.Option::text).distinct().count()!=4||question.options().stream().map(Question.Option::id).distinct().count()!=4||question.options().stream().filter(Question.Option::correct).noneMatch(o->o.text().equals(exactAnswer.toString())))throw new IllegalArgumentException("Invalid generated question");
    }
}
