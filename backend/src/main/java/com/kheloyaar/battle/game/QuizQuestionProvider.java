package com.kheloyaar.battle.game;

import com.kheloyaar.battle.question.QuestionService.Deck;
import com.kheloyaar.battle.room.Room;
import com.kheloyaar.battle.room.RoomSettings;
import java.time.Instant;

/** Replaceable content source; the shared quiz engine owns all competitive rules. */
public interface QuizQuestionProvider {
    Deck select(RoomSettings settings);
    String gameType();
    Object settings();
    Object audit();
    /** The game's own answer-safe view DTO, serialized wherever the generic engine would otherwise use GameView. */
    Object view(Room r,Instant now);
}
