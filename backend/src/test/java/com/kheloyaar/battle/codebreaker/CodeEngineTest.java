package com.kheloyaar.battle.codebreaker;
import com.kheloyaar.battle.codebreaker.engine.CodeEngine;
import com.kheloyaar.battle.common.GameException;
import java.security.SecureRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;
class CodeEngineTest {
    @ParameterizedTest @CsvSource({"1234,1234,4,0","1234,4321,0,4","1234,5678,0,0","1234,1256,2,0","1234,2145,0,3","4271,4728,1,2","0123,0123,4,0","0123,3012,0,4","012,201,0,3","01234,43210,1,4","012345,543210,0,6","1122,2211,0,4"})
    void evaluates(String secret,String guess,int exact,int misplaced){var result=CodeEngine.evaluateGuess(secret,guess);assertEquals(exact,result.exactMatches());assertEquals(misplaced,result.misplacedMatches());assertEquals(exact==secret.length(),result.cracked());assertTrue(exact+misplaced<=secret.length());}
    @Test void rejectsInvalidAndPreservesLeadingZeros(){for(String invalid:new String[]{"123","12345","1123","AB12","１２３４"," 123",null})assertThrows(GameException.class,()->CodeEngine.validate(invalid,4));CodeEngine.validate("0123",4);}
    @Test void generatedCodesAlwaysValidAtEveryDifficulty(){var random=new SecureRandom();for(int length=3;length<=6;length++)for(int i=0;i<1000;i++){var code=CodeEngine.randomCode(length,random);CodeEngine.validate(code,length);assertEquals(length,CodeEngine.evaluateGuess(code,code).exactMatches());}}
}
