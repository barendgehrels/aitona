# Aitona

Built after the kotlin-everywhere blueprint
(Compose Multiplatform apps, with their service as a Kotlin/JS Cloudflare Worker and the data in D1):


## Modules

| Module | What |
|---|---|
| `app/common` | shared by both apps: the foundation (network, messages), the tree view, the details of the selected person, and the charts |
| `app/viewer/shared` | the viewer app (Compose Multiplatform), a library; iOS framework "Shared" |
| `app/viewer/androidApp`, `iosApp`, `desktopApp`, `webApp` | the viewer's entry points per platform |
| `app/studio/shared` | the studio app (Compose Multiplatform, desktop and web) |
| `app/studio/desktopApp`, `webApp` | the studio's entry points |
| `core` | the contract of the apps and the service: transfer types, error codes, validation |
| `importer` | the GEDCOM importer: pure Kotlin, for the JVM and JS (the service) |
| `cli` | command-line tool: GEDCOM to SQLite, uploading media files to the service, and the schema as D1 migrations |
| `service` | the Kotlin/JS Cloudflare Worker, with one family tree in its D1 database |

**Charts:** a destination of both apps, with tabs. The fan shows the descendants of the
individual selected in the tree: five generations, one per ring, what fits; the children
beyond the outer ring as +N. A tap puts someone in the middle (and selects them in the tree),
a tap on the middle goes to a parent. Zoom with the buttons or by pinching.

The ancestors tab (pedigree chart) shows the ancestors of the selected individual, up to eight
generations: the father's side left, the mother's right, the four grandparents' quarters in
their own colors. Each ancestor gets the angle their name needs, written along the arc; someone
without known parents may have it outwards, into the empty rings. Who appears more than once
(a pedigree collapse) is marked, with a note above the chart. A tap on the middle goes to a child.

The chart tab shows the selected individual at the top and their descendants below, a
generation per row (5, or 2 to 6): each card is someone with all their partners, each with
their portrait (see "Media files") and a caption, and the children of a marriage hang from that
partner's photo. Children without partner, children or portrait share one text card. A tap puts
someone at the top, a tap on the top goes to a parent; the wheel scrolls, with Ctrl or Cmd it
zooms.

The importer is ported from `ga_import.pas`; its schema (`Schema.kt`) is the old MS Access
schema, reconstructed from what the importer writes.

## Running

The apps need the service's URL at compile time, specify it with `-Pcloud_service_url=...`.

For the local service:
```
cloud_service_url=http://localhost:8787
```
Start the service first (see below); the apps show its tree.

- Viewer:
  - Desktop: `./gradlew :app:viewer:desktopApp:run`
  - Android: `./gradlew :app:viewer:androidApp:assembleDebug`
  - Web: `./gradlew :app:viewer:webApp:wasmJsBrowserDevelopmentRun`
  - iOS: open `app/viewer/iosApp` in Xcode and run it from there
- Studio:
  - Desktop: `./gradlew :app:studio:desktopApp:run`
  - Web: `./gradlew :app:studio:webApp:wasmJsBrowserDevelopmentRun`
- Languages: English, Dutch, German, French and Italian, after the device's or browser's
  language (English for any other). The texts are in
  `app/common/src/commonMain/composeResources/values*/strings.xml`. To try another language:
  - Desktop: `./gradlew :app:viewer:desktopApp:run --args="-language nl"`
  - Web: add `?language=de` to the address (`setLang.js`)
  - Android 13+: Settings › Apps › Aitona Viewer › Language
  - iOS: Settings › Aitona Viewer › Language

  The service's own messages (such as a refused date) stay in English.
- GEDCOM import into SQLite:
  ```
  ./gradlew :cli:installDist
  cli/build/install/gedcom-cli/bin/gedcom-cli data/sample/bach/bach.ged sample.sqlite
  ```
  Options: `--mark <tag>` (stored in `mark_tag`, default the file name), `--refn-type <type>`,
  `--force`, `--quiet`; `--migrations <directory>` writes the schema as D1 migrations.
