package com.kheloyaar.battle.maths.generator;
import java.util.Random;
public interface QuestionGenerator {
    GeneratedQuestion generate(Category category,Difficulty difficulty,int round,Random random);
}
