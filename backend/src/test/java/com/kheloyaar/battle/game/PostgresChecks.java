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
    @Autowired com.kheloyaar.battle.codebreaker.service.CodeService codes;
    @Autowired com.kheloyaar.battle.codebreaker.service.CodeResults codeResults;
    @Autowired com.kheloyaar.battle.admin.service.AdminRoomService adminRooms;
    @Autowired com.kheloyaar.battle.admin.service.AdminMatchService adminMatches;
    @Autowired com.kheloyaar.battle.platform.LiveRoomService liveRooms;
    @Test void codeBreakerPersistsPrivateResultsAndSupportsSafeAdminControls() throws Exception {
        var settings=new com.kheloyaar.battle.codebreaker.model.CodeSettings(com.kheloyaar.battle.codebreaker.model.CodeSettings.Difficulty.EXPERT,0,10,com.kheloyaar.battle.codebreaker.model.CodeSettings.Mode.RANDOM);
        var host=codes.create("Vault Host","calculator",settings,UUID.randomUUID());var code=host.state().roomCode();var guest=codes.join(code,"Vault Guest","cube",UUID.randomUUID());
        var h=sessions.authenticate("Bearer "+host.token());var g=sessions.authenticate("Bearer "+guest.token());codes.connected(h,"code-h");codes.connected(g,"code-g");codes.ready(code,g,true);codes.start(code,h);
        long end=System.currentTimeMillis()+8000;while(!codes.snapshot(code,h).status().equals("IN_PROGRESS")&&System.currentTimeMillis()<end)Thread.sleep(20);
        var a=codes.snapshot(code,h);var b=codes.snapshot(code,g);assertEquals("IN_PROGRESS",a.status());assertEquals(6,a.ownCode().length());assertTrue(a.revealedCodes().isEmpty());assertTrue(a.finalHistories().isEmpty());
        var mapper=new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();var monitored=mapper.writeValueAsString(liveRooms.detail(code));assertFalse(monitored.contains(a.ownCode()));assertFalse(monitored.contains(b.ownCode()));
        for(int i=0;i<2;i++){var state=codes.snapshot(code,h);var actor=state.currentPlayerId().equals(h.playerId())?h:g;String answer=actor==h?b.ownCode():a.ownCode();codes.guess(code,actor,new com.kheloyaar.battle.codebreaker.model.CodeRoom.Submission(state.gameId(),state.turnId(),UUID.randomUUID(),state.version(),answer));}
        var result=codes.snapshot(code,h);assertEquals("COMPLETED",result.status());assertEquals("BOTH_CRACKED",result.completionReason());assertTrue(result.resultsSaved());assertEquals(2,codeResults.read(result.gameId(),g).revealedCodes().size());
        String publicResult=jdbc.queryForObject("SELECT result_payload FROM game_sessions WHERE id=?",String.class,result.gameId());assertFalse(publicResult.contains(a.ownCode()));assertFalse(publicResult.contains(b.ownCode()));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM code_breaker_private_results WHERE game_session_id=?",Integer.class,result.gameId()));assertEquals(2,jdbc.queryForObject("SELECT guess_count FROM code_breaker_match_results WHERE game_session_id=?",Integer.class,result.gameId()));
        assertTrue(adminMatches.detail(result.gameId()).match().winners().isEmpty());assertFalse(mapper.writeValueAsString(adminMatches.detail(result.gameId())).contains(a.ownCode()));
        var outsider=codes.create("Outsider","cube",settings,UUID.randomUUID());assertThrows(RuntimeException.class,()->codeResults.read(result.gameId(),sessions.authenticate("Bearer "+outsider.token())));
        codes.rematch(code,h);codes.rematch(code,g);assertNotEquals(result.gameId(),codes.snapshot(code,h).gameId());adminRooms.cancelMatch(code,"Test administrative cancellation");assertEquals("ADMIN_CANCELLED",codes.snapshot(code,h).completionReason());assertNull(codes.snapshot(code,h).winnerId());
        codes.returnToLobby(code,h);removeThroughHttp(code,host.token(),g.playerId());assertEquals(2,codeResults.read(result.gameId(),g).revealedCodes().size());assertThrows(RuntimeException.class,()->codes.snapshot(code,g));
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired QuestionService questions;
    @Autowired GameService games;
    @Autowired PlayerSessionService sessions;
    @Autowired ResultService results;
    @Autowired com.kheloyaar.battle.dots.service.DotsService dots;
    @Autowired com.kheloyaar.battle.dots.service.DotsResults dotsResults;
    @Autowired com.kheloyaar.battle.maths.service.MathsProviders mathsProviders;
    @Test void generatedQuizPersistsAuditsAndEnforcesGameBoundaries() throws Exception {
        var settings=new com.kheloyaar.battle.maths.model.MathsSettings(com.kheloyaar.battle.maths.generator.Difficulty.MIXED,java.util.List.of(com.kheloyaar.battle.maths.generator.Category.FRACTION),1,5,2);
        var host=games.create("Maths Host","sun",settings.quiz(),mathsProviders.create(settings));String code=host.state().roomCode();var guest=games.join(code,"Maths Guest","diya");var h=sessions.authenticate("Bearer "+host.token());var g=sessions.authenticate("Bearer "+guest.token());
        games.connected(h,"maths-h");games.connected(g,"maths-g");games.ready(code,g,true);games.start(code,h);
        long end=System.currentTimeMillis()+15000;UUID last=null;
        while(System.currentTimeMillis()<end){var room=games.room(code);synchronized(room){if(room.state==GameState.GAME_COMPLETED)break;if(room.state==GameState.QUESTION_ACTIVE&&!room.question.id().equals(last)){last=room.question.id();games.answer(code,h,new GameService.Answer(room.gameId,last,room.question.options().stream().filter(Question.Option::correct).findFirst().orElseThrow().id(),UUID.randomUUID()));}}Thread.sleep(20);}
        var room=games.room(code);synchronized(room){assertEquals(GameState.GAME_COMPLETED,room.state);assertTrue(room.persisted);results.save(room);assertEquals(200,results.readMaths(room.gameId,g).players().getFirst().score());assertThrows(RuntimeException.class,()->results.read(room.gameId,g));
            assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM maths_match_audits WHERE game_session_id=?",Integer.class,room.gameId));
            assertEquals(2,jdbc.queryForObject("SELECT jsonb_array_length(audit->'results') FROM maths_match_audits WHERE game_session_id=?",Integer.class,room.gameId));
            assertEquals(2,jdbc.queryForObject("SELECT jsonb_array_length(audit->'attempts') FROM maths_match_audits WHERE game_session_id=?",Integer.class,room.gameId));
            assertTrue(jdbc.queryForObject("SELECT audit->'questions'->0->>'generatorVersion' FROM maths_match_audits WHERE game_session_id=?",String.class,room.gameId).startsWith("maths-"));
        }
        var headers=new org.springframework.http.HttpHeaders();headers.setBearerAuth(host.token());
        assertEquals(404,http.exchange("/api/v1/bhajan-battle/rooms/"+code,org.springframework.http.HttpMethod.GET,new org.springframework.http.HttpEntity<>(headers),String.class).getStatusCode().value());
        assertEquals(200,http.exchange("/api/v1/maths-mayhem/rooms/"+code,org.springframework.http.HttpMethod.GET,new org.springframework.http.HttpEntity<>(headers),String.class).getStatusCode().value());
        UUID previous=room.gameId;games.playAgain(code,h);removeThroughHttp(code,host.token(),g.playerId());assertEquals(200,results.readMaths(previous,g).players().getFirst().score());assertThrows(RuntimeException.class,()->games.snapshot(code,g));
    }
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
        dots.returnToLobby(code,h);removeThroughHttp(code,host.token(),g.playerId());assertEquals(end.winnerId(),dotsResults.read(end.gameId(),g).winnerId());assertThrows(RuntimeException.class,()->dots.snapshot(code,g));
    }
    @Autowired org.springframework.boot.test.web.client.TestRestTemplate http;
    void removeThroughHttp(String code,String token,UUID target){
        var headers=new org.springframework.http.HttpHeaders();headers.setBearerAuth(token);
        assertEquals(204,http.exchange("/api/v1/rooms/"+code+"/players/"+target,org.springframework.http.HttpMethod.DELETE,new org.springframework.http.HttpEntity<>(headers),String.class).getStatusCode().value());
    }
    @Test void browserPreflightAllowsConfiguredOriginOnly(){
        var headers=new org.springframework.http.HttpHeaders();headers.setOrigin("http://localhost:3000");headers.set("Access-Control-Request-Method","GET");headers.set("Access-Control-Request-Headers","content-type");
        var response=http.exchange("/api/v1/bhajan-battle/categories",org.springframework.http.HttpMethod.OPTIONS,new org.springframework.http.HttpEntity<>(headers),String.class);
        assertEquals(200,response.getStatusCode().value());assertEquals("http://localhost:3000",response.getHeaders().getAccessControlAllowOrigin());
        headers.setOrigin("https://untrusted.example");assertEquals(403,http.exchange("/api/v1/bhajan-battle/categories",org.springframework.http.HttpMethod.OPTIONS,new org.springframework.http.HttpEntity<>(headers),String.class).getStatusCode().value());
    }
    @Test void flywaySeedAndJPAAgree(){assertEquals(78,questions.all().size());assertEquals(312,jdbc.queryForObject("SELECT count(*) FROM bhajan_question_options",Integer.class));assertEquals(11,jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success",Integer.class));assertEquals(10,questions.select(RoomSettings.defaults()).roundOne().size());}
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
        games.playAgain(code,h);removeThroughHttp(code,host.token(),g.playerId());assertEquals(end.winners(),results.read(end.gameId(),g).winners());assertThrows(RuntimeException.class,()->games.reconnect(code,g));
    }
}