- Checking a database: `gedcom-cli --check <database.sqlite>` lists links to rows that do
  not exist and rows that nothing refers to (exit code 1 when it finds any).
- Additions to an existing database: a GEDCOM file with only the new records and facts.
  ```
  cli/build/install/gedcom-cli/bin/gedcom-cli --add additions.ged family.sqlite
  ```
  An XREF of the database (`@I144@`, `@F73@`) refers to its record: an `INDI` or `FAM` record
  with it adds its lines (a name, an event, a note, a family member) to that record. Any other
  XREF (`@K14@`) is a new record, which gets the next id and an XREF of its own (`@I10564@`,
  printed). Nothing is changed or deleted; the import is refused when an XREF is unknown, a family
  would get a second husband or wife, or the mark (default: the file name) was imported before.

## The service, locally

Once:
```
cd service
cp wrangler.example.jsonc wrangler.jsonc  # fill in the placeholders (any id works locally); see service/README.md
cp .env.example .env                        # set the secrets
```
Then:
```
./gradlew :service:build
cd service
npx wrangler d1 migrations apply aitona --local
npx wrangler dev
```
The data comes in through an administrator (see "Accounts" for the first one): "Import GEDCOM" in
the Studio's settings, or `data/sample/import_all.sh <email>` for the Bach sample, or by hand (it
replaces all data; `mark` sets `mark_tag`). Replacing is only allowed into an empty database, or
while the var `ALLOW_REPLACING_IMPORT` is `"true"` (`GET /import` tells which); otherwise only
additions are accepted:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" --data-binary @data/sample/bach.ged \
  "http://localhost:8787/import?mark=bach"
```
Add an additions file (see above) to the data instead: `?mode=add&mark=<tag>`.
The index of the whole tree, for the tree view, for a logged-in user (`<ACCESS_TOKEN>`: the
`idToken` of `/login`, below), or for anyone when the var `VIEWER_PUBLIC` is `true` (only for
public data, such as a showcase):
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" http://localhost:8787/tree
```
The details of one individual (names, ids, events, notes, media), on the same condition:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -d '{"id":12}' http://localhost:8787/person
```
The tree as a GEDCOM 5.5.1 file (UTF-8): everyone by default, or a branch around a person with
`scope=descendants` or `scope=ascendants` and `person=<id>`; the switches `media` (off by default),
`notes` and `sources` (on) are 1 or 0. The same condition (the apps' "Export
GEDCOM"; offline from a database: `gedcom-cli --export <database.sqlite> <output.ged>`):
```
curl -H "Authorization: Bearer <ACCESS_TOKEN>" -o tree.ged http://localhost:8787/export
curl -H "Authorization: Bearer <ACCESS_TOKEN>" -o branch.ged "http://localhost:8787/export?scope=descendants&person=12&media=0&notes=1&sources=1"
```

The export is read by [Gramps](https://gramps-project.org) (checked with a tree of a few thousand
individuals): names, events, families, sources with their citations, notes and addresses come
over. Notes and images with sources are written as records, as GEDCOM 5.5.1 wants them. Gramps
reports what it skips: the media files it can't find (they are not in the GEDCOM file), the
portrait crop (`_CROP`, Aitona's own), `TYPE` and `DATE` under `IDNO`, and coordinates under an
address (`MAP`, not GEDCOM). It also reports the free-form lines of an address that has its parts
too (street, postcode, city); it uses the parts, so nothing is lost there.
All names of one individual, in their new order (the first is the main name), for a user with
EDIT: a name with an `id` keeps its row and sources, one without is added, one left out is
removed (with its sources). An underscore joins the words of one name (`Mary_Ann`, `van_Beethoven`):
the apps show a space. `type` is GEDCOM's `NAME.TYPE` (`birth`, `aka`, `maiden`, …, or one's own).
Optional `refns` are the user references (GEDCOM `REFN` with its `TYPE`) the same way: all of
them, `{"id":31,"value":"B205","type":"ken1970"}`; without `refns` they stay as they are.
An optional `record` holds the individual's own fields: `sex`, the GEDCOM id `xrefId` (unique over
all records; empty lets the export make one), `rin`, `rfn`, `afn` and the restriction `resn`
(`confidential`, `locked` or `privacy`). The answer is the individual as `/person` gives it:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"names":[{"id":40,"given":"John","surname":"Johnson"},{"given":"Jonathan","surname":"Johnson","suffix":"Sr"}]}' \
  http://localhost:8787/person/names
```
One event, for a user with EDIT: a new one (without `id`; with `family` for a family event such as
MARR), or a change of one; `/person/event/delete` with `{"individual":12,"event":34}` deletes one
(with its sources). The date and the ages are checked; `15-05-1995` becomes `15 MAY 1995`. A family
event has `husbandAge` and `wifeAge` (GEDCOM `HUSB`/`WIFE` `AGE`); without a date it is sorted from
the birth of that partner. `"wrong":true` marks it as wrong (see below). `/event-types` gives the
`EVEN` and `FACT` types used in the tree, for the event picker:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"event":{"code":"OCCU","attribute":"Organist","date":"ABT 1850","place":"Arnstadt"}}' \
  http://localhost:8787/person/event
