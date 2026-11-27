# Aitona
Genealogy software in Kotlin Multiplatform: a port of the Delphi program "Free Longest Way Ago".

Two apps, built after the kotlin-everywhere blueprint
(Compose Multiplatform apps, with their service as a Kotlin/JS Cloudflare Worker and the data in D1):

- **Studio:** editing, on the desktop and the web.
- **Viewer:** viewing, on Android, iOS, the desktop and the web.

**The name:** *aitona* is Basque for grandfather. It starts with "AI", and Aitona is also a
town in Catalonia, with two uneven towers. The program's own database tables are called
`ai_` after it (in the Delphi version, Genealogio, they were `gnlg_`).

## Modules

| Module | What |
|---|---|
| `app/common` | shared by both apps: the foundation (network, messages), the tree view and the details of the selected person |
| `app/viewer/shared` | the viewer app (Compose Multiplatform), a library; iOS framework "Shared" |
| `app/viewer/androidApp`, `iosApp`, `desktopApp`, `webApp` | the viewer's entry points per platform |
| `app/studio/shared` | the studio app (Compose Multiplatform, desktop and web) |
| `app/studio/desktopApp`, `webApp` | the studio's entry points |
| `core` | the contract of the apps and the service: transfer types, error codes, validation |
| `importer` | the GEDCOM importer: pure Kotlin, for the JVM and JS (the service) |
| `cli` | command-line tool: GEDCOM to SQLite, uploading media files to the service, and the schema as D1 migrations |
| `service` | the Kotlin/JS Cloudflare Worker, with one family tree in its D1 database |

The importer is ported from `ga_import.pas`; its schema (`Schema.kt`) is the old MS Access
schema, reconstructed from what the importer writes.

## Running

The apps need the service's URL at compile time: in `secret.properties` in the root (in
`.gitignore`), or with `-Pcloud_service_url=...`. For the local service:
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
  cli/build/install/gedcom-import/bin/gedcom-import data/sample/555SAMPLE.GED sample.sqlite
  ```
  Options: `--mark <tag>` (stored in `mark_tag`, default the file name), `--refn-type <type>`,
  `--force`, `--quiet`; `--migrations <directory>` writes the schema as D1 migrations.
- Checking a database: `gedcom-import --check <database.sqlite>` lists links to rows that do
  not exist and rows that nothing refers to (exit code 1 when it finds any).
- Additions to an existing database: a GEDCOM file with only the new records and facts.
  ```
  cli/build/install/gedcom-import/bin/gedcom-import --add additions.ged family.sqlite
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
cp wrangler.example.toml wrangler.toml      # fill in the placeholders (any id works locally)
cp .env.example .env                        # set the secrets
```
Then:
```
./gradlew :service:build
cd service
npx wrangler d1 migrations apply aitona --local
npx wrangler dev
```
Import a GEDCOM file (it replaces all data; `mark` sets `mark_tag`):
```
curl -X POST -H "Authorization: Bearer <IMPORT_TOKEN>" --data-binary @data/sample/bach.ged \
  "http://localhost:8787/import?mark=bach"
```
Add an additions file (see above) to the data instead: `?mode=add&mark=<tag>`.
The index of the whole tree, for the tree view, for a logged-in user (`<ACCESS_TOKEN>`: the
`idToken` of `/login`, below), or for anyone when the var `TREE_PUBLIC` is `"true"` (only for public
data, such as the Bach sample):
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" http://localhost:8787/tree
```
The details of one individual (names, ids, events, notes, media), on the same condition:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -d '{"id":12}' http://localhost:8787/person
```
The whole tree as a GEDCOM 5.5.1 file (UTF-8), on the same condition (the apps' "Export
GEDCOM"; offline from a database: `gedcom-import --export <database.sqlite> <output.ged>`):
```
curl -H "Authorization: Bearer <ACCESS_TOKEN>" -o tree.ged http://localhost:8787/export
```
All names of one individual, in their new order (the first is the main name), for a user with
EDIT: a name with an `id` keeps its row and sources, one without is added, one left out is
removed (with its sources). The answer is the individual as `/person` gives it:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"names":[{"id":40,"given":"John","surname":"Johnson"},{"given":"Jonathan","surname":"Johnson","suffix":"Sr"}]}' \
  http://localhost:8787/person/names
```
One event, for a user with EDIT: a new one (without `id`; with `family` for a family event such as
MARR), or a change of one; `/person/event/delete` with `{"individual":12,"event":34}` deletes one
(with its sources). The date is checked; `15-05-1995` becomes `15 MAY 1995`:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"event":{"code":"OCCU","attribute":"Organist","date":"ABT 1850","place":"Arnstadt"}}' \
  http://localhost:8787/person/event
```
One note, for a user with EDIT: a new one (without `id`; with `family` for a note of a family), or
a change of one; `/person/note/delete` with `{"individual":12,"note":56}` deletes one (with its
sources). A note that is used elsewhere too (a GEDCOM NOTE record) changes there as well, and is
only unlinked when deleted:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: application/json" \
  -d '{"individual":12,"note":{"text":"Organist in Arnstadt\nfrom 1703"}}' \
  http://localhost:8787/person/note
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
go to `wrangler dev`'s log, with their links (only with a localhost `PUBLIC_URL`). The account
calls take JSON only (`Content-Type: application/json`); `<ACCESS_TOKEN>` is the `idToken` of
`/login`. If the email of the first administrator failed, or its link expired, the same call
sends it again, as long as no administrator has logged in. The first administrator, with the IMPORT_TOKEN
(only while there is no administrator), gets the email with a link to choose a password:
```
curl -X POST -H "Authorization: Bearer <IMPORT_TOKEN>" -H "Content-Type: application/json" \
  -d '{"email":"<address>","name":"<name>","isAdmin":true}' http://localhost:8787/users/invite
