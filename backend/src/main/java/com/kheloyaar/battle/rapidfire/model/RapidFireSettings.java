package com.kheloyaar.battle.rapidfire.model;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.room.RoomSettings;
import java.util.*;
public record RapidFireSettings(Difficulty difficulty,List<Category> categories,int questionsPerRound,int questionSeconds,int maxPlayers) {
    public RapidFireSettings {
        if(difficulty==null||categories==null||categories.isEmpty()||categories.size()>15||categories.stream().anyMatch(Objects::isNull)||new HashSet<>(categories).size()!=categories.size()||questionsPerRound<1||questionsPerRound>20||questionSeconds<5||questionSeconds>30||maxPlayers<2||maxPlayers>20)
            throw GameException.bad("INVALID_SETTINGS","Select a difficulty, 1–15 distinct categories, 1–20 questions per round, 5–30 seconds and 2–20 players.");
        categories=List.copyOf(categories);
    }
    public RoomSettings quiz(){return new RoomSettings(questionsPerRound,questionSeconds,maxPlayers,"RAPID_FIRE");}
    public static RapidFireSettings defaults(){return new RapidFireSettings(Difficulty.MIXED,List.of(Category.values()),10,10,20);}
}