```
One note, for a user with EDIT: a new one (without `id`; with `family`, `name`, `event` or `media` for a
note of a family, a name, an event or an image or file), or a change of one; `/person/note/delete` with
`{"individual":12,"note":56}` deletes one (with its sources), and `/person/note/move` with `"up"`
changes its place among the notes of its owner. A note that is used elsewhere too (a GEDCOM NOTE record) changes there as well, and is
only unlinked when deleted:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"note":{"text":"Organist in Arnstadt\nfrom 1703"}}' \
  http://localhost:8787/person/note
```
Citations work the same way, with `/person/citation` (a source of `POST /sources`, a page, a
quality, and the type of event cited and the role in it; for the individual, or one of their
names, events or notes), `/person/citation/delete` and `/person/citation/move`.
The sources themselves, for a user with EDIT: `/source` with `{"id":5}` gives one with all its
fields, `/source/save` stores a new one (without `id`) or a change, and `/source/delete` deletes
one that nobody cites. A source has its recorded events (`events`, such as `BIRT, DEAT`, with a
date and a place) and the repositories it is in (with a call number and a media type); those rows
go as the names do: with an `id` kept, without one added, left out removed. Repositories likewise:
`/repositories`, `/repository/save` (a name, and an address, city and country) and
`/repository/delete`, which refuses one that a source names:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"title":"Census 1851","events":[{"events":"CENS","date":"1851","place":"Dover"}],"repositories":[{"repository":2,"callNumber":"HO 107"}]}' \
  http://localhost:8787/source/save
```
A new individual as a relative (`FATHER`, `MOTHER`, `PARTNER`, `CHILD`, `SIBLING`), for a user with
EDIT. A parent or sibling goes in the family in which the individual is a natural child (a new one
when there is none; a second father or mother is refused), a partner in the given `family` (one
without partner yet) or in a new family, a child in the given `family` or, without one, in a new
family without partner. The answer has the individual
as `/person` gives it, and the new individual and the family as `/tree` has them:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"kind":"FATHER","given":"Nick","surname":"Johnson","birthDate":"ABT 1800","birthPlace":"Dover"}' \
  http://localhost:8787/person/relative
```
Someone in the tree already is linked the same way with `/person/relative/link` and `other`, the
individual to link. For a father or mother, `family` may be one of the other's families: the
individual becomes a child there. Impossible links are refused: someone as their own ancestor, a
second father or mother, a child who has parents already (unlink first), a link that exists.
`/person/relative/unlink` with `{"individual":12,"family":3}` takes the individual out of a
family, without deleting anyone; the family goes as with a delete (below). And
`/person/children/sort` with the same fields sorts the children of one of the individual's own
families by birth (or christening, or baptism); those without a date keep their order, last. The
answer of the three has the individual as `/person` gives it, and the changed and removed
families as `/tree` has them:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"kind":"MOTHER","other":15}' http://localhost:8787/person/relative/link
```
An individual deleted, for a user with EDIT, with all that is theirs: names, events, notes,
media, sources, associations and family links. Notes and media that are also used for others
stay. A family goes too when at most one member is left and it has nothing of its own (an event,
note, source, medium or reference number), or when nobody is left. With `"preview":true` nothing
changes: the answer tells what would go, and which families would go or stay:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"preview":true}' http://localhost:8787/person/delete
```
## Accounts

