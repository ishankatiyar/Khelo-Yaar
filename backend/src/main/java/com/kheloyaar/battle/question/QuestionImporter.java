package com.kheloyaar.battle.question;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.config.BattleProperties;
import java.nio.file.*;
import java.util.*;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuestionImporter {
    private final JdbcTemplate jdbc;
    public QuestionImporter(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Transactional public void importBatch(List<Question> questions){
        if(questions.size()>5000)throw new IllegalArgumentException("Import limit: 5000 questions");
        questions.forEach(QuestionService::validate);
        for(var q:questions){
            int inserted=jdbc.update("INSERT INTO bhajan_questions(id,question_text,category,difficulty,explanation,source_title,source_author,source_reference,rights_status,language) VALUES(?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING",
                    q.id(),q.text(),q.category(),q.difficulty(),q.explanation(),q.sourceTitle(),q.sourceAuthor(),q.sourceReference(),q.rightsStatus(),q.language());
            if(inserted==0)continue;
            for(int i=0;i<4;i++){var o=q.options().get(i);jdbc.update("INSERT INTO bhajan_question_options(id,question_id,option_text,is_correct,display_order) VALUES(?,?,?,?,?)",o.id(),q.id(),o.text(),o.correct(),i);}
        }
    }
    @Bean static ApplicationRunner importOnStartup(BattleProperties properties,ObjectMapper json,QuestionImporter importer){return args->{
        if(properties.questionImport()==null || properties.questionImport().isBlank())return;
        var path=Path.of(properties.questionImport());if(Files.size(path)>2_000_000)throw new IllegalArgumentException("Import limit: 2 MB");
        importer.importBatch(json.readValue(Files.readString(path),new TypeReference<List<Question>>(){}));
    };}
}
