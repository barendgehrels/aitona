-- migrations/0008_wrong_data.sql
--   npx wrangler d1 migrations apply <database> --local    (and --remote)
-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.

ALTER TABLE gc_EVEN ADD COLUMN is_wrong INTEGER;
ALTER TABLE gc_NAME ADD COLUMN is_wrong INTEGER;
