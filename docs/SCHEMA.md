# The database schema

The schema is GEDCOM-based, with the table and column names reflecting GEDCOM names
(`gc_INDI`, `link_INDI_FAM`, `gcSURN`).

The image below shows the basics of the datamodel:

![](images/schema.webp)

Where, as in GEDCOM:

* `INDI` means **Individual**. Every family member is an **individual** (and can have several names and be part of several families)
* `FAM` means **Family**. A married couple share one family, where one is husband and the other one is wife (same-sex marriages are also supported). Their children will also be part of that family. A second marriage results in a second family (possibly with children). A married child will get its own family, and so on.
* `NAME` means **Name** obviously, and can contain one or more names per individual
* `EVEN` means **Event** and contains births, deaths, marriages, etc, accompanied by their dates and places, if any
* `NOTE` means **Note**, it can be attached to many other tables (`INDI`, `NAME`, `EVEN`, `FAM`, etc)
* `OBJE` means **Object**, it contains media (images, ...) and can also be attached to individuals, families, events, sources, ...
  
and these tables are often linked together:

* `link_INDI_FAM` links one or more individuals into a family as described above
* `link_INDI_OBJ` links an individual to an image or another object. One object can be shared between individuals: more people might be visible on one photograph.

There are more tables: about citations, sources, references, and so on. They are not visualized here to keep the picture clean, but they follow the same principles.

## Details

1. **`id INTEGER PRIMARY KEY AUTOINCREMENT`** in every table, such that an id is never handed out twice
   (`sqlite_sequence` keeps the highest ever).

2. **Foreign keys.** D1 enforces them (so do the tests, on Node's SQLite, and the CLI, with
   `PRAGMA foreign_keys = ON`). The `sqlite3` shell doesn't enforce them by default: start with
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
   leaves them, and `gedcom-cli --check` lists them. Unused records with an XREF stay
   anyway: they can be used again.

5. **`ai_users.indi_id`**, nullable: the individual a user is, so that later a user can edit
   themselves (and maybe not others). A full import, which replaces all records, sets it to
   NULL again.

6. **The program's own tables are called `ai_`** (for Aitona): `ai_users`, `ai_sessions`, `ai_password_tokens`,
   `ai_media`, and the new `ai_arrow`.

7. **`ai_arrow`**: an arrow on an image to an individual on it: at most one per individual per image (unique on `obje_id, indi_id`). `pos_x` and
   `pos_y` are relative to the width and height of the image (0 to 1).
   An arrow goes when its individual or image goes, and when the individual is no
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
  stored: a full import leaves them out, with a message.
- **New ids:** the database provides the new id, and the XREF follows from it.
- `gedcom-cli --check` should find nothing but unused notes and objects.

## Planned: links by id

Separate from the media download, and not started. Today a multimedia record (`gc_OBJE`) points to
its file by the path in `gcFILE`, and `ai_media` matches it by `ai_media.file = gc_OBJE.gcFILE`
(`TreeQuery.kt`, `PersonQuery.kt`). Everything else in the schema links by id. That is a weak spot:
renaming a file in one table, but not the other, silently loses the image, and the text join is
harder to read than an id.

Plan, to be decided:

- **`gc_OBJE` gets a reference to `ai_media.id`** (a column and a foreign key), filled from the
  path on upload and on import. The path stays in `gcFILE`, because GEDCOM needs it for the export.
- **A rename** then changes one row, not a match between tables.
- **Unresolved paths:** an object whose file is not in `ai_media` (not uploaded yet) keeps a NULL
  reference and its path, as now. The importer must still accept the file list as it is.
- **Migration:** a backfill from `gcFILE`, with a check of how many objects match no file, before
  the old match is dropped.
