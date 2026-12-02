package com.kheloyaar.battle.maths;

import com.kheloyaar.battle.maths.generator.*;
import com.kheloyaar.battle.maths.model.MathsSettings;
import java.math.BigInteger;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import static org.junit.jupiter.api.Assertions.*;

class MathGeneratorTest {
    final MathGenerator generator=new MathGenerator(MathGenerator.Config.defaults());
    static Stream<Arguments> cases(){return Arrays.stream(Category.values()).flatMap(c->Stream.of(Difficulty.EASY,Difficulty.MEDIUM,Difficulty.HARD).map(d->Arguments.of(c,d)));}
    @ParameterizedTest @MethodSource("cases") void thousandsOfExactQuestionsPerCategoryAndDifficulty(Category c,Difficulty difficulty){
        var random=new Random(1234+c.ordinal()*97L+difficulty.ordinal());
        for(int i=0;i<2000;i++){
            var generated=generator.generate(c,difficulty,i%2+1,random);generated.validate();var q=generated.question();var p=generated.operands();
            BigInteger numerator,denominator=BigInteger.ONE;long a=p.get(0),b=p.get(1);long value;
            switch(c){
                case ADDITION->value=a+b+p.get(2);
                case SUBTRACTION->value=a-b-p.get(2);
                case MULTIPLICATION->value=a*b+p.get(2);
                case DIVISION->{assertNotEquals(0,b);assertEquals(0,a%b);value=a/b+p.get(2);}
                case BODMAS->value=a+b*p.get(2)-p.get(3);
                case PERCENTAGE->{value=a*b;denominator=BigInteger.valueOf(100*p.get(2));}
                case SQUARE->value=a*a+b;
                case CUBE->value=a*a*a+b;
                case SQUARE_ROOT,CUBE_ROOT->value=a+b;
                case FRACTION->{assertTrue(b>0&&p.get(3)>0);value=a*p.get(3)+p.get(2)*b;denominator=BigInteger.valueOf(b*p.get(3));}
                case ALGEBRA->{assertEquals(0,(p.get(2)-b)%a);value=(p.get(2)-b)/a;}
                case NUMBER_SEQUENCE->value=p.get(2)==0?a+4*b:a*b*b*b*b;
                case HCF->{value=1;for(long divisor=1;divisor<=Math.min(a,b);divisor++)if(a%divisor==0&&b%divisor==0)value=divisor;}
                case LCM->{value=Math.max(a,b);while(value%a!=0||value%b!=0)value++;}
                case MISSING_NUMBER->value=p.get(2)-a+b;
                default->throw new AssertionError();
            }
            numerator=BigInteger.valueOf(value);assertEquals(numerator.multiply(generated.exactAnswer().denominator()),generated.exactAnswer().numerator().multiply(denominator));
            assertEquals(c.name(),q.category());assertEquals(difficulty.name(),q.difficulty());assertEquals(4,q.options().size());assertEquals(1,q.options().stream().filter(o->o.correct()).count());
            var exactOptions=new HashSet<Rational>();for(var option:q.options()){var fraction=option.text().split("/");exactOptions.add(new Rational(new BigInteger(fraction[0]),fraction.length==1?BigInteger.ONE:new BigInteger(fraction[1])));}assertEquals(4,exactOptions.size());
            assertTrue(q.explanation().endsWith("= "+generated.exactAnswer()));assertFalse(q.text().contains("NaN"));assertFalse(q.text().contains("Infinity"));assertTrue(p.stream().allMatch(n->Math.abs(n)<1_000_000));
            if(c==Category.SQUARE_ROOT)assertTrue(q.text().startsWith("√"+(a*a)));if(c==Category.CUBE_ROOT)assertTrue(q.text().startsWith("∛"+(a*a*a)));
            if(c==Category.BODMAS)assertTrue(q.explanation().contains(b+" × "+p.get(2)+" = "+(b*p.get(2))));
            if(c==Category.ALGEBRA)assertEquals(p.get(2).longValue(),a*value+b);
        }
    }
    @Test void exactFractionsAndNegativeDenominators(){assertEquals(Rational.of(19,12),Rational.of(3,4).add(Rational.of(5,6)));assertEquals(Rational.of(1,2),Rational.of(2,4));assertEquals(Rational.of(-1,2),Rational.of(1,-2));assertThrows(IllegalArgumentException.class,()->Rational.of(1,0));}
    @Test void seededGenerationReproducesQuestionsAndOptions(){for(var c:Category.values())assertEquals(generator.generate(c,Difficulty.HARD,2,new Random(42)),generator.generate(c,Difficulty.HARD,2,new Random(42)));}
    @Test void maximumSingleCategoryDecksStayUniqueAndRespectSelection(){for(var c:Category.values())for(var d:Difficulty.values()){
        var settings=new MathsSettings(d,List.of(c),15,15,20);var provider=new MathsQuestionProvider(settings,generator,new Random(c.ordinal()*43L+d.ordinal()),5,Map.of());var deck=provider.select(settings.quiz());
        assertEquals(35,provider.audit().size());assertEquals(35,provider.audit().stream().map(q->q.question().text()).distinct().count());assertTrue(provider.audit().stream().allMatch(q->q.question().category().equals(c.name())));assertEquals(15,deck.roundOne().size());assertEquals(15,deck.roundTwo().size());
        if(d==Difficulty.MIXED)for(var diff:List.of(Difficulty.EASY,Difficulty.MEDIUM,Difficulty.HARD))assertEquals(10,Stream.concat(deck.roundOne().stream(),deck.roundTwo().stream()).filter(q->q.difficulty().equals(diff.name())).count());
    }}
    @Test void correctPositionsAreNotPredictable(){var counts=new int[4];var r=new Random(5);for(int i=0;i<1000;i++){var q=generator.generate(Category.ADDITION,Difficulty.EASY,1,r).question();for(int j=0;j<4;j++)if(q.options().get(j).correct())counts[j]++;}for(int count:counts)assertTrue(count>180&&count<320);}
    @Test void invalidConfigurationRejected(){assertThrows(RuntimeException.class,()->new MathsSettings(Difficulty.EASY,List.of(),10,15,20));assertThrows(RuntimeException.class,()->new MathsSettings(Difficulty.EASY,List.of(Category.ADDITION,Category.ADDITION),10,15,20));assertThrows(RuntimeException.class,()->new MathGenerator.Config(1,2,3,4,5));}
}
