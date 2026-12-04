package com.kheloyaar.battle.uttt.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.player.PlayerSessionService.Session;
import com.kheloyaar.battle.uttt.dto.UtttView;
import com.kheloyaar.battle.uttt.model.UtttRoom;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UtttResults {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public UtttResults(JdbcTemplate jdbc,ObjectMapper json) {this.jdbc=jdbc;this.json=json;}
    @Transactional
    public void save(UtttRoom room,UtttView view) {
        try {
            String payload=json.writeValueAsString(view);
            int inserted=jdbc.update("INSERT INTO game_sessions(id,room_code,game_type,status,started_at,completed_at,result_payload) VALUES(?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING",
                    view.gameId(),view.roomCode(),"ULTIMATE_TIC_TAC_TOE",view.status().name(),Timestamp.from(view.startedAt()),Timestamp.from(view.completedAt()),payload);
            if(inserted==0)return;
            for (var p:view.players()) {
                int rank=view.winnerId()==null?1:view.winnerId().equals(p.id())?1:2;
                jdbc.update("INSERT INTO game_session_players(id,game_session_id,player_id,display_name,avatar,final_score,final_rank,correct_answers,questions_won,joined_at,guest_id) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                        UUID.randomUUID(),view.gameId(),p.id(),p.name(),p.avatar(),p.microBoardsWon(),rank,0,0,Timestamp.from(room.players.get(p.id()).joinedAt),com.kheloyaar.battle.platform.PlatformHooksImpl.identity(room.players.get(p.id())));
            }
            jdbc.update("INSERT INTO uttt_match_results(game_session_id,winner_id,completion_reason,move_count,duration_seconds,board_state) VALUES(?,?,?,?,?,?::jsonb)",
                    view.gameId(),view.winnerId(),view.completionReason(),view.moveCount(),view.durationSeconds(),payload);
        } catch(com.fasterxml.jackson.core.JsonProcessingException e) {throw new IllegalStateException(e);}
    }
    @Transactional(readOnly=true)
    public UtttView read(UUID id,Session session) {
        var rows=jdbc.queryForList("SELECT s.result_payload FROM game_sessions s JOIN game_session_players p ON p.game_session_id=s.id WHERE s.id=? AND s.game_type='ULTIMATE_TIC_TAC_TOE' AND p.player_id=?",String.class,id,session.playerId());
        if(rows.isEmpty())throw GameException.denied();
        try {return json.readValue(rows.getFirst(),UtttView.class);}catch(Exception e){throw new IllegalStateException(e);}
    }
}
