package aitona.cli

import aitona.gedcom.GedcomImporter
import aitona.gedcom.ImportOptions
import aitona.gedcom.Schema
import java.io.File
import kotlin.system.exitProcess

private const val USAGE = """Usage: gedcom-import [options] <input.ged> <output.sqlite>

Imports a GEDCOM file into a new SQLite database.

Options:
  --mark <tag>       mark_tag stored in every record (default: input file name without extension)
  --refn-type <type> default TYPE for REFN without TYPE (default: empty)
  --force            overwrite the output file if it exists
  --quiet            do not print warnings
"""

fun main(args: Array<String>) {
    var mark: String? = null
    var refnType = ""
    var force = false
    var quiet = false
    val files = mutableListOf<String>()

    var i = 0
    while (i < args.size) {
        when (val arg = args[i]) {
            "--mark" -> mark = args.getOrNull(++i) ?: fail("--mark needs a value")
            "--refn-type" -> refnType = args.getOrNull(++i) ?: fail("--refn-type needs a value")
            "--force" -> force = true
            "--quiet" -> quiet = true
            "-h", "--help" -> {
                print(USAGE)
                return
            }
            else -> if (arg.startsWith("-")) fail("Unknown option $arg") else files.add(arg)
        }
        i++
    }
    if (files.size != 2) fail("Expected an input and an output file")

    val input = File(files[0])
    val output = File(files[1])
    if (!input.isFile) fail("Cannot read $input")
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
            "${db.count(Schema.EVEN)} events, ${db.count(Schema.SOUR)} sources, ${db.count(Schema.NOTE)} notes " +
            "into $output (${result.messages.size} messages)",
    )
}

private fun fail(message: String): Nothing {
    System.err.println(message)
    System.err.print(USAGE)
    exitProcess(2)
}
