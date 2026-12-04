package com.kheloyaar.battle.game;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.room.Room;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ResultService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final Clock clock;
    public ResultService(JdbcTemplate jdbc,ObjectMapper json,Clock clock) {this.jdbc=jdbc;this.json=json;this.clock=clock;}
    @Transactional
    public void save(Room r) {
        try {
            if(r.provider!=null){saveGenerated(r);return;}
            var view=GameView.of(r,clock.instant());
            int inserted=jdbc.update("INSERT INTO game_sessions(id,room_code,status,started_at,completed_at,result_payload) VALUES(?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING",
                    r.gameId,r.code,r.state.name(),Timestamp.from(r.startedAt),Timestamp.from(clock.instant()),json.writeValueAsString(view));
            if(inserted==0)return;
            for(var p:view.players()) jdbc.update("INSERT INTO game_session_players(id,game_session_id,player_id,display_name,avatar,final_score,final_rank,correct_answers,questions_won,joined_at,guest_id) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(),r.gameId,p.id(),p.name(),p.avatar(),p.score(),p.rank(),p.correctAnswers(),p.questionsWon(),Timestamp.from(r.players.get(p.id()).joinedAt),com.kheloyaar.battle.platform.PlatformHooksImpl.identity(r.players.get(p.id())));
            for(var q:r.results) jdbc.update("INSERT INTO game_question_results(id,game_session_id,question_id,round_number,question_number,winning_player_id,points_awarded,opened_at,closed_at) VALUES(?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(),r.gameId,q.questionId(),q.round(),q.number(),q.winner(),q.points(),Timestamp.from(q.openedAt()),Timestamp.from(q.closedAt()));
            for(var a:r.attempts) jdbc.update("INSERT INTO game_answer_attempts(id,game_session_id,question_id,player_id,submission_id,option_id,accepted_at,acceptance_order,correct) VALUES(?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(),r.gameId,a.questionId(),a.playerId(),a.submissionId(),a.optionId(),Timestamp.from(a.acceptedAt()),a.order(),a.correct());
        } catch(com.fasterxml.jackson.core.JsonProcessingException e) {throw new IllegalStateException(e);}
    }
    @Transactional(readOnly=true)
    public GameView read(UUID gameId,Session session) {
        Integer count=jdbc.queryForObject("SELECT count(*) FROM game_session_players p JOIN game_sessions g ON g.id=p.game_session_id WHERE g.id=? AND p.player_id=? AND g.game_type='BHAJAN_BATTLE'",Integer.class,gameId,session.playerId());
        if(count==null || count==0)throw GameException.denied();
        var payload=jdbc.queryForObject("SELECT result_payload FROM game_sessions WHERE id=?",String.class,gameId);
        try{return json.readValue(payload,GameView.class);}catch(Exception e){throw new IllegalStateException(e);}
    }
    private static final java.util.Map<String,String> AUDIT_TABLE=java.util.Map.of("MATHS_MAYHEM","maths_match_audits","RAPID_FIRE","rapid_fire_match_audits");
    private void saveGenerated(Room r) throws com.fasterxml.jackson.core.JsonProcessingException {
        var now=clock.instant();var view=r.provider.view(r,now);
        int inserted=jdbc.update("INSERT INTO game_sessions(id,room_code,game_type,status,started_at,completed_at,result_payload) VALUES(?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING",r.gameId,r.code,r.gameType(),r.state.name(),Timestamp.from(r.startedAt),Timestamp.from(r.completedAt==null?now:r.completedAt),json.writeValueAsString(view));
        if(inserted==0)return;
        var generic=GameView.of(r,now);
        for(var p:generic.players())jdbc.update("INSERT INTO game_session_players(id,game_session_id,player_id,display_name,avatar,final_score,final_rank,correct_answers,questions_won,joined_at,guest_id) VALUES(?,?,?,?,?,?,?,?,?,?,?)",UUID.randomUUID(),r.gameId,p.id(),p.name(),p.avatar(),p.score(),p.rank(),p.correctAnswers(),p.questionsWon(),Timestamp.from(r.players.get(p.id()).joinedAt),com.kheloyaar.battle.platform.PlatformHooksImpl.identity(r.players.get(p.id())));
        var audit=java.util.Map.of("settings",r.provider.settings(),"questions",r.provider.audit(),"results",r.results,"attempts",r.attempts);
        var table=AUDIT_TABLE.get(r.gameType());if(table==null)throw new IllegalStateException("No audit table configured for game type "+r.gameType());
        jdbc.update("INSERT INTO "+table+"(game_session_id,audit) VALUES(?,?::jsonb)",r.gameId,json.writeValueAsString(audit));
    }
    @Transactional(readOnly=true)
    public com.kheloyaar.battle.maths.dto.MathsView readMaths(UUID id,Session session){
        var rows=jdbc.queryForList("SELECT g.result_payload FROM game_sessions g JOIN game_session_players p ON p.game_session_id=g.id WHERE g.id=? AND p.player_id=? AND g.game_type='MATHS_MAYHEM'",String.class,id,session.playerId());
        if(rows.isEmpty())throw GameException.denied();
        try{return json.readValue(rows.getFirst(),com.kheloyaar.battle.maths.dto.MathsView.class);}catch(Exception e){throw new IllegalStateException(e);}
    }
    @Transactional(readOnly=true)
    public com.kheloyaar.battle.rapidfire.dto.RapidFireView readRapidFire(UUID id,Session session){
        var rows=jdbc.queryForList("SELECT g.result_payload FROM game_sessions g JOIN game_session_players p ON p.game_session_id=g.id WHERE g.id=? AND p.player_id=? AND g.game_type='RAPID_FIRE'",String.class,id,session.playerId());
        if(rows.isEmpty())throw GameException.denied();
        try{return json.readValue(rows.getFirst(),com.kheloyaar.battle.rapidfire.dto.RapidFireView.class);}catch(Exception e){throw new IllegalStateException(e);}
    }
}
