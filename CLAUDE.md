# Aitona

## Only English terminology

This is open source and must be understandable for non-Dutch speakers. Use English terms in
code, comments, tests, docs and examples: for example `PedigreeChart` instead of
`Kwartierstaat`. Only the Dutch translations (`values-nl`, `texts/nl.json`) are in Dutch.

## No personal information in git

This repository must never contain personal information: not in code, comments, tests, docs,
or committed samples. The family's real data stays in the gitignored `data/family/` folder and
in the databases. Never copy anything from there into a committed file.

- Use made-up English names in tests, examples and comments (John Johnson, Mary Smith, Peter,
  Ken Fisher, …). Never use a name, place, date or note from the family tree, not even only a
  surname.
- Use `example.com` addresses for emails in tests and examples.
- The only committed genealogical data is the public Bach sample in `data/sample/`.
- No secrets: tokens, keys and passwords live in the gitignored `service/.env`,
  `secret.properties` and `wrangler.toml` files. Only the `*.example` files are committed,
  with empty values or `<placeholders>`.
- No real Cloudflare addresses (workers.dev names, deployed URLs, D1 database ids): use
  placeholders such as `https://<service-address>`.

Before every commit, check the diff for any of the above.
