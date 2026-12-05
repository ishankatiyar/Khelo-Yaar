-- Aggregate statistics contain no codes or guess strings. Private completed results are participant-only.
CREATE TABLE code_breaker_match_results (
 game_session_id uuid PRIMARY KEY REFERENCES game_sessions(id) ON DELETE CASCADE,
 difficulty varchar(10) NOT NULL,
 guess_count integer NOT NULL,
 turn_count integer NOT NULL,
 winner_id uuid,
 completion_reason varchar(40) NOT NULL,
 rematch boolean NOT NULL
);
CREATE TABLE code_breaker_private_results (
 game_session_id uuid NOT NULL REFERENCES game_sessions(id) ON DELETE CASCADE,
 player_id uuid NOT NULL,
 payload jsonb NOT NULL,
 PRIMARY KEY(game_session_id,player_id)
);
INSERT INTO game_configurations(game_type,status,featured,display_order,settings)
VALUES('CODE_BREAKER','ENABLED',false,5,'{"difficulty":"CLASSIC","allowedDifficulties":["EASY","CLASSIC","HARD","EXPERT"],"turnSeconds":30,"allowedTurnSeconds":[0,15,30,45,60],"maxTurns":15,"selectionMode":"MANUAL"}');
