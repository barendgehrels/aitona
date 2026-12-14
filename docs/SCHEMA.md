# The database schema: autoincrement and cascaded deletes

The schema stays what it is: GEDCOM-based, with the table and column names of the Access
database of 2000 (`gc_INDI`, `link_INDI_FAM`, `gcSURN`). What changes is that the database
itself keeps the data consistent, so that a delete by hand (the D1 explorer, `sqlite3`) leaves
no broken rows, and the service doesn't need to know everything that hangs from a record.

There is no remote D1 yet, and a local one is made again in a minute. So there is no
conversion: one clean migration, `0001_schema.sql`; the old ones move to
`service/migrations_v1/`, where wrangler doesn't apply them.

## What changes

1. **`id INTEGER PRIMARY KEY AUTOINCREMENT`** in every table. Without it SQLite gives a new
   row the highest id plus one, so after deleting the last individual the next new one gets
   its id, and its XREF (`@I12@`). With it an id is never handed out twice
   (`sqlite_sequence` keeps the highest ever).

2. **Foreign keys.** D1 enforces them (so do the tests, on Node's SQLite, and the CLI, with
   `PRAGMA foreign_keys = ON`). The `sqlite3` shell doesn't by default: start with
   `PRAGMA foreign_keys = ON;` (or put it in `~/.sqliterc`), else a delete doesn't cascade. Every column that refers to a record gets `REFERENCES`:

   | Column | Refers to | On delete |
   |---|---|---|
   | the owner column of every `link_<A>_<B>` (`<a>_id`) | `gc_<A>` | CASCADE |
   | the other column (`<b>_id`), to a note, object, source or repository | `gc_<B>` | CASCADE |
   | the other column, to an event, citation, address, REFN or `gc_OTHER` | `gc_<B>` | NO ACTION (see 3) |
   | `link_INDIFAM_NOTE.indifam_id` | `link_INDI_FAM` | CASCADE |
   | `gc_NAME.indi_id`, `gc_ASSO.indi_id`, `gc_ASSO.indi_id_2` | `gc_INDI` | CASCADE |
   | `gc_RCIT.sour_id`, `gc_EVEN_REC.sour_id` | `gc_SOUR` | CASCADE |
   | `gc_CIT.sour_id` | `gc_SOUR` | RESTRICT: a source that is cited stays |
   | `gc_RCIT.repo_id` | `gc_REPO` | RESTRICT: a repository that is referred to stays |
   | `gc_EVEN.FAMC_FAM_ID` (the family of an adoption) | `gc_FAM` | SET NULL |
   | `ai_users.indi_id` (new, see below) | `gc_INDI` | SET NULL |
   | `ai_users.invited_by` | `ai_users` | SET NULL |
   | `ai_sessions.user_id`, `ai_password_tokens.user_id` | `ai_users` | CASCADE |
   | `ai_arrow.indi_id`, `ai_arrow.obje_id` (new, see below) | `gc_INDI`, `gc_OBJE` | CASCADE |

   Every such column has an index, so a delete doesn't scan the table that refers to it.

3. **Triggers for what has one owner.** A cascade on a link table deletes the link, not the
   row it points to. An event, a citation, an address, a reference number (REFN) and an
   unknown tag (`gc_OTHER`) always belong to exactly one owner, so when their link goes, they
   go too: one trigger per link table to `gc_EVEN`, `gc_CIT`, `gc_ADDR`, `gc_REFN` and
   `gc_OTHER`:
   ```sql
   CREATE TRIGGER link_INDI_EVEN_deleted AFTER DELETE ON link_INDI_EVEN
   BEGIN DELETE FROM gc_EVEN WHERE id = OLD.even_id; END;
   ```
   Deleting that event cascades in turn: its links to citations, notes and media go, and the
   citations with them (by their trigger).

   Such a record itself can't be deleted while it is linked (NO ACTION): delete its link, or
   its owner, and the trigger does the rest. A cascade from the record back to its links would
   make D1 refuse every delete: a delete with all its cascades and triggers may nest at most 10
   levels deep in D1 (measured: a chain of 10 cascades works, 11 doesn't), and the cascade from
   a citation to its nine kinds of links, each with a trigger that deletes the citation again,
   goes far deeper. Now the deepest chain is about 5 levels.

4. **Notes and media may be left over.** A note (`gc_NOTE`) or multimedia object (`gc_OBJE`)
   can be shared (a GEDCOM NOTE or OBJE record), so it has no trigger: when its last link
   goes, it stays, unused. That does no harm. The service removes those without an XREF
   (inline ones, that nothing can refer to again) after each of its deletes; a delete by hand
   leaves them, and `gedcom-import --check` lists them. Unused records with an XREF stay
   anyway: they can be used again.

5. **`ai_users.indi_id`**, nullable: the individual a user is, so that later a user can edit
   themselves (and maybe not others). A full import, which replaces all records, sets it to
   NULL again.

6. **The program's own tables are called `ai_`** (for Aitona), no longer `gnlg_` (for
   Genealogio, the Delphi version): `ai_users`, `ai_sessions`, `ai_password_tokens`,
   `ai_media`, and the new `ai_arrow`.