curl -X POST -H "Content-Type: application/json" \
  -d '{"email":"<address>","password":"<password>"}' http://localhost:8787/login
```
After that, the administrator invites others (`POST /users/invite` with their own access token),
and manages them (`GET /users`, `POST /users/update`, `POST /users/resend`). The other account
calls: `/refresh_token`, `/logout`, `/password_reset`, `/change_password` and `/me`; the
links in the emails open `/invite` and `/password`.
## Media files

Photos and documents (the OBJE files of the GEDCOM file) are in R2, in a private bucket that
only the worker reads; D1 has one row per file (`ai_media`), by its path as the GEDCOM file
writes it, so an import keeps them. An image also gets a display copy (WebP, at most 1024 px),
made once by the Cloudflare Images binding. `wrangler dev` simulates both locally.

Upload the media files of a GEDCOM file (only new or changed ones; the token is not an option, so
it stays out of the shell history):
```
export AITONA_IMPORT_TOKEN=<IMPORT_TOKEN>
cli/build/install/gedcom-import/bin/gedcom-import --upload-media http://localhost:8787 \
  [--media-dir <directory>] family.ged
```
In the Studio, a user with EDIT and UPLOAD_MEDIA adds a file to an individual; the bytes are the
body, the name and title are parameters. It is stored as `aitona/<start of its sha256>/<name>`,
or, when the same file was uploaded before, the new link refers to that one. The answer is the
individual as `/person` gives it:
```
curl -X POST -H "Authorization: Bearer <ACCESS_TOKEN>" -H "Content-Type: image/jpeg" \
  --data-binary @opa.jpg "http://localhost:8787/person/media?individual=12&name=opa.jpg&title=Opa%20in%201920"
```
Another title with `/person/media/change` (`{"individual":12,"media":7,"title":"..."}`), and
`/person/media/delete` (`{"individual":12,"media":7}`) removes it from the individual, for a user
with EDIT. The stored file stays.

A file is looked for as written, relative to the GEDCOM file, and in `--media-dir` by its path or
by its name only (for old paths such as `C:\Photos\opa.jpg`). Files that are not found are
listed. For the deployed service, first `npx wrangler r2 bucket create aitona-media`.

## Documents

Newsletters, pictures of farms and graves, notes of meetings: files in the same R2 bucket, under
`documents/`, in folders, with an index that you keep by hand, `documents/index.json`. The
Documents page shows the folders in the order of the index and the documents newest first;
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
are plain names (no `/`), folders go at most 5 deep; `description` (of a folder or document)
and `date` (YYYY-MM-DD) are optional. Upload the files and the index with wrangler, from
`service/` (`--local` for `wrangler dev`, `--remote` for the deployed service); no deploy is
needed:
```
npx wrangler r2 object put aitona-media/documents/newsletters/2026-11.pdf --file 2026-11.pdf --local
npx wrangler r2 object put aitona-media/documents/index.json --file index.json --local
```
Without an index the page says there are no documents yet; an index that is not valid JSON
gives an error (and the reason in the worker's log).

## Migrations

The migrations in `service/migrations` are generated from the importer's `Schema.kt`; after a
change of the schema, regenerate them (a test fails until then). A migration that is applied never
changes: new tables go in a new one (see `SqlExport.migrations`). The schema has autoincrement ids,
foreign keys with cascaded deletes and triggers, so a delete by hand leaves nothing broken (see
[docs/SCHEMA.md](docs/SCHEMA.md)). The migrations before that are in `service/migrations_v1`,
which wrangler doesn't apply.

In `sqlite3`, foreign keys are off by default, so start with `PRAGMA foreign_keys = ON;` (or put
it in `~/.sqliterc`). Otherwise a delete by hand doesn't cascade. The D1 explorer always has them
on.
```
cli/build/install/gedcom-import/bin/gedcom-import --migrations service/migrations
```

## Deploying

Each family tree has its own service and its own two web apps, as separate Workers that deploy
independently: the service (with its D1 database and R2 bucket) and, with static files only, the
Viewer and the Studio. The web apps call the service from another address, which the service allows
through CORS.

1. The service: `service/wrangler.example.toml` → `service/wrangler.toml`; its first deploy is
   described at the top of that file. Then `./gradlew :service:build` and, from `service`,
   `npx wrangler deploy`.
2. Each web app: `app/viewer/webApp/wrangler.example.toml` → `wrangler.toml` (likewise for
   `app/studio/webApp`), with a name of its own. Build it with the service's address built in, and
   deploy it:
   ```
   ./gradlew :app:viewer:webApp:wasmJsBrowserDistribution -Pcloud_service_url=https://<service-address>
   cd app/viewer/webApp && npx wrangler deploy
   ```
   The same for the Studio, with `:app:studio:webApp` and `app/studio/webApp`. Without `-P`, the
   address in `secret.properties` is built in: for a deploy, check that it isn't
   `http://localhost:8787`.
3. The web apps' addresses in `ALLOWED_ORIGIN` of `service/wrangler.toml` (comma-separated), and
   `APP_URL` the Viewer's (linked from the invite and password pages); then deploy the service
   again.

The `wrangler.toml` files are in `.gitignore`: their names and addresses are per tree.

## Tests

```
./gradlew :importer:allTests :cli:test :core:allTests :service:jsTest :app:common:allTests :app:viewer:shared:allTests :app:studio:shared:allTests
```
Every test task prints how many tests it ran.

Kotlin/JS uses npm (`kotlin.js.yarn=false`); after a change of JS dependencies, run
`./gradlew kotlinUpgradePackageLock kotlinWasmUpgradePackageLock`.
