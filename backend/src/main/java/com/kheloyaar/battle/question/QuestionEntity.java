package com.kheloyaar.battle.question;

import jakarta.persistence.*;
import java.util.*;

@Entity
@Table(name="bhajan_questions")
public class QuestionEntity {
    @Id UUID id;
    @Column(name="question_text") String text;
    String category;
    String difficulty;
    String explanation;
    String sourceTitle;
    String sourceAuthor;
    String sourceReference;
    String rightsStatus;
    String language;
    boolean active;
    @OneToMany(mappedBy="question", fetch=FetchType.LAZY)
    @OrderBy("displayOrder")
    List<OptionEntity> options = new ArrayList<>();
    public QuestionEntity() {}
    Question model() {
        return new Question(id,text,category,difficulty,explanation,sourceTitle,sourceAuthor,sourceReference,rightsStatus,language,
                options.stream().map(o -> new Question.Option(o.id,o.text,o.correct)).toList());
    }
    @Entity @Table(name="bhajan_question_options")
    public static class OptionEntity {
        @Id UUID id;
        @ManyToOne @JoinColumn(name="question_id") QuestionEntity question;
        @Column(name="option_text") String text;
        @Column(name="is_correct") boolean correct;
        int displayOrder;
        public OptionEntity() {}
    }
}