Users by invite only; the worker keeps the accounts itself (password hashes in D1, its own
tokens) and sends the emails through Resend. The design is in
[docs/ACCOUNTS-PLAN.md](docs/ACCOUNTS-PLAN.md). Locally, without `RESEND_API_KEY`, the emails
go to `wrangler dev`'s log, with their links (only with a localhost `WORKER_URL`). The account
calls take JSON only (`Content-Type: application/json`); `<ACCESS_TOKEN>` is the `idToken` of
`/login`.

The first administrator is the address of the var `FIRST_ADMIN_EMAIL`. While there is no active
administrator (a new tree, or every one blocked), the login screen of the apps offers "Send the
invite to the administrator": the email with a link to choose a password goes to that address,
never to one a visitor typed. Clicking it again sends it again. By hand:
```
curl -X POST -H "Content-Type: application/json" -d '{}' http://localhost:8787/first_admin/invite
curl -X POST -H "Content-Type: application/json" \
  -d '{"email":"<address>","password":"<password>"}' http://localhost:8787/login
```
After that, the administrator invites others (`POST /users/invite` with their own access token),
and manages them (`GET /users`, `POST /users/update`, `POST /users/resend`,
`POST /users/delete`), most easily in the Studio's settings. The other account
calls: `/refresh_token`, `/logout`, `/password_reset`, `/change_password` and `/me`; the
links in the emails open `/invite` and `/password`.

### Texts and templates

The emails and the password pages are HTML templates in R2, one per language: the invite and reset
emails, and the invite and forgotten-password pages (`texts/*-mail.<language>.html`,
`texts/*-page.<language>.html`). Standard ones, in English and Dutch, are in
[service/texts](service/texts); change them for your tree, or add a language by copying the English
ones. A missing language falls back to English; without the English invite email no invite is sent
(the log says so). An invite takes a `language` (`"nl"`, …), stored with the user, so their emails
and pages are in that language; the pages take it from the link (`?lang=nl`), else from the browser.
The files go in R2, at the top of the bucket, `<bucket>/texts/`, not under `documents/` (that is for
the Documents page). `scripts/deploy.sh` puts all of `service/texts` there at each deploy, over what
is there, and `data/sample/import_all.sh` does it locally. A worker reads them again within 5 minutes,
so to change only one, put that file yourself, from `service/`:
```
npx wrangler r2 object put aitona-media/texts/invite-mail.en.html --file texts/invite-mail.en.html --local
npx wrangler r2 object put <bucket>/texts/invite-mail.nl.html --file texts/invite-mail.nl.html --remote --env <tree>
```

## Media files

Photos and documents (the OBJE files of the GEDCOM file) are in R2, in a private bucket that
only the worker reads; D1 has one row per file (`ai_media`), by its path as the GEDCOM file
writes it, so an import keeps them. An image also gets a display copy (WebP, at most 1024 px),
made once by the Cloudflare Images binding. `wrangler dev` simulates both locally.

