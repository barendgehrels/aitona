-- migrations/0007_login_failures_per_network.sql
--   npx wrangler d1 migrations apply <database> --local    (and --remote)
-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.

CREATE TABLE IF NOT EXISTS ai_login_failures (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER REFERENCES ai_users(id) ON DELETE CASCADE, network TEXT, failures INTEGER, locked_until TEXT, updated_at TEXT);
CREATE UNIQUE INDEX IF NOT EXISTS idx_ai_login_failures_user_id_network ON ai_login_failures(user_id, network);
CREATE INDEX IF NOT EXISTS idx_ai_login_failures_user_id ON ai_login_failures(user_id);
ALTER TABLE ai_users DROP COLUMN failed_logins;
ALTER TABLE ai_users DROP COLUMN locked_until;
