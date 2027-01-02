# The service configuration

`wrangler.example.jsonc` is the template for the Cloudflare Wrangler configuration of the service.
It has no comments; this file explains it.

Copy it to `wrangler.jsonc` (in `.gitignore`) and fill in the `<placeholders>`. Wrangler reads
either `wrangler.jsonc` or `wrangler.toml`: keep one of them in this folder.

The top level is local development (`npx wrangler dev`; the web apps then run from Gradle). Each
deployed tree is an environment under `env`, with its own worker, D1 database and R2 bucket. The
example has one: `bach` (a showcase: a public Viewer, a Studio behind a login). Rename and add as
needed; the names are also the argument of `scripts/deploy.sh`. Wrangler doesn't pass `vars` and
bindings down to an environment: each repeats them.

The service is a Kotlin/JS worker, with one family tree in its D1 database. Deployed, the same
worker also serves the tree's web apps: the Viewer at `/`, the Studio at `/studio/`.

## Texts and templates

The emails and the password pages are not in the code: their wording and layout are HTML templates
in the R2 bucket of MEDIA, one per language. This way, it can be configured for your family tree purposes.
They can be changed and uploaded again (without a deploy, changes are picked up within 5 minutes).

The templates, general and usable for any family tree, are in `texts/`:

| File in R2 (top of the bucket) | Contents |
|---|---|
| `texts/invite-mail.<language>.html` | the invite email: the subject is its `<title>` |
| `texts/invite-page.<language>.html` | the invite page, the page of the invite link |
| `texts/reset-mail.<language>.html` | the forgotten-password email |
| `texts/password-page.<language>.html` | the forgotten-password page |

Copy the samples and (optionally) configure them for your tree:
the wording, the layout, and for a page the header
(`<header>{site}</header>`), which can be a fixed name such as `Family Portal Bach`. A template
without a file in its language falls back to `en`. The text part of an email is made from its HTML.

A template contains many placeholders:

* `{site}`, `{name}`, `{link}`, `{days}`, `{minutes}` and `{inviter}` are filled in for the mails;
* `{site}`, `{lang}`, `{min}` and `{max}` for the pages.
* `{script}` (pages only) must stay at the end of the body.
* `{?inviter}…{/inviter}` is kept when there is an inviter, and `{!inviter}…{/inviter}` when there is none
  (the first administrator invites themselves). Also works for the other names.
* The messages the page's script shows later (e.g. `Dear {name}.` or the errors) are hidden elements with `data-text="<name>"`.
* Keep their names and the element ids (`message`, `form`, `password`, …);
* The placeholders `{name}`, `{email}` and `{inviter}` in them are filled in by the script.

## Local development

For the very first time, or after removing the `.wrangler` folder, create the D1 database (by applying migrations):

```
npx wrangler d1 migrations apply aitona-db --local
```

Also fill the R2 buckets with the templates described above, like:

```
npx wrangler r2 object put aitona-media/texts/invite-mail.en.html --file texts/invite-mail.en.html --local
```

*If you renamed the database `aitona-db` or `aitona-media` in your `wrangler.jsonc`, change it accordingly.*

There are four html templates for every language. You can use the script `scripts/populate_r2.sh` that will upload all templates for all languages. It can be used to populate R2 locally and remotely, and also for resynchronization.

In summary, these steps will:

* create an empty database with the Aitona schema applied
* create an R2 media bucket with templates that are required to invite users including the administrator on first usage of the studio.

After every change in the service configuration, call for local development:

```
npx wrangler dev --local
```

Or, if the service source code changes, from the root:

```
./gradlew :service:build && (cd service && npx wrangler dev --local)
```

*As described in the root README.md, with the studio you can then invite yourself and import a gedcom.*

## Prefill the tree with a gedcom (optional)

Instead of importing the gedcom in the UI, locally, you could execute:

```
db=$(find . -name "*.sqlite" | grep \/d1\/ | grep -v -e metadata)
../cli/build/install/gedcom-cli/bin/gedcom-cli ../data/sample/bach/bach.ged --add ${db}
```

