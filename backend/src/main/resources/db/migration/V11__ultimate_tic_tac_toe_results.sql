-- Shared sessions/players store identity and final standings for every game.
CREATE TABLE uttt_match_results (
 game_session_id uuid PRIMARY KEY REFERENCES game_sessions(id),
 winner_id uuid,
 completion_reason varchar(40) NOT NULL,
 move_count integer NOT NULL CHECK(move_count>=0),
 duration_seconds bigint NOT NULL CHECK(duration_seconds>=0),
 board_state jsonb NOT NULL,
 FOREIGN KEY(game_session_id,winner_id) REFERENCES game_session_players(game_session_id,player_id)
);
