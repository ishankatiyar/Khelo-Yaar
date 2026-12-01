package com.kheloyaar.battle.question;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.room.RoomSettings;
import java.security.SecureRandom;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuestionService {
    private final QuestionRepository repository;
    private final BattleProperties properties;
    private final Random random = new SecureRandom();
    public QuestionService(QuestionRepository repository, BattleProperties properties) { this.repository=repository; this.properties=properties; }
    public record Deck(List<Question> roundOne, List<Question> roundTwo, List<Question> tieBreak) {}
    public record Category(String id, String name, int available, int maxQuestionsPerRound, boolean enabled) {}

    @Transactional(readOnly=true)
    public List<Question> all() {
        var list = repository.findActive().stream().map(QuestionEntity::model).toList();
        list.forEach(QuestionService::validate);
        return list;
    }
    public static void validate(Question q) {
        if (q==null || q.id()==null || q.text()==null || q.text().isBlank() || q.options()==null || q.options().size()!=4
                || q.options().stream().anyMatch(o->o==null || o.id()==null || o.text()==null || o.text().isBlank())
                || q.sourceTitle()==null || q.sourceTitle().isBlank() || q.sourceAuthor()==null || q.sourceAuthor().isBlank()
                || q.language()==null || !q.language().matches("[a-z]{2,3}(-[A-Za-z]{2,8})?")
                || q.difficulty()==null || q.category()==null || q.rightsStatus()==null
                || q.options().stream().filter(Question.Option::correct).count()!=1
                || q.options().stream().map(Question.Option::text).distinct().count()!=4
                || q.options().stream().map(Question.Option::id).distinct().count()!=4
                || !Set.of("EASY","MEDIUM","HARD").contains(q.difficulty())
                || !Set.of("PRAANDHAN","MANGALACHARAN","NARAYAN_KAVACH").contains(q.category())
                || !Set.of("PUBLIC_DOMAIN","CC_BY_SA_4_0","ORIGINAL","LICENSED").contains(q.rightsStatus())
                || q.sourceReference()==null || !q.sourceReference().startsWith("https://")) {
            throw GameException.bad("INVALID_QUESTION", "Question has invalid options, source, rights, category, or difficulty.");
        }
    }
    @Transactional(readOnly=true)
    public Deck select(RoomSettings settings) { return selectFrom(all(),settings,properties.tieBreakLimit()); }
    public Deck selectFrom(List<Question> all, RoomSettings settings, int reserve) {
        var pool = new ArrayList<>(all.stream().filter(q -> settings.category().equals("MIXED") || q.category().equals(settings.category())).toList());
        Collections.shuffle(pool,random);
        // Prefer exclusive difficulties, leaving medium questions available for either round.
        var first = new ArrayList<Question>(); var second = new ArrayList<Question>();
        take(pool,first,"EASY",settings.questionsPerRound());
        take(pool,second,"HARD",settings.questionsPerRound());
        take(pool,first,"MEDIUM",settings.questionsPerRound());
        take(pool,second,"MEDIUM",settings.questionsPerRound());
        var tie = pool.stream().filter(q -> !q.difficulty().equals("EASY")).limit(reserve).toList();
        if(first.size()!=settings.questionsPerRound() || second.size()!=settings.questionsPerRound() || tie.size()!=reserve)
            throw GameException.bad("INSUFFICIENT_QUESTIONS", "This category cannot support that many questions plus the reserved tie-breakers. Choose fewer questions or Mixed Bhakti.");
        Collections.shuffle(first,random); Collections.shuffle(second,random);
        return new Deck(first.stream().map(this::shuffle).toList(),second.stream().map(this::shuffle).toList(),tie.stream().map(this::shuffle).toList());
    }
    private void take(List<Question> pool,List<Question> target,String difficulty,int count) {
        var iterator=pool.iterator();
        while(iterator.hasNext() && target.size()<count) { var q=iterator.next(); if(q.difficulty().equals(difficulty)) {target.add(q);iterator.remove();} }
    }
    private Question shuffle(Question q) {
        var options=new ArrayList<>(q.options()); Collections.shuffle(options,random);
        return new Question(q.id(),q.text(),q.category(),q.difficulty(),q.explanation(),q.sourceTitle(),q.sourceAuthor(),q.sourceReference(),q.rightsStatus(),q.language(),List.copyOf(options));
    }
    @Transactional(readOnly=true)
    public List<Category> categories() {
        var all=all(); var names=List.of("Mixed Bhakti","Praandhan","Mangalacharan","Narayan Kavach");
        var ids=List.of("MIXED","PRAANDHAN","MANGALACHARAN","NARAYAN_KAVACH");
        var result=new ArrayList<Category>();
        for(int i=0;i<ids.size();i++) {
            String id=ids.get(i); int max=0;
            for(int n=1;n<=15;n++) { try {selectFrom(all,new RoomSettings(n,15,20,id),properties.tieBreakLimit());max=n;} catch(GameException ignored){break;} }
            result.add(new Category(id,names.get(i),(int)all.stream().filter(q->id.equals("MIXED")||q.category().equals(id)).count(),max,max>0));
        }
        return result;
    }
}
