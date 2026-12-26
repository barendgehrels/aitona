# Aitona

## Architecture

This product follows the architecture as outlined by the author here:
https://github.com/barendgehrels/kotlin-everywhere-blueprint

In summary
* it is Kotlin only
* the client side (the apps) uses Kotlin Multiplatform and can be used on Desktop, Web, Android, iOS
* the server side (the service) uses Kotlin compiled to JS and is to be deployed on Cloudflare 
* authentication is implemented using JWT but not using Firebase or similar

## Only English terminology

This is open source and must be understandable for non-Dutch speakers. Use English terms in
code, comments, tests, docs and examples: for example `PedigreeChart` instead of
`Kwartierstaat`. Only the Dutch translations (`values-nl`, the `*.nl.html` templates in `service/texts`) are in Dutch.

## No personal information in git

This repository must never contain personal information: not in code, comments, tests, docs,
or committed samples. The family's real data stays in the gitignored `data/family/` folder and
in the databases. Never copy anything from there into a committed file.

- Use made-up English names in tests, examples and comments (John Johnson, Mary Smith, Peter,
  Ken Fisher, …). Never use a name, place, date or note from the family tree, not even only a
  surname.
- Use `example.com` addresses for emails in tests and examples.
- The only committed genealogical data is the public Bach sample in `data/sample/`.
- No secrets: addresses, tokens, keys and passwords live in the gitignored `service/.env`,
  and `wrangler.jsonc` files. Only the `*.example` files are committed,
  with empty values or `<placeholders>`.
- No real Cloudflare addresses (workers.dev names, deployed URLs, D1 database ids): use
  placeholders such as `https://<service-address>`.

Before every commit, check the diff for any of the above.

## Commits

This is a private project: commits are made with the maintainer's personal git identity (the
one git uses here by default, not the work one), and they need not be signed. Don't change
the author, and don't put the address in a file.
