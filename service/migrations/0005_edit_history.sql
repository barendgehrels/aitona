-- migrations/0005_edit_history.sql
--   npx wrangler d1 migrations apply <database> --local    (and --remote)
-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.

CREATE TABLE IF NOT EXISTS ai_edit_history (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER, at TEXT, action TEXT, table_name TEXT, record_id INTEGER, detail TEXT);
CREATE INDEX IF NOT EXISTS idx_ai_edit_history_table_name_record_id ON ai_edit_history(table_name, record_id);
CREATE INDEX IF NOT EXISTS idx_ai_edit_history_user_id ON ai_edit_history(user_id);
