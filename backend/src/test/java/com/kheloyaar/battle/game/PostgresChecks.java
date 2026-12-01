package com.kheloyaar.battle.game;

import com.kheloyaar.battle.question.*;
import com.kheloyaar.battle.player.PlayerSessionService;
import com.kheloyaar.battle.room.RoomSettings;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

abstract class PostgresChecks {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired QuestionService questions;
    @Autowired GameService games;
    @Autowired PlayerSessionService sessions;
    @Autowired ResultService results;
    @Autowired com.kheloyaar.battle.dots.service.DotsService dots;
    @Autowired com.kheloyaar.battle.dots.service.DotsResults dotsResults;
    @Test void dotsMatchPersistsInSharedTablesAndResultAccessIsRestricted() throws Exception {
        var host=dots.create("Dots Host","lotus",new com.kheloyaar.battle.dots.model.DotsSettings(4,4,0));
        String code=host.state().roomCode();var guest=dots.join(code,"Dots Guest","sun");
        var h=sessions.authenticate("Bearer "+host.token());var g=sessions.authenticate("Bearer "+guest.token());
        dots.connected(h,"dots-h");dots.connected(g,"dots-g");dots.ready(code,g,true);dots.start(code,h);
        long until=System.currentTimeMillis()+10000;
        while(dots.snapshot(code,h).status()!=com.kheloyaar.battle.dots.model.DotsRoom.Status.IN_PROGRESS && System.currentTimeMillis()<until)Thread.sleep(20);
        for(var orientation:com.kheloyaar.battle.dots.engine.Board.Orientation.values()) {
            int rows=orientation==com.kheloyaar.battle.dots.engine.Board.Orientation.HORIZONTAL?4:3;
            int cols=orientation==com.kheloyaar.battle.dots.engine.Board.Orientation.HORIZONTAL?3:4;
            for(int row=0;row<rows;row++)for(int col=0;col<cols;col++){
                var view=dots.snapshot(code,h);var player=view.currentPlayerId().equals(h.playerId())?h:g;
                dots.move(code,player,new com.kheloyaar.battle.dots.model.DotsRoom.Move(view.gameId(),orientation,row,col,UUID.randomUUID(),view.version()));
            }
        }
        var end=dots.snapshot(code,h);assertTrue(end.resultsSaved());assertEquals(24,end.moveCount());assertEquals(9,end.claimedBoxes());
        assertEquals("DOTS_AND_BOXES",jdbc.queryForObject("SELECT game_type FROM game_sessions WHERE id=?",String.class,end.gameId()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM dots_match_results WHERE game_session_id=?",Integer.class,end.gameId()));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM game_session_players WHERE game_session_id=?",Integer.class,end.gameId()));
        assertEquals(end.winnerId(),dotsResults.read(end.gameId(),g).winnerId());
        var stranger=games.create("Quiz Guest","sun",new RoomSettings(1,5,2,"MIXED"));
        assertThrows(RuntimeException.class,()->dotsResults.read(end.gameId(),sessions.authenticate("Bearer "+stranger.token())));
        var token=new org.springframework.http.HttpHeaders();token.setBearerAuth(host.token());
        assertEquals(200,http.exchange("/api/v1/dots-and-boxes/games/"+end.gameId()+"/results",org.springframework.http.HttpMethod.GET,new org.springframework.http.HttpEntity<>(token),String.class).getStatusCode().value());
    }
    @Autowired org.springframework.boot.test.web.client.TestRestTemplate http;
    @Test void browserPreflightAllowsConfiguredOriginOnly(){
        var headers=new org.springframework.http.HttpHeaders();headers.setOrigin("http://localhost:3000");headers.set("Access-Control-Request-Method","GET");headers.set("Access-Control-Request-Headers","content-type");
        var response=http.exchange("/api/v1/bhajan-battle/categories",org.springframework.http.HttpMethod.OPTIONS,new org.springframework.http.HttpEntity<>(headers),String.class);
        assertEquals(200,response.getStatusCode().value());assertEquals("http://localhost:3000",response.getHeaders().getAccessControlAllowOrigin());
        headers.setOrigin("https://untrusted.example");assertEquals(403,http.exchange("/api/v1/bhajan-battle/categories",org.springframework.http.HttpMethod.OPTIONS,new org.springframework.http.HttpEntity<>(headers),String.class).getStatusCode().value());
    }
    @Test void flywaySeedAndJPAAgree(){assertEquals(78,questions.all().size());assertEquals(312,jdbc.queryForObject("SELECT count(*) FROM bhajan_question_options",Integer.class));assertEquals(5,jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success",Integer.class));assertEquals(10,questions.select(RoomSettings.defaults()).roundOne().size());}
    @Test void databaseRejectsMissingOptionAtTransactionCommit(){var id=questions.all().getFirst().id();assertThrows(RuntimeException.class,()->new TransactionTemplate(transactions).execute(status->{jdbc.update("DELETE FROM bhajan_question_options WHERE id=(SELECT id FROM bhajan_question_options WHERE question_id=? LIMIT 1)",id);return null;}));assertEquals(4,jdbc.queryForObject("SELECT count(*) FROM bhajan_question_options WHERE question_id=?",Integer.class,id));}
    @Test void completedGamePersistsScoresAuditAndMembership() throws Exception {
        var host=games.create("Database Host","lotus",new RoomSettings(1,5,2,"MIXED"));var code=host.state().roomCode();var guest=games.join(code,"Database Guest","diya");var h=sessions.authenticate("Bearer "+host.token());var g=sessions.authenticate("Bearer "+guest.token());
        games.connected(h,"integration-host");games.connected(g,"integration-guest");games.ready(code,g,true);games.start(code,h);
        UUID last=null;long deadline=System.currentTimeMillis()+25000;
        while(System.currentTimeMillis()<deadline){var view=games.snapshot(code,h);if(view.state()==GameState.GAME_COMPLETED)break;
            if(view.state()==GameState.QUESTION_ACTIVE && !view.question().id().equals(last)){
                last=view.question().id();var option=jdbc.queryForObject("SELECT id FROM bhajan_question_options WHERE question_id=? AND is_correct",UUID.class,last);
                games.answer(code,h,new GameService.Answer(view.gameId(),last,option,UUID.randomUUID()));
            }Thread.sleep(25);
        }
        var end=games.snapshot(code,h);assertEquals(GameState.GAME_COMPLETED,end.state());assertTrue(end.resultsSaved());assertEquals(200,end.players().getFirst().score());
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM game_question_results WHERE game_session_id=?",Integer.class,end.gameId()));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM game_answer_attempts WHERE game_session_id=?",Integer.class,end.gameId()));
        assertEquals(end.winners(),results.read(end.gameId(),g).winners());
        var stranger=games.create("Stranger","sun",new RoomSettings(1,5,2,"MIXED"));assertThrows(RuntimeException.class,()->results.read(end.gameId(),sessions.authenticate("Bearer "+stranger.token())));
    }
}
