package org.barend.aitona.cli

import org.barend.aitona.importer.ExportOptions
import org.barend.aitona.importer.GedcomExporter
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.gedcomDate
import org.barend.aitona.importer.ImportOptions
import org.barend.aitona.importer.Schema
import org.barend.aitona.importer.SqlExport
import java.io.File
import java.time.LocalDate
import kotlin.system.exitProcess

private const val USAGE = """Usage: gedcom-cli [options] <input.ged> <output.sqlite>
       gedcom-cli --add [options] <additions.ged> <database.sqlite>
       gedcom-cli --export [--force] <database.sqlite> <output.ged>
       gedcom-cli --upload-media <service-url> [--media-dir <directory>] <input.ged>
       gedcom-cli --migrations <directory>
       gedcom-cli --check <database.sqlite>

Imports a GEDCOM file into a new SQLite database; adds the records of an additions file to an
existing database (its XREFs, such as @I144@, refer to the records there; new records get new
ids; nothing is changed or deleted, and a file is added only once); exports a database as a
GEDCOM 5.5.1 file (UTF-8), as the service's GET /export does; uploads the media files (OBJE) of a GEDCOM
file to the service (only new or changed ones, the token in $TOKEN_VARIABLE);
or writes the database schema as D1 migrations (service/migrations); or checks a database for
links to missing rows and for rows that nothing refers to (exit code 1 when it finds any).

Options:
  --mark <tag>       mark_tag stored in every record (default: input file name without extension)
  --refn-type <type> default TYPE for REFN without TYPE (default: empty)
  --force            overwrite the output file if it exists
  --verbose          write id translations
  --quiet            do not print warnings
  --media-dir <dir>  where to look for media files too: by their path, or by their name only
"""

fun main(args: Array<String>) {
    var mark: String? = null
    var refnType = ""
    var force = false
    var add = false
    var export = false
    var quiet = false
    var verbose = false
    var migrations: String? = null
    var uploadUrl: String? = null
    var mediaDir: String? = null
    var check: String? = null
    val files = mutableListOf<String>()

    var i = 0
    while (i < args.size) {
        when (val arg = args[i]) {
            "--mark" -> mark = args.getOrNull(++i) ?: fail("--mark needs a value")
            "--refn-type" -> refnType = args.getOrNull(++i) ?: fail("--refn-type needs a value")
            "--migrations" -> migrations = args.getOrNull(++i) ?: fail("--migrations needs a directory")
            "--upload-media" -> uploadUrl = args.getOrNull(++i) ?: fail("--upload-media needs the service URL")
            "--media-dir" -> mediaDir = args.getOrNull(++i) ?: fail("--media-dir needs a directory")
            "--check" -> check = args.getOrNull(++i) ?: fail("--check needs a database")
            "--force" -> force = true
            "--add" -> add = true
            "--export" -> export = true
            "--quiet" -> quiet = true
            "--verbose" -> verbose = true
            "-h", "--help" -> {
                print(USAGE)
                return
            }
            else -> if (arg.startsWith("-")) fail("Unknown option $arg") else files.add(arg)
        }
        i++
    }
    migrations?.let { directory ->
        for (migration in SqlExport.migrations) {
            val file = File(directory, migration.name)
            file.writeText(SqlExport.migration(migration))
            println("Wrote $file")
        }
        return
    }
    check?.let { database ->
        if (!checkDatabase(File(database))) exitProcess(1)
        return
    }
    uploadUrl?.let { url ->
        if (files.size != 1) fail("Expected one GEDCOM file")
        val token = System.getenv(TOKEN_VARIABLE)?.takeIf { it.isNotBlank() } ?: fail("Set $TOKEN_VARIABLE to an upload token: the Studio's settings, \"Upload media\"")
        val input = File(files[0])
        if (!input.isFile) fail("Cannot read $input")
        val dir = mediaDir?.let { File(it) }?.also { if (!it.isDirectory) fail("Not a directory: $it") }
        val db = GedcomImporter(ImportOptions()).import(input.readBytes()).database
        if (!uploadMedia(db, input, url, token, dir)) exitProcess(1)
        return
    }
    if (files.size != 2) fail("Expected an input and an output file")

    val input = File(files[0])
    val output = File(files[1])
    if (!input.isFile) fail("Cannot read $input")
    if (export) {
        exportDatabase(input, output, force)
        return
    }
    if (add) {
        addToDatabase(input, output, mark ?: input.nameWithoutExtension, refnType, quiet, verbose)
        return
    }
    if (output.exists()) {
        if (!force) fail("$output already exists (use --force to overwrite)")
        output.delete()
    }

    val baseDir = input.absoluteFile.parentFile
    val options = ImportOptions(
        markTag = mark ?: input.nameWithoutExtension,
        defaultReferenceType = refnType,
        loadObject = { path ->
            // Absolute, or relative to the GEDCOM file
            listOf(File(path), File(baseDir, path)).firstOrNull { it.isFile }?.readBytes()
        },
    )

    val result = GedcomImporter(options).import(input.readBytes())
    SqliteWriter.write(result.database, output)

    if (!quiet) result.messages.forEach { System.err.println(it) }
    val db = result.database
    println(
        "Imported ${db.count(Schema.INDI)} individuals, ${db.count(Schema.FAM)} families, " +
            "${db.count(Schema.EVEN)} events, ${db.count(Schema.NAME)} names, ${db.count(Schema.SOUR)} sources, " +
            "${db.count(Schema.NOTE)} notes into $output (${result.messages.size} messages)",
    )
    println("Rows written (records and index entries, as D1 counts them): ${SqlExport.rowsWritten(db)}")
}

