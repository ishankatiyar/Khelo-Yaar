CREATE TABLE rapid_fire_questions (
 id uuid PRIMARY KEY, question_text text NOT NULL UNIQUE,
 category varchar(40) NOT NULL CHECK (category IN ('GENERAL_KNOWLEDGE','BOLLYWOOD','QUICK_MATHS','CRICKET_AND_SPORTS','TRICK_QUESTIONS','LOGICAL_REASONING','INCREDIBLE_INDIA','SCIENCE_AND_TECHNOLOGY','GUESS_THE_EMOJI','GEOGRAPHY','BHAKTI_AND_SCRIPTURES','ANIMALS_AND_NATURE','TECHNOLOGY_AND_PROGRAMMING','FOOD_AND_CULTURE','HISTORY')),
 difficulty varchar(10) NOT NULL CHECK (difficulty IN ('EASY','MEDIUM','HARD')),
 explanation text, source_title text NOT NULL, source_author text NOT NULL,
 source_reference text NOT NULL, rights_status varchar(30) NOT NULL,
 language varchar(10) NOT NULL, active boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX rapid_fire_questions_selection_idx ON rapid_fire_questions(category,difficulty) WHERE active;
CREATE TABLE rapid_fire_question_options (
 id uuid PRIMARY KEY, question_id uuid NOT NULL REFERENCES rapid_fire_questions(id) ON DELETE CASCADE,
 option_text text NOT NULL, is_correct boolean NOT NULL,
 display_order integer NOT NULL CHECK(display_order BETWEEN 0 AND 3),
 UNIQUE(question_id,display_order), UNIQUE(question_id,option_text)
);
CREATE UNIQUE INDEX rapid_fire_one_correct_option_idx ON rapid_fire_question_options(question_id) WHERE is_correct;
CREATE FUNCTION validate_rapid_fire_question_options() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE qid uuid; total integer; correct integer;
BEGIN
 IF TG_TABLE_NAME = 'rapid_fire_questions' THEN qid := COALESCE(NEW.id,OLD.id);
 ELSE qid := COALESCE(NEW.question_id,OLD.question_id); END IF;
 IF EXISTS (SELECT 1 FROM rapid_fire_questions WHERE id=qid) THEN
   SELECT count(*),count(*) FILTER(WHERE is_correct) INTO total,correct FROM rapid_fire_question_options WHERE question_id=qid;
   IF total <> 4 OR correct <> 1 THEN RAISE EXCEPTION 'Question requires four options and exactly one correct answer'; END IF;
 END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER rapid_fire_question_options_check AFTER INSERT OR UPDATE ON rapid_fire_questions DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_rapid_fire_question_options();
CREATE CONSTRAINT TRIGGER rapid_fire_option_count_check AFTER INSERT OR UPDATE OR DELETE ON rapid_fire_question_options DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_rapid_fire_question_options();

-- Generated-style audit, mirroring maths_match_audits: Rapid Fire selects from a curated bank rather than
-- generating questions, but still has no dependency on game_question_results/game_answer_attempts' Bhajan-only FKs.
CREATE TABLE rapid_fire_match_audits (
 game_session_id uuid PRIMARY KEY REFERENCES game_sessions(id),
 audit jsonb NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now()
);