7. **`ai_arrow`**: an arrow on an image to an individual on it, as `gnlg_arrow` in the Delphi
   version: at most one per individual per image (unique on `obje_id, indi_id`). `pos_x` and
   `pos_y` are relative to the width and height of the image (0 to 1), where Delphi stored
   pixels. An arrow goes when its individual or image goes, and when the individual is no
   longer linked to the image (a trigger on `link_INDI_OBJE`); so a full import, which
   replaces all records, removes all arrows (GEDCOM has no place for them).

   Linking an image to someone else (in the Studio: "Someone else on it") shares the
   multimedia object. An inline one (without XREF) that several records link to is exported
   as an OBJE record, so that it isn't written, and imported, twice.

## What stays in the code

- **The family rule** (a family goes when at most one member is left and it has nothing of
  its own, or when nobody is left) is a choice about what makes sense, not about consistency:
  it stays in the service. A delete by hand leaves such a family, which does no harm.
- **The preview** of a delete (what goes with an individual) is still counted by the service.

Deleting an individual becomes: `DELETE FROM gc_INDI`, the families of the rule, and the
unused inline notes and objects. Deleting a note, image or name becomes one `DELETE` of its row
(or its link, for a shared note or image), an event one of its link.

## Consequences

- **Order of the inserts:** records before what refers to them, and link tables last. The
  deletes of a full import go the other way round.
- **References to records not in the file** (`1 FAMC @F99@` without `0 @F99@ FAM`) can't be
  stored: a full import leaves them out, with a message. An additions import refuses them, as
  it does now.
- **New ids:** a new individual or family no longer gets `max(id) + 1` from the service: the
  database hands out the id, and the XREF follows from it. An additions import takes
  `sqlite_sequence` into account as well.
- `gedcom-import --check` should find nothing but unused notes and objects.

## Later migrations

A migration that is applied never changes, so later tables and columns come in a new one: a
column says in which (`Column.since` in `Schema.kt`), and is added with `ALTER TABLE ADD COLUMN`,
after the common columns `mark_tag` and `gcCHAN`.

- **`0002_types_and_order.sql`**:
  - `gc_NAME.gcTYPE`: GEDCOM `NAME.TYPE` (`birth`, `aka`, `immigrant`, `maiden`, `married`, or a
    value of one's own).
  - `seq` in every link table of notes and citations (`link_*_NOTE`, `link_*_CIT`): their order
    per owner, from 1. The migration fills it in the order of `id`, the importer in the order
    of the file; the queries and the GEDCOM export follow it.
  - `ai_users.language`: the language of a user's emails (`en`, `nl`, …), chosen in the invite;
    empty means English.
  - `ai_upload_tokens`: a new table, the upload tokens of the CLI (`docs/ACCOUNTS-PLAN.md`): one
    per user, as a hash, with `created_at` and `expires_at`; deleted with their user.
- **`0005_edit_history.sql`**: `ai_edit_history`, who changed what and when, instead of one
  `mark_tag` per record (README.md, "Edit history").
- **`0006_login_failures.sql`**: `ai_users.failed_logins` and `locked_until`, the lock after too
  many wrong passwords (`docs/ACCOUNTS-PLAN.md`, "Rate limits").
- **`0007_login_failures_per_network.sql`**: `ai_login_failures`, the same lock per user *and*
  network, so that someone guessing can't lock the member out; the two columns of 0006 are
  dropped again. A column that a later migration drops says so in `Schema.kt` (`droppedIn`).