The `-add` is necessary because the sqlite already exists.

## Preparing the remote environment

To prepare the environment in Cloudflare, first create the D1 database and the R2 buckets.

1. `npx wrangler d1 create aitona-<tree>` (put its id in the environment's `d1_databases`)
2. `npx wrangler r2 bucket create aitona-<tree>-media`

Then configure the `wrangler.jsonc` file. This is done per environment. We take `bach` here as an example:

```jsonc
  "env": {
    "bach": {
      "name": "aitona-bach-v3",
      ...
```

Further, if this is the basename, complete the fields:

* `vars.WORKER_URL`: make it `https://aitona-bach-v3.yourname.workers.dev`
* `vars.STUDIO_URL`: make it `https://aitona-bach-v3.yourname.workers.dev/studio`
* `vars.FIRST_ADMIN_EMAIL`: set the administrator's email address, like: `yourmail@example.com`
* 

* `d1_databases.database_id` as found out when creating the d1 database
* 


1. `npx wrangler secret put <NAME> --env <tree>`, for each secret (see below)


3. The domain of `MAIL_FROM` verified in Resend (its DNS records), and `WORKER_URL`
4. `scripts/deploy.sh <tree>`
5. Before anyone chooses a password: on the Free plan, check that `/invite/accept` and `/login`
   stay within the CPU limit (`PASSWORD_ITERATIONS` below)
6. The first administrator: the login screen of the app offers to send the invite to
   `FIRST_ADMIN_EMAIL`; then the data: "Import GEDCOM" in the Studio's settings (or
   `data/sample/import_all.sh`), and the media with an upload token (the root `README.md`,
   "Accounts")

## Deploy script

`scripts/deploy.sh <tree>` builds the service and both web apps, applies the migrations,
resynchronizes the templates, and then deploys the service and the web apps using:
`npx wrangler deploy --env <tree>`.

## Settings

### Top level

- `name`, `main`, `compatibility_date`: the worker. `main` is `index.js`.
- `minify`: less code to parse at each cold start.
- `upload_source_maps`: readable stack traces in Cloudflare's logs despite minify.

### `vars`

Required variables:

- `FIRST_ADMIN_EMAIL`: the administrator's email address. While there is no active administrator (a new
  tree, or every one blocked), the login screen offers to send the invite there.
- `WORKER_URL`: the worker's own address. The links in the emails go
  there, and `scripts/deploy.sh` builds the web apps to call the service there.
- `SITE_NAME`: the name in the emails and on the password pages, and in the page titles of the
  Viewer and the Studio (`<SITE_NAME> Viewer`, `<SITE_NAME> Studio`). `scripts/deploy.sh` builds the
  web apps with it, so a change needs a new deploy.
- `MAIL_FROM`: the sender of the emails. Locally, without th secret `RESEND_API_KEY`,
  the email texts are written in the console, for developer convenience.

Optional variables:

- `ALLOWED_ORIGIN`: other web apps' origins, comma-separated, for CORS. The worker's own address
  (the web apps it serves) and `http://localhost:8080` (the local web app) are always allowed.
  In the sample deployment you can leave it empty: the apps are deployed under the workers name.
- `STUDIO_URL`: the Studio, linked from the password pages after choosing a password. Optional: by
  default `WORKER_URL/studio/`, where the worker serves it (none locally). Set it only for a Studio
  elsewhere.
- `VIEWER_PUBLIC`: `true` for a showcase without login (Bach example). Use it only for public data.
  Anyone can (without logging in) read the tree, its details, its media, its documents and its export.
  The Studio is never public. An administrator, invites, and changing the data needs a user with
  permission. `scripts/deploy.sh` builds the Viewer to match (the root `README.md`, "Showcase"). Note that it is a `Boolean` variable.