Upload the media files of a GEDCOM file with the CLI (only new or changed ones). "Upload media"
in the Studio's settings gives an upload token, valid for 6 hours and only while its user may
upload media; it is not an option, so it stays out of the shell history:
```
export AITONA_UPLOAD_TOKEN=<upload token>
cli/build/install/gedcom-cli/bin/gedcom-cli --upload-media http://localhost:8787 \
  [--media-dir <directory>] family.ged
```
In the Studio, a user with EDIT and UPLOAD_MEDIA adds a file to an individual; the bytes are the
body, the name and title are parameters. It is stored as `aitona/<start of its sha256>/<name>`,
or, when the same file was uploaded before, the new link refers to that one. An optional `date`
parameter dates the image (as for events, e.g. `date=15%20MAY%201920`). In GEDCOM it is `_DATE`
under the `OBJE`: a non-standard tag, which Legacy Family Tree uses for this too. The answer is the
individual as `/person` gives it:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: image/jpeg" \
  --data-binary @opa.jpg "http://localhost:8787/person/media?individual=12&name=opa.jpg&title=Opa%20in%201920"
```
An image can be the individual's portrait (for the charts and the heading of their details): in
the Studio's image viewer, "Use as portrait", with a 3:4 crop that starts around their arrow. One
per individual; `crop` is relative to the image (0..1, as the arrows), or left out for the whole
image. In GEDCOM it is `_PRIM Y` under the individual's `OBJE` link, with `_CROP` (`LEFT`, `TOP`,
`WIDTH`, `HEIGHT`, in percent), so an export and import keep it:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"media":7,"crop":{"x":0.4,"y":0.1,"w":0.2,"h":0.35}}' http://localhost:8787/person/media/portrait
```
`"portrait":false` makes it no longer the portrait.

Another title with `/person/media/change` (`{"individual":12,"media":7,"title":"..."}`), and
`/person/media/delete` (`{"individual":12,"media":7}`) removes it from the individual, for a user
with EDIT. The stored file stays.

A file is looked for as written, relative to the GEDCOM file, and in `--media-dir` by its path or
by its name only (for old paths such as `C:\Photos\opa.jpg`). Files that are not found are
listed. For the deployed service, first `npx wrangler r2 bucket create aitona-media`.

### Transfer tokens and downloading the media (planned)

The CLI uploads and downloads media with a **transfer token**, in `AITONA_TRANSFER_TOKEN`. It
replaces the upload token: a new table `ai_transfer_tokens`, and the old `ai_upload_tokens` stays
until a later migration drops it, when no transfer is in flight. Tokens are stored as hashes,
one per user and purpose, and are checked on every request: the user must still be active and
have the permission of the purpose.

| Purpose | Used for | Permission to get it | Permission to use it |
|---|---|---|---|
| `upload` | `--upload-media`, `POST /media`, `/person/media` | `UPLOAD_MEDIA` | `UPLOAD_MEDIA` (and `EDIT` for `/person/media`) |
| `download` | `--download-media`, the list and the originals | `VIEW_MEDIA` | `VIEW_MEDIA` |

`POST /transfer_token {purpose}` issues one, valid for six hours (`TRANSFER_TOKEN_SECONDS`, as the
upload token now). A token of one purpose is refused for the other: a download token can't
write. The table is generated from `Schema.kt` like the others (a migration, see "Migrations").

Open: the permission is named in the plan as `TRANSFER_MEDIA`, but `VIEW_MEDIA` is already
granted to every user (`Permission.kt`), so a separate permission would only be a flag per user
(a column in `ai_users`). The table above uses `VIEW_MEDIA`; say if a flag is wanted.

```
export AITONA_TRANSFER_TOKEN=<transfer token>
cli/build/install/gedcom-cli/bin/gedcom-cli --download-media http://localhost:8787 [--media-dir <directory>]
```
It writes each original under `--media-dir` (default `media`), and a manifest `media.csv` with the
SHA-256, the path as the GEDCOM file writes it, and the name on disk. It downloads only the
files that are missing or whose SHA-256 differs, so a second run is cheap.

Why:

- **The list is in D1:** `ai_media` has a row per file path, with `sha256`, `file` and `r2_key`.
  A `DISTINCT` on `sha256` gives each stored file once (see "Media files": one SHA-256 can be
  under several paths).
