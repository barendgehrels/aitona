-- migrations/0002_types_and_order.sql
--   npx wrangler d1 migrations apply <database> --local    (and --remote)
-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.

CREATE TABLE IF NOT EXISTS ai_upload_tokens (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER REFERENCES ai_users(id) ON DELETE CASCADE, token_hash TEXT, created_at TEXT, expires_at TEXT);
CREATE UNIQUE INDEX IF NOT EXISTS idx_ai_upload_tokens_token_hash ON ai_upload_tokens(token_hash);
CREATE INDEX IF NOT EXISTS idx_ai_upload_tokens_user_id ON ai_upload_tokens(user_id);
ALTER TABLE gc_NAME ADD COLUMN gcTYPE TEXT;
ALTER TABLE link_INDI_CIT ADD COLUMN seq INTEGER;
ALTER TABLE link_INDI_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_FAM_CIT ADD COLUMN seq INTEGER;
ALTER TABLE link_FAM_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_EVEN_CIT ADD COLUMN seq INTEGER;
ALTER TABLE link_EVEN_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_NAME_CIT ADD COLUMN seq INTEGER;
ALTER TABLE link_NAME_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_NOTE_CIT ADD COLUMN seq INTEGER;
ALTER TABLE link_ASSO_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_ASSO_CIT ADD COLUMN seq INTEGER;
ALTER TABLE link_OBJE_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_OBJE_CIT ADD COLUMN seq INTEGER;
ALTER TABLE link_CIT_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_SOUR_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_REPO_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_RCIT_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE link_INDIFAM_NOTE ADD COLUMN seq INTEGER;
ALTER TABLE ai_users ADD COLUMN language TEXT;
UPDATE link_INDI_CIT SET seq = (SELECT count(*) FROM link_INDI_CIT l WHERE l.indi_id IS link_INDI_CIT.indi_id AND l.id <= link_INDI_CIT.id);
UPDATE link_INDI_NOTE SET seq = (SELECT count(*) FROM link_INDI_NOTE l WHERE l.indi_id IS link_INDI_NOTE.indi_id AND l.id <= link_INDI_NOTE.id);
UPDATE link_FAM_CIT SET seq = (SELECT count(*) FROM link_FAM_CIT l WHERE l.fam_id IS link_FAM_CIT.fam_id AND l.id <= link_FAM_CIT.id);
UPDATE link_FAM_NOTE SET seq = (SELECT count(*) FROM link_FAM_NOTE l WHERE l.fam_id IS link_FAM_NOTE.fam_id AND l.id <= link_FAM_NOTE.id);
UPDATE link_EVEN_CIT SET seq = (SELECT count(*) FROM link_EVEN_CIT l WHERE l.even_id IS link_EVEN_CIT.even_id AND l.id <= link_EVEN_CIT.id);
UPDATE link_EVEN_NOTE SET seq = (SELECT count(*) FROM link_EVEN_NOTE l WHERE l.even_id IS link_EVEN_NOTE.even_id AND l.id <= link_EVEN_NOTE.id);
UPDATE link_NAME_CIT SET seq = (SELECT count(*) FROM link_NAME_CIT l WHERE l.name_id IS link_NAME_CIT.name_id AND l.id <= link_NAME_CIT.id);
UPDATE link_NAME_NOTE SET seq = (SELECT count(*) FROM link_NAME_NOTE l WHERE l.name_id IS link_NAME_NOTE.name_id AND l.id <= link_NAME_NOTE.id);
UPDATE link_NOTE_CIT SET seq = (SELECT count(*) FROM link_NOTE_CIT l WHERE l.note_id IS link_NOTE_CIT.note_id AND l.id <= link_NOTE_CIT.id);
UPDATE link_ASSO_NOTE SET seq = (SELECT count(*) FROM link_ASSO_NOTE l WHERE l.asso_id IS link_ASSO_NOTE.asso_id AND l.id <= link_ASSO_NOTE.id);
UPDATE link_ASSO_CIT SET seq = (SELECT count(*) FROM link_ASSO_CIT l WHERE l.asso_id IS link_ASSO_CIT.asso_id AND l.id <= link_ASSO_CIT.id);
UPDATE link_OBJE_NOTE SET seq = (SELECT count(*) FROM link_OBJE_NOTE l WHERE l.obje_id IS link_OBJE_NOTE.obje_id AND l.id <= link_OBJE_NOTE.id);
UPDATE link_OBJE_CIT SET seq = (SELECT count(*) FROM link_OBJE_CIT l WHERE l.obje_id IS link_OBJE_CIT.obje_id AND l.id <= link_OBJE_CIT.id);
UPDATE link_CIT_NOTE SET seq = (SELECT count(*) FROM link_CIT_NOTE l WHERE l.cit_id IS link_CIT_NOTE.cit_id AND l.id <= link_CIT_NOTE.id);
UPDATE link_SOUR_NOTE SET seq = (SELECT count(*) FROM link_SOUR_NOTE l WHERE l.sour_id IS link_SOUR_NOTE.sour_id AND l.id <= link_SOUR_NOTE.id);
UPDATE link_REPO_NOTE SET seq = (SELECT count(*) FROM link_REPO_NOTE l WHERE l.repo_id IS link_REPO_NOTE.repo_id AND l.id <= link_REPO_NOTE.id);
UPDATE link_RCIT_NOTE SET seq = (SELECT count(*) FROM link_RCIT_NOTE l WHERE l.rcit_id IS link_RCIT_NOTE.rcit_id AND l.id <= link_RCIT_NOTE.id);
UPDATE link_INDIFAM_NOTE SET seq = (SELECT count(*) FROM link_INDIFAM_NOTE l WHERE l.indifam_id IS link_INDIFAM_NOTE.indifam_id AND l.id <= link_INDIFAM_NOTE.id);
