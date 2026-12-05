package com.kheloyaar.battle.rapidfire.question;

import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import com.kheloyaar.battle.question.Question;
import com.kheloyaar.battle.question.QuestionService.Deck;
import com.kheloyaar.battle.rapidfire.model.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RapidFireQuestionService {
    private static final Set<String> CATEGORIES=Arrays.stream(Category.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet());
    private static final Set<String> DIFFICULTIES=Set.of("EASY","MEDIUM","HARD");
    private static final Set<String> RIGHTS=Set.of("PUBLIC_DOMAIN","CC_BY_SA_4_0","ORIGINAL","LICENSED");
    private final RapidFireQuestionRepository repository;
    private final BattleProperties properties;
    private final Random random = new SecureRandom();
    public RapidFireQuestionService(RapidFireQuestionRepository repository, BattleProperties properties) { this.repository=repository; this.properties=properties; }
    public record CategoryInfo(String id,int available,int maxQuestionsPerRound,boolean enabled) {}

    @Transactional(readOnly=true)
    public List<Question> all() {
        var list = repository.findActive().stream().map(RapidFireQuestionEntity::model).toList();
        list.forEach(RapidFireQuestionService::validate);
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
                || !DIFFICULTIES.contains(q.difficulty())
                || !CATEGORIES.contains(q.category())
                || !RIGHTS.contains(q.rightsStatus())
                || q.sourceReference()==null || !q.sourceReference().startsWith("https://")) {
            throw GameException.bad("INVALID_QUESTION", "Question has invalid options, source, rights, category, or difficulty.");
        }
    }
    @Transactional(readOnly=true)
    public Deck select(RapidFireSettings settings) { return selectFrom(all(),settings,properties.tieBreakLimit()); }
    public Deck selectFrom(List<Question> all, RapidFireSettings settings, int reserve) {
        var chosen = settings.categories().stream().map(Enum::name).collect(Collectors.toSet());
        var pool = new ArrayList<>(all.stream().filter(q -> chosen.contains(q.category())).toList());
        Collections.shuffle(pool, random);
        int count = settings.questionsPerRound();
        var first = new ArrayList<Question>(); var second = new ArrayList<Question>();
        if (settings.difficulty()==Difficulty.MIXED) {
            first.addAll(takeEven(pool,"EASY",count));
            second.addAll(takeEven(pool,"HARD",count));
            first.addAll(takeEven(pool,"MEDIUM",count-first.size()));
            second.addAll(takeEven(pool,"MEDIUM",count-second.size()));
        } else {
            var d = settings.difficulty().name();
            first.addAll(takeEven(pool,d,count));
            second.addAll(takeEven(pool,d,count));
        }
        var tie = new ArrayList<>(takeEven(pool, settings.difficulty()==Difficulty.MIXED?"HARD":settings.difficulty().name(), reserve));
        if (tie.size()<reserve && settings.difficulty()==Difficulty.MIXED) tie.addAll(takeEven(pool,"MEDIUM",reserve-tie.size()));
        if (first.size()!=count || second.size()!=count || tie.size()!=reserve)
            throw GameException.bad("INSUFFICIENT_QUESTIONS", "These categories and difficulty can't support that many questions plus the reserved tie-breakers. Choose fewer questions, more categories, or Mixed difficulty.");
        return new Deck(first.stream().map(this::shuffle).toList(),second.stream().map(this::shuffle).toList(),tie.stream().map(this::shuffle).toList());
    }
    /** Round-robins across categories so a round rarely repeats the same category back to back. */
    private List<Question> takeEven(List<Question> pool,String difficulty,int count) {
        if (count<=0) return List.of();
        var byCategory = pool.stream().filter(q->q.difficulty().equals(difficulty))
                .collect(Collectors.groupingBy(Question::category,LinkedHashMap::new,Collectors.toCollection(ArrayList::new)));
        var order = new ArrayList<>(byCategory.keySet()); Collections.shuffle(order,random);
        var result = new ArrayList<Question>();
        while (result.size()<count && order.stream().anyMatch(c->!byCategory.get(c).isEmpty())) {
            for (var c:order) { if(result.size()>=count)break; var bucket=byCategory.get(c); if(!bucket.isEmpty())result.add(bucket.remove(bucket.size()-1)); }
        }
        pool.removeAll(result); return result;
    }
    private Question shuffle(Question q) {
        var options=new ArrayList<>(q.options()); Collections.shuffle(options,random);
        return new Question(q.id(),q.text(),q.category(),q.difficulty(),q.explanation(),q.sourceTitle(),q.sourceAuthor(),q.sourceReference(),q.rightsStatus(),q.language(),List.copyOf(options));
    }
    @Transactional(readOnly=true)
    public List<CategoryInfo> categories() {
        var all=all(); var result=new ArrayList<CategoryInfo>();
        for (var c:Category.values()) {
            int available=(int)all.stream().filter(q->q.category().equals(c.name())).count();
            int max=0;
            for (int n=1;n<=20;n++) { try {selectFrom(all,new RapidFireSettings(Difficulty.MIXED,List.of(c),n,10,20),properties.tieBreakLimit());max=n;} catch(GameException ignored){break;} }
            result.add(new CategoryInfo(c.name(),available,max,max>0));
        }
        return result;
    }
}
