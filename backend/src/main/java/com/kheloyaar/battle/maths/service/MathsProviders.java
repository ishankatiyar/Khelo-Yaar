package com.kheloyaar.battle.maths.service;
import com.kheloyaar.battle.maths.generator.*;
import com.kheloyaar.battle.maths.model.MathsSettings;
import com.kheloyaar.battle.config.BattleProperties;
import java.util.*;
import java.security.SecureRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
@Component
public class MathsProviders {
    private final MathGenerator generator;private final int tieLimit;private final Map<Category,Integer> weights=new EnumMap<>(Category.class);
    public MathsProviders(BattleProperties properties,@Value("${maths.easy-max:30}")int easy,@Value("${maths.medium-max:200}")int medium,@Value("${maths.hard-max:500}")int hard,@Value("${maths.product-max:40}")int product,@Value("${maths.hard-terms:4}")int terms,@Value("${maths.category-weights:}")String categoryWeights){
        generator=new MathGenerator(new MathGenerator.Config(easy,medium,hard,product,terms));tieLimit=properties.tieBreakLimit();
        if(!categoryWeights.isBlank())for(String pair:categoryWeights.split(",")){var parts=pair.trim().split(":");if(parts.length!=2)throw new IllegalArgumentException("Category weights use CATEGORY:1..5");int weight=Integer.parseInt(parts[1]);if(weight<1||weight>5)throw new IllegalArgumentException("Category weight must be 1..5");weights.put(Category.valueOf(parts[0]),weight);}
    }
    public MathsQuestionProvider create(MathsSettings settings){return new MathsQuestionProvider(settings,generator,new SecureRandom(),tieLimit,weights);}
}
