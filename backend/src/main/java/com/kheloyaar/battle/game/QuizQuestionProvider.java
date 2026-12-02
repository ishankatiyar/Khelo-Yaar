package com.kheloyaar.battle.game;

import com.kheloyaar.battle.question.QuestionService.Deck;
import com.kheloyaar.battle.room.RoomSettings;

/** Replaceable content source; the shared quiz engine owns all competitive rules. */
public interface QuizQuestionProvider {
    Deck select(RoomSettings settings);
    String gameType();
    Object settings();
    Object audit();
}
