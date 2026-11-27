# branchbro
Branch Bro - Genealogy Software in Kotlin Multiplatform

## Modules

- `importer`: standalone GEDCOM importer, pure Kotlin without dependencies
  (Kotlin Multiplatform, `commonMain` only; currently built for the JVM).
  It reads a GEDCOM file into in-memory tables and produces the SQLite schema
  and parameterized insert statements (`SqlExport`), so any SQLite binding can
  write the result (JDBC, Cloudflare D1, the app).
  Ported from `ga_import.pas` of the Delphi version; the schema (`Schema.kt`)
  is the old MS Access schema, reconstructed from what the importer writes.
- `cli`: command-line tool writing the import to a new `.sqlite` file.

## Usage

```
./gradlew :cli:installDist
cli/build/install/gedcom-import/bin/gedcom-import data/sample/555SAMPLE.GED sample.sqlite
```

Options: `--mark <tag>` (stored in `mark_tag`, default the file name),
`--refn-type <type>`, `--force`, `--quiet`.

Run the tests with `./gradlew build`.
