-- Administration, moderation, analytics and platform configuration.
-- All timestamps are timestamptz (stored in UTC). Nothing here alters question-bank tables.

-- Exactly one administrator: the primary key is pinned to 1.
CREATE TABLE admin_account (
 id smallint PRIMARY KEY DEFAULT 1 CHECK (id = 1),
 username varchar(64) NOT NULL,
 password_hash varchar(100) NOT NULL,
 totp_secret_encrypted text,
 totp_enabled boolean NOT NULL DEFAULT false,
 totp_last_step bigint,
 failed_attempts integer NOT NULL DEFAULT 0,
 locked_until timestamptz,
 password_changed_at timestamptz NOT NULL DEFAULT now(),
 created_at timestamptz NOT NULL DEFAULT now(),
 last_login_at timestamptz
);
CREATE TABLE admin_recovery_codes (
 code_hash char(64) PRIMARY KEY,
 created_at timestamptz NOT NULL DEFAULT now(),
 used_at timestamptz
);
-- Only a SHA-256 digest of the opaque session cookie is stored.
CREATE TABLE admin_sessions (
 token_hash char(64) PRIMARY KEY,
 created_at timestamptz NOT NULL,
 last_seen_at timestamptz NOT NULL,
 expires_at timestamptz NOT NULL,
 revoked_at timestamptz
);
CREATE INDEX admin_sessions_expiry_idx ON admin_sessions(expires_at);

-- Append-only audit trail; normal operation can never update or delete a row.
CREATE TABLE admin_audit_logs (
 id uuid PRIMARY KEY,
 occurred_at timestamptz NOT NULL,
 action varchar(60) NOT NULL,
 actor varchar(64) NOT NULL,
 target_type varchar(40),
 target_id varchar(100),
 result varchar(20) NOT NULL CHECK (result IN ('SUCCESS','FAILURE','DENIED')),
 reason text,
 previous_values jsonb,
 updated_values jsonb,
 correlation_id varchar(64)
);
CREATE INDEX admin_audit_time_idx ON admin_audit_logs(occurred_at DESC);
CREATE INDEX admin_audit_action_idx ON admin_audit_logs(action, occurred_at DESC);
CREATE INDEX admin_audit_target_idx ON admin_audit_logs(target_type, target_id);
CREATE FUNCTION admin_audit_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'admin_audit_logs is append-only'; END $$;
CREATE TRIGGER admin_audit_no_update BEFORE UPDATE OR DELETE ON admin_audit_logs FOR EACH ROW EXECUTE FUNCTION admin_audit_append_only();
CREATE TRIGGER admin_audit_no_truncate BEFORE TRUNCATE ON admin_audit_logs FOR EACH STATEMENT EXECUTE FUNCTION admin_audit_append_only();

-- Persistent anonymous guest identities. The raw token is never stored.
CREATE TABLE guest_identities (
 id uuid PRIMARY KEY,
 token_hash char(64) NOT NULL UNIQUE,
 created_at timestamptz NOT NULL,
 expires_at timestamptz NOT NULL,
 last_seen_at timestamptz NOT NULL,
 latest_display_name varchar(24),
 latest_avatar varchar(20)
);
CREATE INDEX guest_identities_seen_idx ON guest_identities(last_seen_at DESC);
CREATE INDEX guest_identities_created_idx ON guest_identities(created_at);
CREATE INDEX guest_identities_name_idx ON guest_identities(lower(latest_display_name));

-- Historical rows predate identity linkage and stay NULL; they are never back-filled.
ALTER TABLE game_session_players ADD COLUMN guest_id uuid;
CREATE INDEX game_session_players_guest_idx ON game_session_players(guest_id) WHERE guest_id IS NOT NULL;
CREATE INDEX game_sessions_completed_idx ON game_sessions(completed_at DESC);
CREATE INDEX game_sessions_started_idx ON game_sessions(started_at DESC);