- **The download is not rate limited:** `GET /media/<sha256>/original` streams from R2 with no
  limiter. Only the list endpoint is limited (`EXPORT_LIMITER`, as `/export`).
- **Not the 5-minute links:** a signed link (`POST /media/link`) would expire 5 minutes after it
  was made, and making one per file needs a call each, which `READ_LIMITER` limits per user.
- **Not a generated shell script:** the CLI handles the token's lifetime, the failed files and the
  names. A script would have to refresh a one-hour access token.

Service changes:

- **The list** `GET /media/list`: `{sha256, file}` for each distinct file, with a download token or
  `VIEW_MEDIA`; limited by `EXPORT_LIMITER`. It returns paths only, never bytes.
- **The reads** (the list and the originals) accept a download token as well as an access token.
  A transfer token is refused on the write endpoints.
- **The links:** `gc_OBJE.gcFILE` matches `ai_media.file` by its text (see "Planned: links by id" in
  `SCHEMA.md`). The download uses `ai_media` only, so it is not affected by that plan.

Tests:

- **Purpose:** a download token gets 200 on the list and the originals, and is refused on
  `POST /media` and `/person/media`; an upload token is refused on the list.
- **Issuance:** `download` needs `VIEW_MEDIA` only; `upload` still needs `UPLOAD_MEDIA`.
- **Blocked or deleted users:** their token stops working on the next request.
- **Expiry:** a token past its `expires_at` gets a 401.
- **Integrity (CLI, against `wrangler dev`):** each downloaded file's SHA-256 matches the list, and
  a second run downloads nothing.

File names: the CLI sanitizes the basename and adds the start of the SHA-256 on a clash; the
manifest keeps the original path.

## Where a record is used

Individuals, names, events and notes have a column `use_in`: the outputs they are checked for,
such as `fan`, `ancestors` and `family` (the charts), with a `-` before one to leave the record
out of it. The words are open, so a later output (a report, the tree) gets a word of its own.
In GEDCOM it is the custom tag `_USE` under the record, so an export and import keep it:
```
0 @I1@ INDI
1 NAME Johann Sebastian /Bach/
1 NAME J.S. /Bach/
2 _USE fan, family
1 _USE -ancestors
```
- A chart shows the name checked for it, else the main name; a chart shows one name per
  individual.
- An individual with `-family` is left out of the family chart (unless they are at its top); the
  children of a left-out partner hang from the other parent.
- An individual with `-tree` is not at the top level of the tree, but in the closed group "Left
  out" at its end: for someone not linked, or not sure of. They stay below their partner or
  parents, and search still finds them.
- In the Studio's name editor: per name "The name in the charts", per individual "Shown in" (the
  tree and the charts).
- For events and notes it is stored, imported, exported and accepted by `/person/events` and
  `/person/notes` (`"useIn":"-family"`), to mark for example the doubtful one of two dates; the
  charts don't use it yet.

The column comes with migration `0004_use_in.sql`.

### Wrong data

A name or an event can be known to be wrong: it is kept, to show that it was looked at, but the
tree, the charts and the sorting by age don't use it, and the Viewer doesn't show it; the Studio
shows it struck through. It is the column `is_wrong` of `gc_NAME` and `gc_EVEN` (migration
`0008_wrong_data.sql`), `"wrong":true` in `/person/names` and `/person/event` (left as it is
without it), and in GEDCOM the custom tag `_WRONG Y` under the name or the event, so an export
and import keep it:
```
1 BIRT
2 DATE 1850
2 _WRONG Y
```

## Edit history

