package com.kheloyaar.battle.codebreaker.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.codebreaker.model.CodeRoom;
import com.kheloyaar.battle.codebreaker.dto.CodeView;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service public class CodeResults {
    private final JdbcTemplate jdbc;private final ObjectMapper json;
    public CodeResults(JdbcTemplate jdbc,ObjectMapper json){this.jdbc=jdbc;this.json=json;}
    @Transactional public void save(CodeRoom r){try{
        var m=r.match;var summary=CodeView.of(r,null,m.completedAt);
        int inserted=jdbc.update("INSERT INTO game_sessions(id,room_code,game_type,status,started_at,completed_at,result_payload) VALUES(?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING",m.id,r.code,"CODE_BREAKER",r.phase.name(),Timestamp.from(m.startedAt),Timestamp.from(m.completedAt),json.writeValueAsString(summary));if(inserted==0)return;
        for(var p:r.players.values()){
            int rank=m.winner==null?2:m.winner.equals(p.id)?1:2;
            jdbc.update("INSERT INTO game_session_players(id,game_session_id,player_id,display_name,avatar,final_score,final_rank,correct_answers,questions_won,joined_at,guest_id) VALUES(?,?,?,?,?,?,?,?,?,?,?)",UUID.randomUUID(),m.id,p.id,p.name,p.avatar,rank==1?1:0,rank,0,0,Timestamp.from(p.joinedAt),com.kheloyaar.battle.platform.PlatformHooksImpl.identity(p));
            jdbc.update("INSERT INTO code_breaker_private_results(game_session_id,player_id,payload) VALUES(?,?,?::jsonb)",m.id,p.id,json.writeValueAsString(CodeView.of(r,p.id,m.completedAt)));
        }
        long guesses=m.history.values().stream().flatMap(java.util.Collection::stream).filter(g->g.status().equals("ACCEPTED")).count();
        jdbc.update("INSERT INTO code_breaker_match_results(game_session_id,difficulty,guess_count,turn_count,winner_id,completion_reason,rematch) VALUES(?,?,?,?,?,?,?)",m.id,r.settings.difficulty().name(),guesses,m.history.values().stream().mapToInt(java.util.List::size).sum(),m.winner,m.reason,r.matchesStarted>1);
    }catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException("Unable to save completed result");}}
    @Transactional(readOnly=true) public CodeView read(UUID id,Session session){var rows=jdbc.queryForList("SELECT payload::text FROM code_breaker_private_results WHERE game_session_id=? AND player_id=?",String.class,id,session.playerId());if(rows.isEmpty())throw GameException.denied();try{return json.readValue(rows.getFirst(),CodeView.class);}catch(Exception e){throw new IllegalStateException("Unable to read result");}}
}
