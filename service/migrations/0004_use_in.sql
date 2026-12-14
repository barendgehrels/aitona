-- migrations/0004_use_in.sql
--   npx wrangler d1 migrations apply <database> --local    (and --remote)
-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.

ALTER TABLE gc_INDI ADD COLUMN use_in TEXT;
ALTER TABLE gc_NOTE ADD COLUMN use_in TEXT;
ALTER TABLE gc_EVEN ADD COLUMN use_in TEXT;
ALTER TABLE gc_NAME ADD COLUMN use_in TEXT;
