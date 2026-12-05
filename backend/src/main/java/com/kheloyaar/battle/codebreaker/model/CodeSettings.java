package com.kheloyaar.battle.codebreaker.model;
import com.kheloyaar.battle.common.GameException;
import java.util.Set;
public record CodeSettings(Difficulty difficulty,int turnSeconds,int maxTurns,Mode selectionMode) {
    public enum Difficulty { EASY,CLASSIC,HARD,EXPERT; public int digits(){return ordinal()+3;} }
    public enum Mode { MANUAL,RANDOM }
    public CodeSettings {if(difficulty==null||selectionMode==null||!Set.of(0,15,30,45,60).contains(turnSeconds)||!Set.of(10,15,20,30).contains(maxTurns))throw GameException.bad("INVALID_SETTINGS","Choose a supported difficulty, turn timer, turn limit and code selection mode.");}
    public int codeLength(){return difficulty.digits();}
    public static CodeSettings defaults(){return new CodeSettings(Difficulty.CLASSIC,30,15,Mode.MANUAL);}
}
