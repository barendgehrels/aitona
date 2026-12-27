# Accounts: users by invite, with permissions

A family tree is not public: only people the administrator invited may see it. They log in with
their email address and a password they chose themselves. What they may do depends on the
permissions the administrator gave them.

## Decisions

- **The worker keeps the accounts itself, without Firebase.** It stores the users and their
  password hashes in D1, signs its own tokens and sends its own emails. This is alternative 2
  of the blueprint's `FIREBASE_ALTERNATIVE.md`, made smaller by what Aitona doesn't have: no
  registration, no guests, no human check. The only outside service left is the one that
  delivers the emails (Resend), and that one is easy to replace.
- **Why not Firebase,** which the first version of this plan used:
  - The invite was Firebase's *password reset* email ("Reset your password for …"), with a text
    the project can't change. That's confusing for a relative who never had an account.
  - An address that already had a Firebase account needed special rules, because someone else
    might know its password.
  - The API key lets anyone make a Firebase account in the project. The worker refused them,
    but now there's nothing to refuse.
  - The price: we own the security rules (see [Security](#security)), and a person has a
    password per service, not one for all services in one Firebase project.
- **There is no registration.** The administrator invites, by email address. The worker sends
  the invited person a link to choose a password.
- **Permissions per user,** as booleans in the users table. The service checks a permission.
- **With a password, not with an email link.** With a sign-in link, every login on a new device
  needs the mailbox, and the link opens in the browser: the desktop app, Android and iOS would
  have to catch it (deep links, app links, universal links) or have the user paste it. A
  password works the same in every app. Sessions last long anyway (the refresh token), so logging
  in is rare.
- **One users table per service,** as there is one database per service.
- **The endpoints and their answers stay as in the blueprint,** so the apps' login (step 2) is
  written as there. Only how the worker makes and checks the tokens is new.
- **No users/identities split** (`FIREBASE_ALTERNATIVE.md` proposes one, for Google sign-in
  later): with email and password only, the users table holds the password hash itself. Adding
  another sign-in method later means that split, with a migration.
- **Not a library yet.** Storage, mail, texts and settings are not behind interfaces: the
  handlers use D1, Resend and the Dutch texts directly. Lifting the code into the blueprint
  later means adding those seams first.

## Permissions

```kotlin
// core: account/Permission.kt
enum class Permission { VIEW, VIEW_MEDIA, EDIT, UPLOAD_MEDIA, MANAGE_USERS }
```

Every active user may `VIEW` and `VIEW_MEDIA`. The others come from the booleans in the table:
`may_edit` gives `EDIT`, `may_upload_media` gives `UPLOAD_MEDIA`, `is_admin` gives all of them.
One function in `core` turns a row into its set of permissions; the service checks that set,
the apps use it to show or hide menus.

The Studio offers presets that tick the boxes: Viewer (none), Editor (edit and upload media),
Administrator (everything). After that each box can be changed on its own, for example someone
who may upload photos but not edit. A new permission later (newsletters with an audience, or
originals only for some) is a new column and a new enum value.

## The tables

Three program tables (`Schema.programTables`), in the generated migration `0001_schema.sql`
(see [SCHEMA.md](SCHEMA.md)). A user's sessions and password tokens go with the user;
`ai_users.indi_id` (nullable) is the individual the user is, for editing themselves later.

### `ai_users`

| Column | Type | What |
|---|---|---|
| `id` | INTEGER PRIMARY KEY | |
| `email` | TEXT, unique | in lower case |
| `name` | TEXT | how the administrator calls them |
| `password_hash` | TEXT | NULL until they chose a password; see [Passwords](#passwords) |
| `may_edit` | INTEGER 0/1 | may change the tree |
| `may_upload_media` | INTEGER 0/1 | may upload photos and documents |
| `is_admin` | INTEGER 0/1 | may do everything, including managing users |
| `status` | TEXT | `invited`, `active`, `blocked` |
| `invited_by` | INTEGER | `ai_users.id`; NULL for the first administrator |
| `created_at` | TEXT | ISO time: the invite |
| `activated_at` | TEXT | when they chose their first password |
| `last_login_at` | TEXT | updated on every login and refresh (as `synced_at` was) |
| `tokens_valid_after` | INTEGER | Unix seconds, set by every new password: access tokens issued before it are refused |

Removed compared to the Firebase version: `firebase_id` and `synced_at`.

### `ai_sessions`: one row per logged-in device

| Column | Type | What |
|---|---|---|
| `id` | INTEGER PRIMARY KEY | |
| `user_id` | INTEGER | `ai_users.id` |
| `token_hash` | TEXT, unique | SHA-256 of the secret of the current refresh token |
| `previous_hash` | TEXT | SHA-256 of the secret before; see [Refresh token](#refresh-token) |
| `rotated_at` | TEXT | when `token_hash` last changed |
| `created_at` | TEXT | the login |
| `expires_at` | TEXT | 180 days after the last refresh |

### `ai_password_tokens`: the links in the emails

| Column | Type | What |
|---|---|---|
| `id` | INTEGER PRIMARY KEY | |
| `user_id` | INTEGER | `ai_users.id` |
| `purpose` | TEXT | `invite` or `reset` |
| `token_hash` | TEXT, unique | SHA-256 of the token in the link |
| `created_at` | TEXT | |
| `expires_at` | TEXT | invite: 14 days; reset: 1 hour |

A user has at most one token: a new invite or reset email replaces the old token, so only the
latest link works. Using a token deletes it. Expired rows are deleted whenever a new token or
session is made; no cron trigger needed.

Only hashes are stored: someone who reads the database (a backup, an export) can't use the
tokens in it. A plain SHA-256 is enough for these, because they are 32 random bytes and can't be
guessed. Passwords are different (below).

## Passwords

- **PBKDF2-SHA256 through WebCrypto,** with 100,000 iterations (the most Workers allow) and a
  random 16-byte salt per password.
- **Stored with its settings:** `pbkdf2-sha256$100000$<salt>$<hash>`, both in base64url. If the
  number of iterations changes later, a login with the old number still works and rehashes
  the password with the new number.
- **Rules,** following NIST SP 800-63B (the US guidelines that most current advice is based
  on):
  - At least 10 characters, at most 128. Any character is allowed, including spaces, so a
    sentence works as a password ("Grandpa Charles came from Dover").
  - Not one from a short list of the most common passwords (`wachtwoord`, `1234567890`,
    `qwertyuiop` and the like, in `service/passwords/common-passwords.txt`, to extend as you
    like), also not with digits or symbols added before or after (`Welkom2026!`, `2026welkom`)
    or standing for letters (`P@ssw0rd123`); and not the
    user's own email address or name, or `SITE_NAME`. The service checks the list; the apps
    show its answer.
  - No composition rules ("a capital, a lowercase letter, a digit and a special character"):
    NIST advises against them. They make passwords harder to remember, but not much harder to
    guess, because people answer them the same way (`Welkom2026!`). Length helps more.
  - The page shows the rules before the user types, and the error names the rule that failed.
  - A check against leaked passwords (Have I Been Pwned's range API, which never receives the
    password itself) may come later.
- **CPU time:** 100,000 iterations take some tens of milliseconds. The Workers Paid plan has
  plenty of room; on the Free plan (10 ms CPU per request) `/login` may be cut off. The service
  is on the Free plan until it moves to Paid later this month, so:
  - The number of iterations is a var, `PASSWORD_ITERATIONS`, with 100,000 as the default.
  - Locally (`wrangler dev`) the limit doesn't apply, so development isn't affected.
  - If the Free plan cuts `/login` off before the move, the var is lowered for that time (not
    below 10,000). After
    the move it goes back to 100,000, and each user's hash is upgraded at their next login,
    because the stored hash names its own number of iterations. Real users come only after the
    move anyway.
  - The other way around doesn't help: a login checks a password with the iterations of its own
    hash. So `PASSWORD_ITERATIONS` is settled on the deployed worker *before* anyone chooses a
    password (`/invite/accept` and `/login` within the CPU limit), not after.

## Tokens

### Access token

A JWT signed with HS256, valid for 1 hour, with `iss` (`aitona`), `sub` (the user's `id`), `iat`
and `exp`.
The header carries a key id (`kid`).

- **Signed with the secret `TOKEN_SECRET`** (random, 32 bytes; shorter than 32 characters is
  refused). Checking it needs no key
  download, unlike Firebase's tokens.
- **Rotating the secret:** put the old one in `TOKEN_SECRET_PREVIOUS` and a new one in
  `TOKEN_SECRET`. New tokens get the new key id; tokens with the old one are still accepted
  until they expire (an hour later), and then `TOKEN_SECRET_PREVIOUS` can go. A token valid for
  longer than an hour is refused, whatever its signature. **After a leak** the old secret never
  goes in `TOKEN_SECRET_PREVIOUS`: whoever has it could sign tokens with it.
- The token is not stored. Blocking someone and a new password take effect at once anyway: every
  call reads the user's row (`requireUser`), which must be active, and a token issued before the
  row's `tokens_valid_after` is refused.

### Refresh token

`<session id>.<secret>`: the secret is 32 random bytes (base64url), stored only as a hash in
`ai_sessions`. The id finds the row, also for the previous secret.

- **A new secret on every refresh** (rotation). The session ends after 180 days without a
  refresh. The write is guarded by the hash it replaces, so of two parallel refreshes only one
  rotates; the other decides again.
- **Stolen-token detection:** presenting the *previous* secret of a session means two parties
  have it. Within 60 seconds of the rotation that's an innocent retry (the answer got lost): the
  worker answers with a new secret again, and the replaced one becomes the previous one, without
  moving the time of the rotation. After those 60 seconds the previous secret ends the session,
  and the device that still has the current one logs out too. So a thief who retries within the
  minute is caught when the owner comes back with the replaced secret after it.
- **Any other secret** (older, or made up) is refused, and the session stays: only a secret of
  the session itself can end it, so knowing an id is not enough to log someone out.
- **The app keeps the token of the latest answer,** and refreshes one at a time.
- **A new password** ends all of that user's sessions (`/change_password` gives the device a new
  one). **Blocking** ends all of them.

## The flows

### Invite

1. The administrator enters an email address, a name and the permissions in the Studio:
   `POST /users/invite`.
2. The worker adds the row (`invited`, without a password) and a password token (`invite`,
   14 days).
3. It sends the invite email, with a link to the invite page (below). The text is in the invited
   person's language and names who invited them, for example: subject "Invitation for Bach
   Family Tree", body "Johann invited you to Bach Family Tree. Choose your password with the
   link below … The link is valid for 14 days and works once." Its `Reply-To` is the inviter's address, so a reply reaches a person.

An address with a row already is refused (`INVITE`). For someone whose invite expired, the
administrator sends it again (`POST /users/resend`).

### Two pages: accepting an invite, and a new password

Accepting an invite and choosing a new password after "Forgot password" are two separate pages,
each with its own endpoint. They share the code underneath (the token check, the password rules,
the form), but not their texts.

| | Invite | Forgotten password |
|---|---|---|
| Link in the email | `<WORKER_URL>/invite#token=<token>` | `<WORKER_URL>/password#token=<token>` |
| Page | "Welcome to the family tree: Johann invited you. Choose your password." It shows the name and address the invite is for. | "Choose a new password for <address>." |
| Form sends | `POST /invite/accept {token, password}` | `POST /password/set {token, password}` |
| Token purpose | `invite` (14 days) | `reset` (1 hour) |
| Afterwards | the row becomes `active`, with `activated_at`; "Welcome, you can now log in in the app" | "Your password has been changed"; the user's other sessions end |
| Link no longer works | "Ask <inviter> to send the invite again" | "Ask for a new link with 'Forgot password' in the app" |

On both pages:

- **The token is in the fragment** (after `#`), so it never reaches the server's logs.
- **`GET` is a small HTML page** served by the worker, with some JavaScript: it reads the token
  from the fragment and shows the form, with the password twice. A `GET` changes nothing, so the
  link scanners of mail programs (which open every link) don't use up the token.
- **To show the name and address,** the page first calls `POST /invite/info {token}` or
  `POST /password/info {token}`, which checks the token without using it. An invalid token shows
  the "no longer works" text right away, before anyone types a password.
- **The token's purpose must match the endpoint:** a reset token on `/invite/accept` is refused,
  as is an invite token on `/password/set`.
- **Saving the form** checks the token (it exists, hasn't expired, has the right purpose) and the
  password rules, stores the hash, deletes the token and ends all sessions of the user. Then the
  page links to the Studio (`STUDIO_URL`).

Choosing the password through the invite link also proves the address: no separate email
verification.

### Login

`POST /login {email, password}`:

- The row by email must exist, have a password, and the password must match. All failures give
  the same `LOGIN` error, also for an invited user who has no password yet, so the answer
  doesn't tell who is invited.
- When no row or no password exists, the worker still hashes the given password against a dummy
  hash, so the time it takes doesn't tell either.
- A right password on a blocked row: `NO_ACCESS`. (That tells the person they were blocked,
  which only someone who knows the password learns.)
- Success: a new session, and `AccountResponse` with both tokens, the name and the permissions.

### Every other call

`requireUser(call)`: the access token's signature (`TOKEN_SECRET`, or the previous one by key id)
and expiry, then the row by `id`. It must be `active`, and the token issued after the row's
`tokens_valid_after`. Blocked, no row, or a token of before a new password is a 401 with
`SESSION_EXPIRED`, so the app logs out. `requirePermission(call, p)` adds the permission
check: a 403 with `PERMISSION`.

### Refresh

`POST /refresh_token {refreshToken}`: the session by the token's hash, see
[Refresh token](#refresh-token). The row must be `active`. Answers `AccountResponse`, with the
current permissions, so a change by the administrator reaches the app within the hour.

### Forgotten password, change password, log out

- `POST /password_reset {email}` sends the reset email (a `reset` token, 1 hour), but only to an
  address with an `active` row, and at most once per 5 minutes per user. It always answers OK,
  and at once: the lookup and the email happen after the answer (`waitUntil`), so neither the
  answer nor its time tells who is invited. (An `invited` user without a password asks the
  administrator to send the invite again.)
- `POST /change_password {currentPassword, password}`: the current password is checked too,
  so someone who picks up an unlocked phone can't take over the account. Answers new tokens;
  the user's other sessions end.
- `POST /logout {refreshToken}` deletes that session. The app also forgets its session when
  offline. (New compared to the blueprint, which had nothing to delete.)

### Managing users (administrator)

The Studio's settings have this for an administrator. `GET /users` lists them,
`POST /users/update {id, name?, mayEdit?, mayUploadMedia?, isAdmin?, status?, language?}` changes
a name, permissions or the language of their emails, or blocks and unblocks, and `POST /users/resend {id}`
sends the invite email again, with a new token (only for `invited` users); it names who invited
them first. An administrator can't block themselves or take away their own `is_admin`, and no
change may leave no active administrator. A change is written only while the user's status is
still the one the administrator saw: if the user accepted their invite meanwhile, say, the
change is refused (409) and the screen reloads. Invites and resends count against
`ACCOUNT_LIMITER` per administrator.

Blocking someone ends their sessions and keeps their row. `POST /users/delete {id}` removes the
account: the row, its sessions and its links; whom they invited keep their accounts, without an
inviter. Not for oneself, nor for the last active administrator.

### The first administrator

There is nobody to invite them. The var `FIRST_ADMIN_EMAIL` names their address. While no
administrator is active (invited or blocked ones don't count), `GET /first_admin` says so, and the
login screen offers "Send the invite to the administrator": `POST /first_admin/invite` mails that
address, never one the visitor typed, so whoever opens a new tree first can at most send a mail to
the administrator's inbox (`ACCOUNT_LIMITER`, one key for all). A new address is invited as
administrator; an invited one gets the invite again (the email failed, or its link expired); an
active or blocked one becomes an active administrator again and gets the email for a new
password. So when every administrator is blocked, the screen comes back: a way to recover.

## Emails

- **Sent through Resend's HTTP API:** `POST https://api.resend.com/emails`, with
  `Authorization: Bearer <RESEND_API_KEY>` and `from`, `to`, `subject`, `html` and `text`.
  The sending domain is verified once in Resend (DNS records).
- **Behind one function,** `sendMail(env, publicUrl, mail)`, so another provider (or
  Cloudflare's own email sending, when it's generally available) is a change in one place.
- **The texts are in the service,** in Dutch, with `SITE_NAME` and the inviter's name filled in.
  Two emails: the invite and the password reset.
- **Locally, without `RESEND_API_KEY`,** the worker writes the email with its link to the log
  instead of sending it, so the flows can be tested with curl and `wrangler dev`.
- A failure of Resend is `SEND_MAIL`, except for `/password_reset`, which always answers OK.
- **The emails** count against `MAIL_LIMITER`, 10 a minute for the resets (which anyone can
  ask for) and 10 for the invites (only administrators), so no route can use up the Resend
  quota, and a flood of resets doesn't stop the invites.

## Security

These are the rules that Firebase took care of before. Each gets a unit test.

- **Constant-time comparisons** of signatures and password hashes (`constantTimeEquals`; not
  `crypto.subtle.timingSafeEqual`, which Node lacks, where the tests run). Hashes of tokens are
  looked up in the database, so they need no comparison in code.
- **No answer tells whether an address is known:** login (the same error and roughly the same
  time), password reset (always OK).
- **Expiry and single use** of the password tokens: using one is a single `DELETE … RETURNING`,
  so two parallel submits can't both use it, and the password is stored only while the user
  still has the link's status. Rotation and theft detection of the refresh tokens; sessions and
  access tokens end on a new password and on blocking.
- **JSON only:** every body needs `Content-Type: application/json` (else 415) and at most
  16 KB (else 413). A browser then sends a preflight first, which foreign origins don't pass, so
  no web page can make its visitors' browsers call the service.
- **Rate limits:**
  - `LOGIN_LIMITER`, keyed per IP address *and* per email address: guessing one person's password
    from many addresses is slowed down too. `/change_password` is limited per user, under its
    own key.
  - **Lock:** after 10 wrong passwords in a row from one network (an IPv4 address, or an IPv6
    /64; `ai_login_failures`) a login from there is refused for a minute, and each next wrong one
    doubles that, up to a day, with the same error as a wrong password, even for the right one.
    Only that network: someone guessing locks out themselves, not the member, who logs in from
    their own. `/change_password` counts in the same way. A good password starts the count of its
    network again; a new password by email ends every lock of the user. A wrong password is
    counted after the answer, so the time doesn't tell which addresses have an account.
  - `ACCOUNT_LIMITER` per IP address on `/password_reset` (3 a minute).
  - `LOGIN_LIMITER` per IP address, under its own key, on the `info`, `accept` and `set` endpoints
    of the two pages: a visit takes a few calls, which the emails' limit of 3 would refuse.
  - `READ_LIMITER` per user (per IP address, by its /64 for IPv6, in a public tree) on `/tree`
    and the links of originals and documents (30 a minute each). A public tree's visitors without
    a login get a tree of at most a minute old, from the isolate, so they don't read every row
    each time. `EXPORT_LIMITER` on `/export`, 2 a minute. `UPLOAD_LIMITER` per user on media
    uploads (10 in 10 seconds; the CLI waits and tries again). Media whose bytes are stored
    already are not written to R2 or sent to Cloudflare Images again.
  - `MAIL_LIMITER` for the resets and for the invites apart, and the reset email at most once per 5 minutes per
    user, in one transaction, so a burst sends one.
  - At most one reset email per 5 minutes per user, so nobody can flood a mailbox.
- **Secrets only in the worker:** `TOKEN_SECRET`, `MEDIA_LINK_SECRET`, `RESEND_API_KEY`.
- **Before deploying,** a review of the account code against this list.

## Endpoints

| Endpoint | Who | Body | Answer |
|---|---|---|---|
| `POST /login` | anyone, `LOGIN_LIMITER` | `LoginRequest(email, password)` | `AccountResponse` |
| `POST /refresh_token` | anyone | `RefreshTokenRequest(refreshToken)` | `AccountResponse` |
| `POST /logout` | anyone | `RefreshTokenRequest(refreshToken)` | – |
| `POST /password_reset` | anyone, `ACCOUNT_LIMITER` per IP | `PasswordResetRequest(email)` | – |
| `GET /invite` | anyone | – | the invite page (HTML) |
| `POST /invite/info` | anyone with a token, `LOGIN_LIMITER` per IP | `TokenRequest(token)` | `TokenInfo(name, email, invitedBy)` |
| `POST /invite/accept` | anyone with a token, `LOGIN_LIMITER` per IP | `SetPasswordRequest(token, password)` | – |
| `GET /password` | anyone | – | the new-password page (HTML) |
| `POST /password/info` | anyone with a token, `LOGIN_LIMITER` per IP | `TokenRequest(token)` | `TokenInfo(name, email)` |
| `POST /password/set` | anyone with a token, `LOGIN_LIMITER` per IP | `SetPasswordRequest(token, password)` | – |
| `POST /change_password` | user | `ChangePasswordRequest(currentPassword, password)` | `AccountResponse` |
| `POST /me` | user | – | `MeResponse(email, name, permissions)` |
| `GET /users` | `MANAGE_USERS` | – | `UsersResponse` |
| `POST /users/invite` | `MANAGE_USERS` | `InviteRequest(email, name, mayEdit, mayUploadMedia, isAdmin, language)` | `UserInfo` |
| `POST /users/update` | `MANAGE_USERS` | `UpdateUserRequest` | `UserInfo` |
| `POST /users/resend` | `MANAGE_USERS` | `ResendRequest(id)` | – |
| `POST /users/delete` | `MANAGE_USERS` | `DeleteUserRequest(id)` | – |
| `GET /first_admin` | anyone | – | `FirstAdminResponse(isNeeded)` |
| `POST /first_admin/invite` | anyone, while no administrator is active; `ACCOUNT_LIMITER` | `FirstAdminRequest(language)` | – |
| `POST /upload_token` | `UPLOAD_MEDIA` | – | `UploadTokenResponse(token, expiresAt)` |
| `POST /media/link` | `VIEW_MEDIA` | `MediaLinkRequest(sha256)` | `MediaLinkResponse(url)` |

`AccountResponse(idToken, refreshToken, email, name, permissions)`: the app knows at once
what to show (an Edit menu only with `EDIT`, Users only with `MANAGE_USERS`). The service checks
every call again. The name `idToken` stays, as in the blueprint, although it's now our own
access token.

### What changes for the existing endpoints

| Endpoint | Who |
|---|---|
| `/tree`, `/person` | a user with `VIEW` |
| `GET /media/…/display` | a user with `VIEW_MEDIA` |
| `GET /media/…/original` | a signed link (below) |
| `/import` | a user with `MANAGE_USERS`: it replaces what everyone edited |
| `POST /media`, `/media/missing` | a user with `UPLOAD_MEDIA`, or their upload token (the CLI) |
| `POST /person/media` | a user with `EDIT` and `UPLOAD_MEDIA`, or their upload token |

An upload token (`ai_upload_tokens`) is for the CLI, which uploads the media of a GEDCOM file:
"Upload media" in the Studio's settings gives one, valid for 6 hours. It is stored as a hash, one
per user; on every request its user must still be active and have the permissions. Blocking or
deleting the user ends it. Every change has a user behind it, in the log too: there is no shared
secret with write access.

`VIEWER_PUBLIC` is a switch for public data only: a showcase, locally or as a deployed demo
Worker with its own D1 and R2. Its Viewer reads without logging in; its Studio is as for any
tree, and changing the data still needs a user with permission. Never set it on a Worker with
the family's data.

### Opening an original: a short-lived link

Every user may open the full-size originals (`VIEW_MEDIA`). The display copies are shown inside
the app, which sends the token with the call. An original opens in the browser instead (a PDF,
a large scan), and a browser cannot send the token. So:

1. "Open original" in the app calls `POST /media/link {sha256}`, with the token, as every call.
   The worker checks `VIEW_MEDIA` and that the file exists.
2. It answers with a URL that is valid for 5 minutes:
   `/media/<sha256>/original?expires=<unix time>&signature=<HMAC-SHA256 of sha256 and expires>`,
   signed with the secret `MEDIA_LINK_SECRET`, which only the worker knows.
3. The app opens that URL in the browser. `GET` checks the signature (in constant time) and the
   time, and streams the file from R2. A wrong signature, or a link after its 5 minutes, gets
   a 403; the browser then shows "This link has expired, open the original again from Aitona".
4. Note that if `VIEWER_PUBLIC` is set to `true`, the link will never expire.

What that means:

- **Storing or sharing the URL is of no use:** a bookmark, a copied link in an email or a chat,
  or the browser history all stop working after 5 minutes. Changing the time or the file in
  the URL breaks the signature; making a new signature needs the secret.
- **Within those 5 minutes the link works for anyone who has it,** as any download link. That
  window is short on purpose.
- **What it does not prevent:** someone who may see the original can save the downloaded file
  and pass that on, as they can take a screenshot of a photo. No web system prevents that; the
  invite decides who can see a file at all.
- **Revoking:** blocking a user stops their new links at once; a link they got already ends
  within 5 minutes. Changing `MEDIA_LINK_SECRET` ends all links at once.
- The display copies need no link: the app gets them with the token
  (`GET /media/<sha256>/display`).

## Error codes

The blueprint's account codes, as far as used: `REFRESH_TOKEN` (101), `SESSION_EXPIRED` (102),
`TOKEN_VALIDITY` (103, existing), `SEND_MAIL` (104), `LOGIN` (106), `CHANGE_PASSWORD` (107: a
wrong current password), `TOO_MANY_REQUESTS` (114).
`AUTHENTICATION` (109, a failure at Firebase) is no longer used. Plus, for Aitona:

| Code | Name | Status | When |
|---|---|---|---|
| 116 | `PERMISSION` | 403 | a user without the permission the call needs |
| 117 | `INVITE` | 400 | an invite or user change that is refused: an invalid address, one with a row already, blocking yourself |
| 118 | `NO_ACCESS` | 403 | a right password, but the user is blocked |
| 119 | `MEDIA_LINK` | 403 | a link of an original that is expired or wrongly signed |
| 120 | `PASSWORD_LINK` | 400 | an unknown, used or expired token, or one with the wrong purpose, on the invite or password endpoints |
| 121 | `PASSWORD_RULES` | 400 | a new password that breaks a rule; the message names the rule |

## Configuration

- **Vars:**
  - `WORKER_URL`: the worker's own address, for the links in the emails. A var, not taken from
    the request, so a forged `Host` header can't change the links.
  - `SITE_NAME`: the name in the emails and on the two pages, for example "Bach Family Tree".
  - `MAIL_FROM`: the sender, for example `Bach Family Tree <bach@<domain>>`, on a domain
    that is verified in Resend. The invite's `Reply-To` is the
    inviter's address; the reset email has none.
  - `STUDIO_URL` (optional): the Studio, linked from the two pages. By default `WORKER_URL`
    with `/studio/`, where a deployed worker serves it; none locally.
  - `FIRST_ADMIN_EMAIL`: the first administrator's address (see above).
  - `PASSWORD_ITERATIONS` (optional, default 100,000): see [Passwords](#passwords).
- **Secrets:** `TOKEN_SECRET` (random, at least 32 bytes; `TOKEN_SECRET_PREVIOUS` only while rotating),
  `RESEND_API_KEY` (optional locally), `MEDIA_LINK_SECRET` (random, at least 32 bytes). Locally all of
  these in `service/.env`. For remote put them in `service.env.<tree>`
- **Bindings:** `LOGIN_LIMITER` and `ACCOUNT_LIMITER` (`[[ratelimits]]`), as now.
- **Removed:** `FIREBASE_PROJECT_ID` and `FIREBASE_API_KEY`. Nothing to set up in a Firebase
  console.

## What changes in the code of step 1

Step 1 was written for Firebase; this plan replaces part of it.

- **Removed:** `authentication/Firebase.kt`, `IdToken.kt`, `SigningKeys.kt`, `IdTokenTest.kt`
  and `account/Activation.kt` (the rules for existing Firebase accounts).
- **Added in the service:**
  - `Passwords.kt`: hashing and checking; the rules are in `core` (`passwordProblem`), applied
    by `account/PasswordRules.kt`.
  - `AccessToken.kt`: signing and checking the JWT, with the key id.
  - `Sessions.kt`: the refresh tokens.
  - `PasswordTokens.kt`: the tokens in the links.
  - `Mail.kt` (Resend, or the log) and `MailTexts.kt`.
  - `PasswordPages.kt`: the two HTML pages, sharing one form; `PasswordLinks.kt` for their
    endpoints.
  - `/logout` in `RefreshToken.kt`.
  - `AccountEnv.kt` (the settings), `foundation/Html.kt` (escaping).
  - Tests of the SQL against Node's own SQLite (`testing/FakeD1.kt`).
- **Extended:** `WebCrypto.kt` (PBKDF2, SHA-256, random tokens, `constantTimeEquals`), `Schema.kt` and the
  migration, `Env.kt`, the `wrangler.example.toml` and `.env.example`, the error codes, and in
  `core` `ChangePasswordRequest` and the new `TokenRequest`, `TokenInfo` and
  `SetPasswordRequest`.
- **Unchanged:** permissions, `requirePermission`, the users endpoints apart from the email they
  send, the signed media links, the checks on the existing endpoints.
- Roughly 300 lines out and 450 to 550 in, plus tests.

## The apps

- **`SessionStore`** (in `app/common`), as in the blueprint: the session in local storage,
  the token refreshed when a call needs it, logged out on `SESSION_EXPIRED`. Local storage is
  new here: the blueprint's interface, DataStore on Android, iOS and the desktop,
  `localStorage` on the web. Refreshes go one at a time, so two calls don't both use the same
  refresh token.
  - **Only what continues the session** is stored: the two tokens and the email. The name and
    the permissions come with the refresh at startup, so until it answers (or offline) the
    menus that need a permission stay hidden. Besides the session, the store keeps where the
    user was: the selected individual, what the tree's nodes show, and the chart.
  - **One store per app** (`~/.aitona/aitona-viewer.preferences_pb` and `…-studio…` on the
    desktop, a name prefix on the web): if the Studio and the Viewer shared a session, one app's
    refresh would make the other's token the previous one, which the worker takes for a stolen
    token after a minute.
  - **A refused access token** (`TOKEN_VALIDITY`: its secret was replaced, or the device's clock
    is off) is refreshed once, and the call retried.
  - **Logging out** forgets the session at once, and ends it at the worker in the background.
  - **The tokens stay out of backups:** `allowBackup="false"` on Android, excluded from backups on
    iOS.
- **Login screen,** for both apps: email, password, "Forgot password". The tree's gateway sends
  the token; a 401 shows the login screen.
- **Account menu:** name, change password (with the current one), log out.
- **Studio, Users screen** (only with `MANAGE_USERS`): the list with status and permissions;
  invite (with the presets); change permissions or name; block and unblock; send the invite
  again.
- **Media:** "Open original" first gets a signed link.

## Steps

1. **Service and core:** as described above, replacing the Firebase parts of the step-1 code.
   Tested with unit tests (permissions, passwords, tokens, the security rules, signed links), and
   with curl against `wrangler dev`: everything runs locally now, the emails in the log.
   Then once against Resend with a real address, and measuring `/login`'s CPU time.
2. **Both apps:** local storage, `SessionStore`, the login screen, the account menu, the token
   on every call.
3. **Studio:** the Users screen.
4. **Media:** signed links for originals; the CLI with a user's upload token (the
   `IMPORT_TOKEN` is gone).

## Decided

- **Accounts:** in the worker itself, without Firebase.
- **Originals:** every user may open them, through the short-lived link.
- **The invite email:** our own, in Dutch, through Resend.
- **More than one administrator:** allowed.