CREATE TABLE game_configurations (
 game_type varchar(30) PRIMARY KEY,
 status varchar(20) NOT NULL CHECK (status IN ('ENABLED','DISABLED','MAINTENANCE','COMING_SOON')),
 featured boolean NOT NULL DEFAULT false,
 display_order integer NOT NULL CHECK (display_order BETWEEN 0 AND 99),
 maintenance_message varchar(240),
 settings jsonb NOT NULL DEFAULT '{}'::jsonb,
 updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE platform_settings (
 id smallint PRIMARY KEY DEFAULT 1 CHECK (id = 1),
 settings jsonb NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE player_bans (
 id uuid PRIMARY KEY,
 guest_id uuid NOT NULL,
 reason text NOT NULL,
 created_at timestamptz NOT NULL,
 expires_at timestamptz,
 revoked_at timestamptz,
 revoke_reason text,
 CHECK (expires_at IS NULL OR expires_at > created_at)
);
CREATE INDEX player_bans_guest_idx ON player_bans(guest_id, created_at DESC);
CREATE INDEX player_bans_active_idx ON player_bans(guest_id) WHERE revoked_at IS NULL;

CREATE TABLE player_reports (
 id uuid PRIMARY KEY,
 report_type varchar(30) NOT NULL CHECK (report_type IN ('INCORRECT_QUESTION','AMBIGUOUS_QUESTION','OFFENSIVE_NAME','ABUSIVE_BEHAVIOUR','GAMEPLAY_BUG','CONNECTION_PROBLEM','UI_ISSUE','GENERAL_FEEDBACK','GAME_SUGGESTION')),
 description text NOT NULL CHECK (char_length(description) BETWEEN 1 AND 2000),
 reporter_guest_id uuid,
 related_player_id uuid,
 related_guest_id uuid,
 related_player_name varchar(24),
 related_room_code varchar(6),
 related_match_id uuid,
 related_question_id uuid,
 related_game_type varchar(30),
 status varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','IN_PROGRESS','RESOLVED','DISMISSED')),
 priority varchar(10) NOT NULL DEFAULT 'NORMAL' CHECK (priority IN ('LOW','NORMAL','HIGH','URGENT')),
 admin_notes text,
 dedupe_key char(64) NOT NULL,
 created_at timestamptz NOT NULL,
 updated_at timestamptz NOT NULL,
 resolved_at timestamptz
);
CREATE INDEX player_reports_status_idx ON player_reports(status, created_at DESC);
CREATE INDEX player_reports_created_idx ON player_reports(created_at DESC);
CREATE INDEX player_reports_question_idx ON player_reports(related_question_id) WHERE related_question_id IS NOT NULL;
CREATE INDEX player_reports_guest_idx ON player_reports(related_guest_id) WHERE related_guest_id IS NOT NULL;
CREATE INDEX player_reports_dedupe_idx ON player_reports(dedupe_key, created_at DESC);

CREATE TABLE announcements (
 id uuid PRIMARY KEY,
 title varchar(120) NOT NULL,
 message varchar(1000) NOT NULL,
 announcement_type varchar(20) NOT NULL CHECK (announcement_type IN ('GENERAL','NEW_GAME','MAINTENANCE','SERVICE_UPDATE')),
 priority varchar(10) NOT NULL CHECK (priority IN ('LOW','NORMAL','HIGH','CRITICAL')),
 target_game varchar(30),
 starts_at timestamptz NOT NULL,
 expires_at timestamptz,
 active boolean NOT NULL DEFAULT true,
 archived_at timestamptz,
 created_at timestamptz NOT NULL,
 updated_at timestamptz NOT NULL,
 CHECK (expires_at IS NULL OR expires_at > starts_at)
);
CREATE INDEX announcements_live_idx ON announcements(starts_at, expires_at) WHERE active AND archived_at IS NULL;

CREATE TABLE operating_expenses (
 id uuid PRIMARY KEY,
 category varchar(30) NOT NULL CHECK (category IN ('HOSTING','DATABASE','DOMAIN','MONITORING','INFRASTRUCTURE','OTHER')),
 amount numeric(12,2) NOT NULL CHECK (amount > 0),
 currency char(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
 billing_date date NOT NULL,
 description varchar(240),
 created_at timestamptz NOT NULL,
 updated_at timestamptz NOT NULL
);
CREATE INDEX operating_expenses_date_idx ON operating_expenses(billing_date DESC);

-- Lightweight event log. Metadata is an allow-listed, sanitized object (never raw headers or tokens).
CREATE TABLE analytics_events (
 id uuid PRIMARY KEY,
 event_type varchar(40) NOT NULL,
 occurred_at timestamptz NOT NULL,
 source varchar(10) NOT NULL CHECK (source IN ('SERVER','CLIENT')),
 guest_id uuid,
 session_id varchar(64),
 game_type varchar(30),
 room_code varchar(6),
 match_id uuid,
 metadata jsonb NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX analytics_events_time_idx ON analytics_events(occurred_at);
CREATE INDEX analytics_events_type_time_idx ON analytics_events(event_type, occurred_at);
CREATE INDEX analytics_events_guest_idx ON analytics_events(guest_id, occurred_at) WHERE guest_id IS NOT NULL;
CREATE INDEX analytics_events_match_idx ON analytics_events(match_id) WHERE match_id IS NOT NULL;

-- Periodic live-load samples feed peak-concurrency and activity charts.
CREATE TABLE platform_load_samples (
 sampled_at timestamptz PRIMARY KEY,
 online_players integer NOT NULL,
 websocket_connections integer NOT NULL,
 active_rooms integer NOT NULL,
 lobby_rooms integer NOT NULL,
 playing_rooms integer NOT NULL,
 per_game jsonb NOT NULL
);
