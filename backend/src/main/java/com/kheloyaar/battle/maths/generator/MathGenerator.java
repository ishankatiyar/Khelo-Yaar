package com.kheloyaar.battle.maths.generator;

import com.kheloyaar.battle.question.Question;
import java.util.*;
import static com.kheloyaar.battle.maths.generator.Rational.of;

/** Exact, bounded category strategies. Parameters also form a reproducible internal audit. */
public final class MathGenerator implements QuestionGenerator {
    public record Config(int easyMax,int mediumMax,int hardMax,int productMax,int hardTerms) {
        public Config {if(easyMax<20||mediumMax<easyMax||hardMax<mediumMax||hardMax>10000||productMax<12||productMax>60||hardTerms<3||hardTerms>4)throw new IllegalArgumentException("Invalid maths generator bounds");}
        public static Config defaults(){return new Config(30,200,500,40,4);}
    }
    private final Config config;
    public MathGenerator(Config config){this.config=config;}
    private static long n(Random r,int max){return 2+r.nextInt(max-1);}
    private static UUID id(Random r){return new UUID(r.nextLong(),r.nextLong());}
    @Override public GeneratedQuestion generate(Category category,Difficulty difficulty,int round,Random random){
        if(difficulty==Difficulty.MIXED||round<1||round>3)throw new IllegalArgumentException("Resolve difficulty before generation");
        int level=difficulty.ordinal(),max=switch(difficulty){case EASY->config.easyMax;case MEDIUM->config.mediumMax;default->config.hardMax;};
        int small=level==0?12:level==1?24:config.productMax;
        long a=n(random,max),b=n(random,max),c=n(random,small),d=n(random,small),extra=round>1?n(random,9):0;
        Rational answer;String text,steps;List<Long> parameters;var wrong=new ArrayList<Rational>();
        switch(category){
            case ADDITION->{text=a+" + "+b+(extra>0?" + "+extra:"");answer=of(a+b+extra);parameters=List.of(a,b,extra);steps="Add the terms: "+text;wrong.add(of(a+b));wrong.add(of(a+b+extra+10));}
            case SUBTRACTION->{long high=a+b; text=high+" − "+b+(extra>0?" − "+extra:"");answer=of(a-extra);parameters=List.of(high,b,extra);steps="Subtract from left to right: "+text;wrong.add(of(high+b-extra));wrong.add(of(a));}
            case MULTIPLICATION->{a=n(random,small);b=n(random,level==0?10:small);text=a+" × "+b+(extra>0?" + "+extra:"");answer=of(a*b+extra);parameters=List.of(a,b,extra);steps=a+" × "+b+" = "+(a*b)+(extra>0?"; then add "+extra:"");wrong.add(of(a+b+extra));wrong.add(of(a*b+a+extra));}
            case DIVISION->{a=n(random,small);b=n(random,small);text=(a*b)+" ÷ "+b+(extra>0?" + "+extra:"");answer=of(a+extra);parameters=List.of(a*b,b,extra);steps=(a*b)+" ÷ "+b+" = "+a+(extra>0?"; then add "+extra:"");wrong.add(of(b+extra));wrong.add(of(a));}
            case BODMAS->{a=n(random,small);b=n(random,small);long tail=round>1&&(level<2||config.hardTerms==4)?d:0;text=a+" + "+b+" × "+c+(tail>0?" − "+tail:"");answer=of(a+b*c-tail);parameters=List.of(a,b,c,tail);steps="Multiply first: "+b+" × "+c+" = "+(b*c)+"; then "+a+" + "+(b*c)+(tail>0?" − "+tail:"");wrong.add(of((a+b)*c-tail));wrong.add(of(a+b+c-tail));}
            case PERCENTAGE->{long[] rates=level==0?new long[]{10,20,25,50}:level==1?new long[]{5,15,30,40,75}:new long[]{5,15,25,35,65};a=rates[random.nextInt(rates.length)];b=n(random,round>1?40:20)*(level==2?40:20);long denominator=level==2?2:1;String rate=denominator==2?(a/2)+".5":Long.toString(a);text=rate+"% of "+b;answer=of(a*b,100*denominator);parameters=List.of(a,b,denominator);steps="Percent means divide by 100: "+rate+" × "+b+" ÷ 100";wrong.add(of(a*b,10*denominator));wrong.add(answer.add(of(5)));}
            case SQUARE,SQUARE_ROOT,CUBE,CUBE_ROOT->{extra=round==1?(random.nextBoolean()?0:n(random,9)):2*n(random,9);int cap=category==Category.CUBE||category==Category.CUBE_ROOT?(level==0?10:level==1?15:20):(level==0?15:level==1?25:40);a=n(random,cap);boolean cube=category==Category.CUBE||category==Category.CUBE_ROOT,root=category==Category.SQUARE_ROOT||category==Category.CUBE_ROOT;long power=a*a*(cube?a:1);String core=root?(cube?"∛":"√")+power:a+(cube?"³":"²");text=core+(extra>0?" + "+extra:"");answer=of((root?a:power)+extra);parameters=List.of(a,extra);steps=root?(a+(cube?"³":"²")+" = "+power+"; "+core+" = "+a):(a+" × "+a+(cube?" × "+a:"")+" = "+power);if(extra>0)steps+="; add "+extra;wrong.add(of((root?a+1:power+a)+extra));}
            case FRACTION->{a=n(random,level==0?6:12)-1;b=n(random,level==0?6:12);c=n(random,level==0?6:12)-1;d=level==0&&round==1?b:n(random,level==0?6:12);text=a+"/"+b+" + "+c+"/"+d;answer=of(a,b).add(of(c,d));parameters=List.of(a,b,c,d);steps="Use denominator "+(b*d)+": ("+(a*d)+" + "+(c*b)+")/"+(b*d)+"; reduce";wrong.add(of(a+c,b+d));wrong.add(of(a+c,b));wrong.add(of(a*d+c*b+1,b*d));}
            case ALGEBRA->{a=n(random,small);b=n(random,small);c=n(random,round>1?small*2:small);long rhs=a*b+c;text=a+"x + "+c+" = "+rhs+"; x = ?";answer=of(b);parameters=List.of(a,c,rhs);steps="Subtract "+c+": "+a+"x = "+(rhs-c)+"; divide by "+a;wrong.add(of(rhs+c,a));wrong.add(of(rhs-c));}
            case NUMBER_SEQUENCE->{a=n(random,max);b=n(random,level==0?9:20);boolean multiply=level>0&&round>1; if(multiply){a=n(random,9);b=n(random,4);}long second=multiply?a*b:a+b,third=multiply?second*b:second+b,fourth=multiply?third*b:third+b;answer=of(multiply?fourth*b:fourth+b);text=a+", "+second+", "+third+", "+fourth+", ? ("+(multiply?"multiply by ":"add ")+b+" each time)";parameters=List.of(a,b,multiply?1L:0L);steps="Apply the stated rule to "+fourth+": "+fourth+(multiply?" × ":" + ")+b;wrong.add(of(fourth));wrong.add(of(multiply?fourth+b:fourth*b));}
            case HCF,LCM->{a=n(random,small);b=n(random,small);if(round>1){long factor=n(random,4);a*=factor;b*=factor;}long gcd=gcd(a,b),lcm=a/gcd*b;answer=of(category==Category.HCF?gcd:lcm);text=category+" of "+a+" and "+b;parameters=List.of(a,b);steps=category==Category.HCF?"Euclidean algorithm: "+euclid(a,b):"HCF = "+gcd+"; LCM = "+a+" × "+b+" ÷ "+gcd;wrong.add(of(category==Category.HCF?lcm:gcd));wrong.add(of(a+b));}
            case MISSING_NUMBER->{a=n(random,max);b=n(random,max);text="? + "+b+(extra>0?" − "+extra:"")+" = "+(a+b-extra);answer=of(a);parameters=List.of(b,extra,a+b-extra);steps="Undo the known operations: "+(a+b-extra)+" − "+b+(extra>0?" + "+extra:"");wrong.add(of(a+b));wrong.add(of(a-extra));}
            default->throw new IllegalArgumentException("Unknown category");
        }
        var choices=new LinkedHashSet<Rational>();choices.add(answer);for(var value:wrong)if(choices.size()<4)choices.add(value);
        for(long delta=1;choices.size()<4;delta++){choices.add(answer.add(of(delta)));if(choices.size()<4)choices.add(answer.subtract(of(delta)));}
        var values=new ArrayList<>(choices);Collections.shuffle(values,random);
        var options=values.stream().map(value->new Question.Option(id(random),value.toString(),value.equals(answer))).toList();
        var q=new Question(id(random),text,category.name(),difficulty.name(),steps+" = "+answer,"Maths Mayhem","Khelo Yaar","generator:maths-v1","ORIGINAL","en",options);
        var generated=new GeneratedQuestion(q,parameters,answer,"maths-v1");generated.validate();return generated;
    }
    private static long gcd(long a,long b){while(b!=0){long remainder=a%b;a=b;b=remainder;}return a;}
    private static String euclid(long a,long b){var s=new StringBuilder();while(b!=0){long remainder=a%b;s.append(a).append(" mod ").append(b).append(" = ").append(remainder).append("; ");a=b;b=remainder;}return s+"last non-zero remainder/divisor is "+a;}
}