Every change through the service adds rows to `ai_edit_history`, in the same transaction as the
change itself: who (`user_id`), when (`at`, UTC), what (`action`: `insert`, `update` or
`delete`; `table_name` and `record_id`), and which fields (`detail`, such as `given, surname`).
One row per changed record, so a saved individual with two changed names gives two rows. A link
or an arrow is part of the image: `delete gc_OBJE 543 link to individual 324` (the image is no
longer linked to them), `insert gc_OBJE 543 arrow to individual 324`. A GEDCOM import
adds one row (`import`, with the mode, the mark and the counts) and leaves the records' own
change dates (`gcCHAN`) as the file has them. The rows stay when their user is deleted:
`user_id` is not a reference.
```
SELECT h.at, u.name, h.action, h.table_name, h.record_id, h.detail
FROM ai_edit_history h LEFT JOIN ai_users u ON u.id = h.user_id ORDER BY h.id DESC LIMIT 20;
```
The table comes with migration `0005_edit_history.sql`.

## Documents

Newsletters, pictures of farms and graves, notes of meetings: files in the same R2 bucket, under
`documents/`, in folders, with an index that you keep by hand, `documents/index.json`. The
Documents page shows the folders and the documents in the order of the index;
tapping one opens it in the browser or viewer, by a link that is valid for 5 minutes (as an
original of the media). Only files in the index can be opened.
```json
{
  "folders": [
    { "folder": "newsletters", "title": "Newsletters", "documents": [
      { "file": "2026-11.pdf", "title": "Newsletter November 2026", "date": "2026-11-15",
        "description": "The reunion, and new photos" } ] },
    { "folder": "graves", "title": "Graves", "folders": [
      { "folder": "bach", "title": "Bach", "documents": [
        { "file": "eisenach.jpg", "title": "Eisenach" } ] } ] }
  ],
  "documents": [ { "file": "about.pdf", "title": "About the family tree" } ]
}
```
A document in folder `graves/bach` is `documents/graves/bach/<file>` in R2. `folder` and `file`
are plain names (no `/`), folders go at most 5 deep; `description` (of a folder or document),
`date` (YYYY-MM-DD) and `language` (of a document, such as `"nl"`) are optional. The app shows
the language as a flag (English as the British one), or as its code when it has no flag for it.

