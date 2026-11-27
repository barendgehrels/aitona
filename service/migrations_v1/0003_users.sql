-- migrations/0003_users.sql
--   npx wrangler d1 migrations apply <database> --local    (and --remote)
-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.

CREATE TABLE IF NOT EXISTS gnlg_users (id INTEGER PRIMARY KEY, email TEXT, name TEXT, password_hash TEXT, may_edit INTEGER, may_upload_media INTEGER, is_admin INTEGER, status TEXT, invited_by INTEGER, created_at TEXT, activated_at TEXT, last_login_at TEXT, tokens_valid_after INTEGER);
CREATE TABLE IF NOT EXISTS gnlg_sessions (id INTEGER PRIMARY KEY, user_id INTEGER, token_hash TEXT, previous_hash TEXT, rotated_at TEXT, created_at TEXT, expires_at TEXT);
CREATE TABLE IF NOT EXISTS gnlg_password_tokens (id INTEGER PRIMARY KEY, user_id INTEGER, purpose TEXT, token_hash TEXT, created_at TEXT, expires_at TEXT);
CREATE UNIQUE INDEX IF NOT EXISTS idx_gnlg_users_email ON gnlg_users(email);
CREATE UNIQUE INDEX IF NOT EXISTS idx_gnlg_sessions_token_hash ON gnlg_sessions(token_hash);
CREATE INDEX IF NOT EXISTS idx_gnlg_sessions_user_id ON gnlg_sessions(user_id);
CREATE INDEX IF NOT EXISTS idx_gnlg_sessions_expires_at ON gnlg_sessions(expires_at);
CREATE UNIQUE INDEX IF NOT EXISTS idx_gnlg_password_tokens_token_hash ON gnlg_password_tokens(token_hash);
CREATE UNIQUE INDEX IF NOT EXISTS idx_gnlg_password_tokens_user_id ON gnlg_password_tokens(user_id);
