-- migrations/0006_login_failures.sql
--   npx wrangler d1 migrations apply <database> --local    (and --remote)
-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.

ALTER TABLE ai_users ADD COLUMN failed_logins INTEGER;
ALTER TABLE ai_users ADD COLUMN locked_until TEXT;
