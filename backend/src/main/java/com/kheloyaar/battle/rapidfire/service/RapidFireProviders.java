package com.kheloyaar.battle.rapidfire.service;

import com.kheloyaar.battle.rapidfire.model.RapidFireSettings;
import com.kheloyaar.battle.rapidfire.provider.RapidFireQuestionProvider;
import com.kheloyaar.battle.rapidfire.question.RapidFireQuestionService;
import org.springframework.stereotype.Component;

@Component
public class RapidFireProviders {
    private final RapidFireQuestionService questions;
    public RapidFireProviders(RapidFireQuestionService questions){this.questions=questions;}
    public RapidFireQuestionProvider create(RapidFireSettings settings){return new RapidFireQuestionProvider(settings,questions);}
}
