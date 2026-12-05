package com.kheloyaar.battle.codebreaker.engine;
import com.kheloyaar.battle.common.GameException;
import java.security.SecureRandom;
/** Pure evaluation and validation: no transport, persistence or game timers. */
public final class CodeEngine {
    private CodeEngine(){}
    public record GuessResult(int exactMatches,int misplacedMatches,boolean cracked){}
    public static void validate(String code,int length){
        if(code==null||code.length()!=length||!code.matches("[0-9]+"))throw GameException.bad("INVALID_CODE","Enter exactly "+length+" digits, including any leading zero.");
        int mask=0;for(char digit:code.toCharArray()){int bit=1<<(digit-'0');if((mask&bit)!=0)throw GameException.bad("REPEATED_DIGIT","Use each digit only once.");mask|=bit;}
    }
    public static GuessResult evaluateGuess(String secret,String guess){
        if(secret==null||guess==null||secret.length()!=guess.length()||!secret.matches("[0-9]+")||!guess.matches("[0-9]+"))throw new IllegalArgumentException("Codes must be equally sized digit strings");
        int exact=0,total=0;int[] a=new int[10],b=new int[10];
        for(int i=0;i<secret.length();i++){if(secret.charAt(i)==guess.charAt(i))exact++;a[secret.charAt(i)-'0']++;b[guess.charAt(i)-'0']++;}
        for(int i=0;i<10;i++)total+=Math.min(a[i],b[i]);return new GuessResult(exact,total-exact,exact==secret.length());
    }
    public static String randomCode(int length,SecureRandom random){if(length<3||length>6)throw new IllegalArgumentException("Unsupported code length");char[] pool="0123456789".toCharArray();for(int i=0;i<length;i++){int j=i+random.nextInt(10-i);char c=pool[i];pool[i]=pool[j];pool[j]=c;}return new String(pool,0,length);}
}
