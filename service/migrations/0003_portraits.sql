-- migrations/0003_portraits.sql
--   npx wrangler d1 migrations apply <database> --local    (and --remote)
-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.

ALTER TABLE link_INDI_OBJE ADD COLUMN is_portrait INTEGER;
ALTER TABLE link_INDI_OBJE ADD COLUMN crop_x REAL;
ALTER TABLE link_INDI_OBJE ADD COLUMN crop_y REAL;
ALTER TABLE link_INDI_OBJE ADD COLUMN crop_w REAL;
ALTER TABLE link_INDI_OBJE ADD COLUMN crop_h REAL;