- `PASSWORD_ITERATIONS`: optional. PBKDF2 iterations of new password hashes: `"100000"` (the most
  Workers allow) unless the Free plan's CPU limit cuts `/login` off; then lower for a while, at
  least `"10000"`. A login checks a password with the iterations of its own hash: lowering this
  helps existing users only after they chose a new password, so settle it before anyone chooses
  one.
- `MAX_MEDIA_BYTES`: optional. The largest media file in bytes, as a number: `4194304` (4 MB) by
  default, without the var. Larger uploads are refused with 413. The apps and the CLI still check
  against 4 MB themselves. Note that it is an `Int` variable.
- `HAS_NOTES`, `HAS_SOURCES`, `HAS_DOCUMENTS`, `HAS_GEDCOM`: optional. `false` hides the notes, the
  sources, the documents, or the GEDCOM export and import in the apps; `true` by default, without
  the var. Note that they are `Boolean` variables.
- `ALLOW_REPLACING_IMPORT`: optional. `true` lets an import replace all data, also when the
  database already has individuals. Without it (the default), only the first import replaces
  (into an empty database); after that only additions are accepted, so nobody replaces everyone's
  edits by accident. Set it for a fresh start, import, and remove it again (in the Cloudflare
  dashboard, or in the file and deploy). Note that it is a `Boolean` variable.

### Secrets

Locally: put them in `service/.env`.

Remote: set with `npx wrangler secret put <NAME> --env <tree>`

- `MEDIA_LINK_SECRET`: signs the 5-minute links of originals and documents
- `TOKEN_SECRET`: signs the access tokens. To rotate: copy the old one in
  `TOKEN_SECRET_PREVIOUS` for an hour, then remove it.
- `RESEND_API_KEY`: sends the invite and password emails.

To generate `MEDIA_LINK_SECRET` or `TOKEN_SECRET`, you can use `openssl rand -base64 32` or use an [online tool](https://it-tools.tech/token-generator). Note that the `MEDIA_LINK_SECRET` is still used for encryption, is `VIEWER_PUBLIC` is set to `true`, but it is not verified at server side.

### `d1_databases`

- `binding`: `DB`, the name the code uses.
- `database_name`: the D1 database.
- `database_id`: `"local"` locally (any id works); the id of the remote database otherwise.
- `migrations_dir`: `migrations`.

### `r2_buckets`

The media files (photos, documents): private, reached only through this worker, which checks who
may read them. Never enable public access (r2.dev or a custom domain) on a bucket.

### `images`

Cloudflare Images: the display copy of an uploaded image (a WebP of at most 1024 px), once per
upload. Within the free transformations a month.

### `ratelimits`

Rate limits; the period can only be 10 or 60 seconds. The `namespace_id`s are unique in the
Cloudflare account: each environment has its own. A missing one makes its endpoints answer 503.
Rate limits don't inherit into an environment either: each environment lists all six, with its own
`namespace_id`s.

- `LOGIN_LIMITER`: `/login` per IP and per address, `/change_password` per user, the links per IP.
- `ACCOUNT_LIMITER`: `/password_reset` per IP address; invites per administrator.
- `MAIL_LIMITER`: the emails (the Resend quota): the resets, and the invites apart.
- `READ_LIMITER`: `/tree` and the links of originals and documents, per user (else IP).
- `UPLOAD_LIMITER`: media uploads per user (the CLI too: it waits and tries again).
- `EXPORT_LIMITER`: `/export` (the tree as GEDCOM) per user (else IP).

### `assets`

The web apps, put together by `scripts/deploy.sh`: the Viewer at `/`, the Studio at `/studio/`. A
request that is no file goes to the service. One folder for all trees: `deploy.sh` builds and
deploys in one go.

### Environments (`env.<tree>`)

- `name`: the worker's name. For a private tree, a random suffix: the `workers_dev` address is
  public.
- `workers_dev`: `true` gives the worker a `workers_dev` address.
- Own domain, later: put `"routes": [{ "pattern": "<domain>", "custom_domain": true }]` in the
  environment. Cloudflare makes its DNS record and certificate at the first deploy (don't make a
  DNS record of that name yourself). The workers.dev address stays.
