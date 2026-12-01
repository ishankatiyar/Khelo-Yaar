package com.kheloyaar.battle.question;

import java.util.List;
import java.util.UUID;

/** Internal model. Never sent directly to a client. */
public record Question(UUID id, String text, String category, String difficulty, String explanation,
        String sourceTitle, String sourceAuthor, String sourceReference, String rightsStatus,
        String language, List<Option> options) {
    public record Option(UUID id, String text, boolean correct) {}
}
