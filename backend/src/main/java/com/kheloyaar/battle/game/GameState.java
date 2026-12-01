package com.kheloyaar.battle.game;

import java.util.*;

public enum GameState {
    WAITING_FOR_PLAYERS, STARTING, ROUND_IN_PROGRESS, QUESTION_ACTIVE, QUESTION_REVEAL,
    ROUND_TRANSITION, TIE_BREAK, GAME_COMPLETED, CANCELLED;

    public boolean canTransitionTo(GameState next) {
        if(next==CANCELLED) return this!=GAME_COMPLETED && this!=CANCELLED;
        return switch(this) {
            case WAITING_FOR_PLAYERS -> next==STARTING;
            case STARTING, ROUND_TRANSITION -> next==ROUND_IN_PROGRESS;
            case ROUND_IN_PROGRESS, TIE_BREAK -> next==QUESTION_ACTIVE || next==GAME_COMPLETED;
            case QUESTION_ACTIVE -> next==QUESTION_REVEAL;
            case QUESTION_REVEAL -> Set.of(ROUND_IN_PROGRESS,ROUND_TRANSITION,TIE_BREAK,GAME_COMPLETED).contains(next);
            case GAME_COMPLETED, CANCELLED -> next==WAITING_FOR_PLAYERS;
        };
    }
}