The titles and descriptions can be translated, as with `strings.xml`: `documents/index-nl.json`
has the same folders and files, with Dutch titles and descriptions, and the app in Dutch shows
those. What that file doesn't have stays as in `index.json`, the default (English); the folders,
files, dates and languages are always those of `index.json`, so a new document goes in
`index.json` first. A translation that is not valid JSON is skipped (with the reason in the
log). See `data/sample/index-nl.json`. Upload the files and the index with wrangler, from
`service/` (`--local` for `wrangler dev`, `--remote` for the deployed service); no deploy is
needed:
```
npx wrangler r2 object put aitona-media/documents/newsletters/2026-11.pdf --file 2026-11.pdf --local
npx wrangler r2 object put aitona-media/documents/index.json --file index.json --local
npx wrangler r2 object put aitona-media/documents/index-nl.json --file index-nl.json --local
```
Without an index the page says there are no documents yet; an index that is not valid JSON
gives an error (and the reason in the worker's log).

## Family information

The Info page shows information about the family: a text in Markdown, in R2, one file per
language, as the texts of the emails: `texts/tree-info.md` (English) and `texts/tree-info-nl.md`
(Dutch), and so on. The app shows the file of its language, else the English one. Only these parts
are used: a line starting with `# ` is a title, `## ` a subtitle, and the other lines are
paragraphs (a blank line starts a new one). Lists, bold, italic, links and HTML are shown as
written, so leave them out. A file of more than 100,000 characters is refused (the log says so).
See [data/sample/tree-info.md](data/sample/tree-info.md). Upload with wrangler, from `service/`
(`--local` or `--remote --env <tree>`); a worker reads it again within 5 minutes:
```
npx wrangler r2 object put aitona-media/texts/tree-info.md --file tree-info.md --local
npx wrangler r2 object put <bucket>/texts/tree-info-nl.md --file tree-info-nl.md --remote --env <tree>
```
The family's own text is not in git: it stays in R2 (and in the gitignored `data/family/`).

## Migrations

The migrations in `service/migrations` are generated from the importer's `Schema.kt`; after a
change of the schema, regenerate them (a test fails until then). A migration that is applied never
changes: new tables and columns go in a new one (a column says in which, `Column.since`; see
`SqlExport.migrations`). The schema has autoincrement ids,
foreign keys with cascaded deletes and triggers, so a delete by hand leaves nothing broken (see
[docs/SCHEMA.md](docs/SCHEMA.md)). The migrations before that are in `service/migrations_v1`,
which wrangler doesn't apply.

In `sqlite3`, foreign keys are off by default, so start with `PRAGMA foreign_keys = ON;` (or put
it in `~/.sqliterc`). Otherwise a delete by hand doesn't cascade. The D1 explorer always has them
on.
```
cli/build/install/gedcom-cli/bin/gedcom-cli --migrations service/migrations
```

## Deploying

Each family tree is one Worker: the service (with its D1 database and R2 bucket), which also
serves the tree's web apps as static files: the Viewer at `/`, the Studio at `/studio/`. The web
apps call the service on their own address, so there is no CORS to configure; the native apps
call the same address.

Each tree is a wrangler environment in `service/wrangler.jsonc` (in `.gitignore`: names and
addresses are per tree): `[env.<tree>]`, with the worker, its web apps (`[assets]`), vars, D1, R2
and rate limits; its secrets with `--env <tree>`.

The top level of `service/wrangler.jsonc` is local development. Start it from
`service/wrangler.example.jsonc`, which has a local environment and a `bach` family tree as an example for remote deployment.

A tree has one address: `WORKER_URL` in its `[env.<tree>.vars]`. The worker serves the service,
the Viewer at `/` and the Studio at `/studio/` there. `scripts/deploy.sh` builds the web apps
with that address, and the password pages link to its `/studio/` (`STUDIO_URL` only for a Studio
elsewhere). It builds the Viewer to match `VIEWER_PUBLIC` too.

A deploy, from the root: `scripts/deploy.sh <tree>`. It builds the service and both web apps
(the tree's address built in; it stops on one that isn't https), puts the web apps together in
`service/build/site`, applies the new migrations to the tree's remote D1, puts the texts of
`service/texts` in its R2 and deploys with `--env <tree>`. The first deploy of a tree is described at the top of
`service/wrangler.example.toml`.

## Showcase

A public tree, such as the Bach sample: anyone views it in the Viewer, without login, and the
Studio is as for any tree: an administrator, invites, and editing for users with permission. One
switch, in the tree's `[env.<tree>.vars]`:

- `VIEWER_PUBLIC = "true"`: anyone reads the tree, its media, its documents and its export.
  Changing the data still needs a user with permission. Only for public data, and its own D1
  and R2: never those of a family tree.

`scripts/deploy.sh` builds the Viewer of such a tree with `-Pviewer_public=true`: it reads
without a token, opens on the tree, and has no login or account (Settings has Reload and
Export). The Studio ignores it. The data: `data/sample/import_all.sh <email>`, with the overrides
at its top.

Locally: `VIEWER_PUBLIC = "true"` in the top level of `service/wrangler.jsonc` (with public data
only), and `-Pviewer_public=true` for the
Viewer.

## Tests

`./gradlew :importer:allTests :cli:test :core:allTests`

For the service:

`./gradlew :service:jsTest`

For common add the `cloud_service_url` (even though it is not used by the test):

`./gradlew :app:common:allTests -Pcloud_service_url=http://localhost:8787`

For the apps:
`./gradlew :app:viewer:shared:allTests :app:studio:shared:allTests -Pcloud_service_url=http://localhost:8787`

Every test task prints how many tests it ran.

Kotlin/JS uses npm (`kotlin.js.yarn=false`); after a change of JS dependencies, run
`./gradlew kotlinUpgradePackageLock kotlinWasmUpgradePackageLock kotlinUpgradePackageLock`.

