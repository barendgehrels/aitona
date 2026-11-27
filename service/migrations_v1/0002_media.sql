-- migrations/0002_media.sql
--   npx wrangler d1 migrations apply <database> --local    (and --remote)
-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.

CREATE TABLE IF NOT EXISTS gnlg_media (id INTEGER PRIMARY KEY, file TEXT, r2_key TEXT, display_key TEXT, content_type TEXT, byte_count INTEGER, width INTEGER, height INTEGER, sha256 TEXT, audience TEXT);
CREATE UNIQUE INDEX IF NOT EXISTS idx_gnlg_media_file ON gnlg_media(file);
CREATE INDEX IF NOT EXISTS idx_gnlg_media_sha256 ON gnlg_media(sha256);
