CREATE TABLE bhajan_questions (
 id uuid PRIMARY KEY, question_text text NOT NULL UNIQUE,
 category varchar(30) NOT NULL CHECK (category IN ('KRISHNA','RADHA','RAM','HANUMAN','SHIV','TRADITIONAL')),
 difficulty varchar(10) NOT NULL CHECK (difficulty IN ('EASY','MEDIUM','HARD')),
 explanation text, source_title text NOT NULL, source_author text NOT NULL,
 source_reference text NOT NULL, rights_status varchar(30) NOT NULL,
 language varchar(10) NOT NULL, active boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX questions_selection_idx ON bhajan_questions(category,difficulty) WHERE active;
CREATE TABLE bhajan_question_options (
 id uuid PRIMARY KEY, question_id uuid NOT NULL REFERENCES bhajan_questions(id) ON DELETE CASCADE,
 option_text text NOT NULL, is_correct boolean NOT NULL,
 display_order integer NOT NULL CHECK(display_order BETWEEN 0 AND 3),
 UNIQUE(question_id,display_order), UNIQUE(question_id,option_text)
);
CREATE UNIQUE INDEX one_correct_option_idx ON bhajan_question_options(question_id) WHERE is_correct;
CREATE FUNCTION validate_question_options() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE qid uuid; total integer; correct integer;
BEGIN
 IF TG_TABLE_NAME = 'bhajan_questions' THEN qid := COALESCE(NEW.id,OLD.id);
 ELSE qid := COALESCE(NEW.question_id,OLD.question_id); END IF;
 IF EXISTS (SELECT 1 FROM bhajan_questions WHERE id=qid) THEN
   SELECT count(*),count(*) FILTER(WHERE is_correct) INTO total,correct FROM bhajan_question_options WHERE question_id=qid;
   IF total <> 4 OR correct <> 1 THEN RAISE EXCEPTION 'Question requires four options and exactly one correct answer'; END IF;
 END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER question_options_check AFTER INSERT OR UPDATE ON bhajan_questions DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_question_options();
CREATE CONSTRAINT TRIGGER option_count_check AFTER INSERT OR UPDATE OR DELETE ON bhajan_question_options DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_question_options();
CREATE TABLE game_sessions (
 id uuid PRIMARY KEY, room_code varchar(6) NOT NULL, game_type varchar(30) NOT NULL DEFAULT 'BHAJAN_BATTLE',
 status varchar(30) NOT NULL, started_at timestamptz NOT NULL, completed_at timestamptz,
 created_at timestamptz NOT NULL DEFAULT now(), result_payload text NOT NULL
);
CREATE INDEX games_room_idx ON game_sessions(room_code,completed_at DESC);
CREATE TABLE game_session_players (
 id uuid PRIMARY KEY, game_session_id uuid NOT NULL REFERENCES game_sessions(id),
 player_id uuid NOT NULL, display_name varchar(24) NOT NULL, avatar varchar(20) NOT NULL,
 final_score integer NOT NULL CHECK(final_score>=0), final_rank integer NOT NULL CHECK(final_rank>0),
 correct_answers integer NOT NULL, questions_won integer NOT NULL, joined_at timestamptz NOT NULL,
 UNIQUE(game_session_id,player_id)
);
CREATE TABLE game_question_results (
 id uuid PRIMARY KEY, game_session_id uuid NOT NULL REFERENCES game_sessions(id),
 question_id uuid NOT NULL REFERENCES bhajan_questions(id), round_number integer NOT NULL,
 question_number integer NOT NULL, winning_player_id uuid,
 points_awarded integer NOT NULL CHECK(points_awarded IN(0,100)), opened_at timestamptz NOT NULL,
 closed_at timestamptz NOT NULL, UNIQUE(game_session_id,question_id),
 FOREIGN KEY(game_session_id,winning_player_id) REFERENCES game_session_players(game_session_id,player_id)
);
CREATE TABLE game_answer_attempts (
 id uuid PRIMARY KEY, game_session_id uuid NOT NULL REFERENCES game_sessions(id),
 question_id uuid NOT NULL REFERENCES bhajan_questions(id), player_id uuid NOT NULL,
 submission_id uuid NOT NULL, option_id uuid NOT NULL REFERENCES bhajan_question_options(id),
 accepted_at timestamptz NOT NULL, acceptance_order bigint NOT NULL, correct boolean NOT NULL,
 UNIQUE(game_session_id,question_id,player_id), UNIQUE(game_session_id,player_id,submission_id),
 FOREIGN KEY(game_session_id,player_id) REFERENCES game_session_players(game_session_id,player_id)
);