/** --check: prints what is wrong with [file]; true when nothing is */
private fun checkDatabase(file: File): Boolean {
    if (!file.isFile) fail("Cannot read $file")
    val found = SqliteWriter.check(file)
    for ((description, count, ids) in found) println("$description: $count (ids $ids${if (count > 10) ", ..." else ""})")
    println(if (found.isEmpty()) "$file: no problems found" else "$file: ${found.size} problems")
    return found.isEmpty()
}

/** --export: [input], a database, as the GEDCOM file [output] */
private fun exportDatabase(input: File, output: File, force: Boolean) {
    if (output.exists() && !force) fail("$output already exists (use --force to overwrite)")
    val rows = SqliteWriter.readForExport(input)
    val today = LocalDate.now()
    val options = ExportOptions(gedcomDate(today.year, today.monthValue, today.dayOfMonth), output.name)
    output.writeText(GedcomExporter({ rows.getValue(it) }, options).export())
    println("Exported ${rows.getValue(Schema.INDI).size} individuals, ${rows.getValue(Schema.FAM).size} families to $output")
}

/** --add: the additions of [input] into the existing database [output] */
private fun addToDatabase(input: File, output: File, mark: String, refnType: String, quiet: Boolean, verbose : Boolean) {
    if (!output.isFile) fail("$output does not exist: --add adds to an existing database")
    val base = SqliteWriter.readBase(output)
    val options = ImportOptions(markTag = mark, defaultReferenceType = refnType, base = base)
    val result = GedcomImporter(options).import(input.readBytes())
    if (!quiet) result.messages.forEach { System.err.println(it) }
    if (result.errors.isNotEmpty()) {
        result.errors.forEach { System.err.println("Error: $it") }
        System.err.println("Nothing added to $output")
        exitProcess(1)
    }
    SqliteWriter.add(result.database, output)
    val db = result.database
    if (verbose) result.newXrefs.forEach { (inFile, stored) -> println("  $inFile -> $stored") }
    println(
        "Added ${db.count(Schema.INDI)} individuals, ${db.count(Schema.FAM)} families, " +
            "${db.count(Schema.EVEN)} events, ${db.count(Schema.NAME)} names, ${db.count(Schema.NOTE)} notes " +
            "to $output as '$mark' (${result.messages.size} messages)",
    )
}

private fun fail(message: String): Nothing {
    System.err.println(message)
    System.err.print(USAGE)
    exitProcess(2)
}
