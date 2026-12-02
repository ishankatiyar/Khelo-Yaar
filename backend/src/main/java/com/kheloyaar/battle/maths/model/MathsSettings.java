package com.kheloyaar.battle.maths.model;
import com.kheloyaar.battle.maths.generator.*;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.room.RoomSettings;
import java.util.*;
public record MathsSettings(Difficulty difficulty,List<Category> categories,int questionsPerRound,int questionSeconds,int maxPlayers) {
    public MathsSettings {
        if(difficulty==null||categories==null||categories.isEmpty()||categories.size()>16||categories.stream().anyMatch(Objects::isNull)||new HashSet<>(categories).size()!=categories.size()||questionsPerRound<1||questionsPerRound>15||questionSeconds<5||questionSeconds>60||maxPlayers<2||maxPlayers>20)
            throw GameException.bad("INVALID_SETTINGS","Select a difficulty, 1–16 distinct categories, 1–15 questions per round, 5–60 seconds and 2–20 players.");
        categories=List.copyOf(categories);
    }
    public RoomSettings quiz(){return new RoomSettings(questionsPerRound,questionSeconds,maxPlayers,"MATHS");}
    public static MathsSettings defaults(){return new MathsSettings(Difficulty.MIXED,List.of(Category.values()),10,15,20);}
}
