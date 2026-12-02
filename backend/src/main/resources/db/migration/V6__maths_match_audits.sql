-- Generated questions have no dependency on the curated Bhajan question bank.
-- Shared match/player rows and this audit are inserted in one transaction.
CREATE TABLE maths_match_audits (
 game_session_id uuid PRIMARY KEY REFERENCES game_sessions(id),
 audit jsonb NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now()
);
