package org.barend.aitona.importer

import org.barend.aitona.gedcom.GedcomDate
import org.barend.aitona.gedcom.codeToSortDate
import org.barend.aitona.gedcom.dateAgeToSortDate
import org.barend.aitona.gedcom.daysInMonth
import org.barend.aitona.gedcom.gedcomDateToSortDate
import org.barend.aitona.gedcom.parseAge
import org.barend.aitona.gedcom.parseGedcomDate
import org.barend.aitona.importer.Schema as S

internal const val LINE = "Line"

class ImportOptions(
    /** Stored in `mark_tag` of every record, to tell imports apart. */
    val markTag: String = "",
    /** Default `gcType` for REFN records without TYPE. */
    val defaultReferenceType: String = "",
    /**
     * Loads the file of a multimedia object (OBJE.FILE) to store it in
     * gc_OBJE.object_data. Return null if it cannot be loaded. If no loader
     * is given, files are not loaded and nothing is reported.
     */
    val loadObject: ((path: String) -> ByteArray?)? = null,
    /**
     * An additions import: the records are added to this database. An XREF of the database
     * refers to its record: an individual or family record with such an XREF adds its lines (a
     * name, an event, a family member) to it. New records get ids after the highest ones, and
     * XREFs made from them (@I12345@). Nothing is deleted or changed.
     */
    val base: BaseDatabase? = null,
)

class ImportResult(
    val database: ImportedDatabase,
    val counts: GedcomCounts,
    /** Warnings and unsupported tags, for the user. */
    val messages: List<String>,
    /** Why the result must not be written (additions only): an unknown XREF, an import done before */
    val errors: List<String> = emptyList(),
    /** Additions: the XREF in the file of each new individual and family, and the XREF it got */
    val newXrefs: Map<String, String> = emptyMap(),
)

/**
 * Imports a GEDCOM file into an [ImportedDatabase].
 *
 * Ported from TGedcomImporter (ga_import.pas). The structure is kept: one
 * class per GEDCOM structure, each interpreting the lines one level below
 * its start level, and handing sub structures to another class.
 */
class GedcomImporter(private val options: ImportOptions = ImportOptions()) {

    internal val db = ImportedDatabase()
    internal val messages = mutableListOf<String>()
    internal val mark: String get() = options.markTag
    internal val defaultReferenceType: String get() = options.defaultReferenceType
    internal val loadObject get() = options.loadObject

    internal val base: BaseDatabase? = options.base

    private fun ids(table: Table) = base?.let { IdSystem(it.ids(table), it.xrefs(table), numbersFromXrefs = false, sequence = it.sequence(table)) } ?: IdSystem()

    internal val indiIds = ids(S.INDI)
    internal val familyIds = ids(S.FAM)
    internal val sourceIds = ids(S.SOUR)
    internal val objectIds = ids(S.OBJE)

    /** The individuals that got a portrait (_PRIM Y) in this file: only their first one counts */
    internal val portraits = HashSet<Int>()
    internal val noteIds = ids(S.NOTE)
    internal val repositoryIds = ids(S.REPO)

    private fun maxId(table: Table) = base?.maxIds?.get(table) ?: 0

    // Counters for records which have no XREF
    internal var indiFamId = maxId(S.LINK_INDI_FAM)
    internal var citationId = maxId(S.CIT)
    internal var repositoryCitationId = maxId(S.RCIT)
    internal var eventId = maxId(S.EVEN)
    internal var nameId = maxId(S.NAME)
    internal var assoId = maxId(S.ASSO)
    internal var addressId = maxId(S.ADDR)
    internal var referenceId = maxId(S.REFN)
    internal var otherId = maxId(S.OTHER)

    /** Once something refers to individuals, new individuals are looked up by XREF (always for additions) */
    internal var checkIndiIds = base != null

    /** The individual or family being read is one of the base database: its own row isn't changed */
    internal var currentIsExisting = false

    internal val errors = mutableListOf<String>()
    internal val newXrefs = LinkedHashMap<String, String>()

    /** Additions: a new record's XREF, made from its id, so it can't clash with those of a next file */
    internal fun storedXref(code: String, prefix: String, id: Int): String {
        if (base == null || code.isEmpty()) return code
        return "@$prefix$id@".also { if (prefix == "I" || prefix == "F") newXrefs[code] = it }
    }

    /** Birth date of the current individual, to sort events with only an age */
    internal var birthDate = GedcomDate.NONE

    /** Updates of link_INDI_FAM which can only be done when all families are read */
    internal val deferred = mutableListOf<() -> Unit>()

    private val warned = HashSet<String>()

    internal lateinit var lines: List<GedcomLine>

    fun import(bytes: ByteArray): ImportResult = import(TextDecoding.decode(bytes))

    fun import(text: String): ImportResult {
        val read = GedcomReader.read(text)
        messages.addAll(read.messages)
        lines = read.lines
        if (base != null && mark in base.marks) {
            errors.add("'$mark' was imported before: an additions file is imported once (or give another --mark)")
        }
        interpret()
        deferred.forEach { it() }
        if (base != null) checkReferences() else leaveOutUnknownReferences()
        numberLinks()
        return ImportResult(db, read.counts, messages.toList(), errors.toList(), newXrefs.toMap())
    }

    /** The links of notes and citations in the order of the file: seq 1, 2, … per owner */
    private fun numberLinks() {
        for (table in S.orderedLinks) {
            val owner = table.columns[1].name
            val next = mutableMapOf<Any?, Int>()
            for (row in db.rows(table)) {
                val seq = (next[row[owner]] ?: 0) + 1
                next[row[owner]] = seq
                row[COLUMN_SEQ] = seq
            }
        }
    }

    /** Additions: every XREF must be a record of the file or of the database */
    private fun checkReferences() {
        for ((kind, ids) in listOf(
            "individual" to indiIds, "family" to familyIds, "source" to sourceIds,
            "note" to noteIds, "object" to objectIds, "repository" to repositoryIds,
        )) {
            ids.undefinedXrefs().forEach { errors.add("Unknown $kind $it: not in the file, nor in the database") }
        }
    }

    /** A full import: references to records that are not in the file can't be stored, so they go */
    private fun leaveOutUnknownReferences() {
        val unknown = listOf(indiIds, familyIds, sourceIds, noteIds, objectIds, repositoryIds).flatMap { it.undefinedXrefs() }
        val removed = db.removeDangling()
        if (removed > 0 || unknown.isNotEmpty()) messages.add("Not in the file, so left out ($removed references): ${unknown.take(10).joinToString(", ")}" + if (unknown.size > 10) ", …" else "")
    }

    /** A level-0 record of the base database (not an individual or family): skipped, not changed */
    private fun skipExisting(index: Int): Int {
        val line = lines[index]
        messages.add("$LINE ${line.line}: ${line.code} exists already; its record is not changed")
        var i = index
        while (i + 1 < lines.size && lines[i + 1].level > 0) i++
        return i
    }

    private fun interpret() {
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.level == 0) {
                i = when {
                    line.afterCode == "INDI" -> ImportIndividual(this, 0).also { it.insert(line.code) }.run(i)
                    line.afterCode == "FAM" -> {
                        val next = ImportFamily(this, 0).also { it.insert(line.code) }.run(i)
                        // From now on check individuals
                        checkIndiIds = true
                        next
                    }
                    line.afterCode == "SOUR" && sourceIds.isExisting(line.code) -> skipExisting(i)
                    line.afterCode == "OBJE" && objectIds.isExisting(line.code) -> skipExisting(i)
                    line.afterCode == "REPO" && repositoryIds.isExisting(line.code) -> skipExisting(i)
                    line.afterCode == "SOUR" -> ImportSource(this, 0).also { it.insert(line.code) }.run(i)
                    line.afterCode == "OBJE" -> ImportObject(this, 0).also { it.insert(line.code, null, -1) }.run(i)
                    line.afterCode == "REPO" -> ImportRepository(this, 0).also { it.insert(line.code) }.run(i)
                    // Additions keep the header of the database
                    line.code == "HEAD" && base != null -> skipLower(i)
                    line.code == "HEAD" -> ImportHead(this, 0).run(i)
                    line.code == "TRLR" -> i
                    line.code.contains('@') && line.afterCode.startsWith("NOTE") && noteIds.isExisting(line.code) ->
                        skipExisting(i)
                    line.code.contains('@') && line.afterCode.startsWith("NOTE") -> interpretNote(line, i)
                    else -> notSupported(i) // SUBM, SUBN, _USER, ...
                }
            }
            i++
        }
    }

    private fun skipLower(index: Int): Int {
        var i = index
        while (i + 1 < lines.size && lines[i + 1].level > lines[index].level) i++
        return i
    }

    /**
     * A note record (level 0) at [index], with its sources, references, change and _USE, as under
     * a pointer to it. Returns the index of its last line.
     */
    private fun interpretNote(line: GedcomLine, index: Int): Int {
        val id = noteIds.getId(line.code)
        noteIds.define(line.code)
        insertNote(id, line.afterCode.substring(4).trim())
        db.current(S.NOTE)["xref_id"] = storedXref(line.code, "N", id)
        return ImportInlineNote(this, 0).also { it.record(id) }.run(index)
    }

    /** _USE of a note, set once all notes are read */
    internal fun setNoteUseIn(id: Int, value: String?) {
        deferred += { db.rows(S.NOTE).firstOrNull { it["id"] == id }?.set(COLUMN_USE_IN, value) }
    }

    internal fun insertNote(id: Int, text: String) {
        var note = text
        var noteType = ""
        // Legacy family tree: notes as "(Research):bla bla" -> notetype "Research"
        if (note.startsWith("(")) {
            val p = note.indexOf("):")
            if (p > 0) {
                noteType = note.substring(1, p)
                note = note.substring(p + 2)
            }
        }
        db.append(S.NOTE).apply {
            this["id"] = id
            this["gcNote"] = note
            this[COLUMN_MARK_TAG] = mark
            this["notetype"] = noteType
        }
    }

    internal fun warning(line: GedcomLine, topic: String) {
        messages.add("$LINE ${line.line}: $topic '${line.afterCode}' not interpreted")
    }

    /**
     * Stores an unsupported line in not_supported (unless it is a user
     * defined tag starting with _), reports it once per tag and level,
     * and skips its sub lines. Returns the index of the last skipped line.
     */
    internal fun notSupported(index: Int): Int {
        val line = lines[index]
        if (line.code.isNotEmpty() && !line.code.startsWith("_")) {
            db.append(S.NOT_SUPPORTED).apply {
                this["line"] = line.line
                this["gcLevel"] = line.level
                this["code"] = line.code
                this["contents"] = line.afterCode
                this[COLUMN_MARK_TAG] = mark
            }
            if (warned.add("${line.code}.${line.level}")) {
                messages.add("$LINE ${line.line}, not supported: ${line.level} ${line.code} ${line.afterCode}")
            }
        }
        var i = index
        while (i + 1 < lines.size && lines[i + 1].level > line.level) i++
        return i
    }
}

private val EVENT_CODES = setOf(
    "ADOP", "ANUL", "BAPL", "BAPM", "BARM", "BASM", "BIRT", "BLES", "BURI", "CAST",
    "CENS", "CHR", "CHRA", "CONF", "CONL", "CREM", "DEAT", "DIV", "DIVF", "DSCR",
    "EDUC", "EMIG", "ENDL", "ENGA", "EVEN", "FACT", "FCOM", "GRAD", "IDNO", "IMMI",
    "MARB", "MARC", "MARL", "MARR", "MARS", "NATI", "NATU", "NCHI", "NMR", "OCCU",
    "ORDN", "PROB", "PROP", "RELI", "RESI", "RETI", "SLGC", "SLGS", "SSN", "TITL", "WILL",
)

/** Events and attributes (ga_code.pas) */
fun isEvent(code: String) = code in EVENT_CODES

private fun isOther(code: String) =
    code == "PHON" || code == "FAX" || code == "EMAIL" || code == "_EMAIL" || code == "WWW" || code == "_URL"

/** Name of the column in a link table that refers to the "owner", e.g. indi_id in link_INDI_EVEN */
private fun ownerColumn(linkTable: Table): String = linkTable.columns[1].name

/**
 * Base for all structure importers (TBaseImport).
 *
 * [run] processes the lines below [startLevel]. Lines exactly one level
 * deeper go to [interpretLine]; deeper lines too if [acceptAllLowerLevels],
 * or if two levels deeper with a tag in [acceptNext1]/[acceptNext2]
 * (used for e.g. DATE / TIME). Anything else is "not supported".
 */
internal abstract class BaseImport(protected val imp: GedcomImporter, protected val startLevel: Int) {
    protected val db get() = imp.db
    protected val lines get() = imp.lines

    protected var currentId: Int = -1

    /** Index of the line being interpreted; sub importers advance it. */
    protected var index: Int = 0

    protected var acceptAllLowerLevels = false
    protected var acceptNext1 = ""
    protected var acceptNext2 = ""

    protected abstract fun interpretLine(line: GedcomLine)

    /** Processes the sub lines of the line at [start]; returns the index of the last processed line. */
    fun run(start: Int): Int {
        var i = start + 1
        while (i < lines.size) {
            val line = lines[i]
            if (line.level <= startLevel) return i - 1

            val acceptedTwoDeeper = line.level == startLevel + 2 &&
                ((acceptNext1.isNotEmpty() && line.code == acceptNext1) ||
                    (acceptNext2.isNotEmpty() && line.code == acceptNext2))
            if (line.level == startLevel + 1 || acceptAllLowerLevels || acceptedTwoDeeper) {
                acceptNext1 = ""
                index = i
                try {
                    interpretLine(line)
                } catch (e: Exception) {
                    imp.messages.add("$LINE ${line.line}, Exception in: ${line.level} ${line.code} ${e.message}")
                }
                i = index
            } else {
                i = imp.notSupported(i)
            }
            i++
        }
        return i
    }

    protected fun <T : BaseImport> sub(importer: T, block: T.() -> Unit = {}): T {
        importer.block()
        index = importer.run(index)
        return importer
    }

    /** CHAN, or else not supported */
    protected fun interpretRest(line: GedcomLine, table: Table) {
        if (line.code == "CHAN" && isExistingRow(table)) {
            index = skipOfExisting(index)
        } else if (line.code == "CHAN") {
            sub(ImportChange(imp, startLevel + 1, table)).store()
        } else {
            index = imp.notSupported(index)
        }
    }

    protected fun interpretNoteLink(note: String, linkTable: Table, relatedId: Int?): Int {
        val importer = ImportInlineNote(imp, startLevel + 1)
        val id = importer.insert(note, linkTable, relatedId)
        index = importer.run(index)
        return id
    }

    protected fun interpretReference(refn: String, linkTable: Table, relatedId: Int) {
        sub(ImportReference(imp, startLevel + 1)) { insert(refn, linkTable, relatedId) }
    }

    protected fun interpretCitation(code: String, linkTable: Table, relatedId: Int) {
        sub(ImportCitation(imp, startLevel + 1)) { insert(code, linkTable, relatedId) }
    }

    protected fun interpretAddress(addr: String, linkTable: Table, relatedId: Int) {
        sub(ImportAddress(imp, startLevel + 1)) { insert(addr, linkTable, relatedId) }
    }

    protected fun interpretObject(code: String, linkTable: Table, relatedId: Int) {
        sub(ImportObject(imp, startLevel + 1)) { insert(code, linkTable, relatedId) }
    }

    /** PHON, EMAIL, FAX, WWW */
    protected fun interpretOther(code: String, value: String, linkTable: Table, relatedId: Int) {
        val id = ++imp.otherId
        db.append(S.OTHER).apply {
            this["id"] = id
            this["code"] = code
            this["contents"] = value
            this[COLUMN_MARK_TAG] = imp.mark
        }
        db.append(linkTable).apply {
            this["other_id"] = id
            this[ownerColumn(linkTable)] = relatedId
            this[COLUMN_MARK_TAG] = imp.mark
        }
    }

    /** Adds a row to a link table */
    protected fun link(linkTable: Table, relatedId: Int?, column: String, id: Int): Row =
        db.append(linkTable).apply {
            this[COLUMN_MARK_TAG] = imp.mark
            this[ownerColumn(linkTable)] = relatedId
            this[column] = id
        }

    protected fun setField(table: Table, line: GedcomLine) {
        if (isExistingRow(table)) {
            index = skipOfExisting(index)
            return
        }
        db.current(table)["gc" + line.code] = line.afterCode
    }

    /** _USE: where the current record of [table] is used, or not ("fan, -family") */
    protected fun setUseIn(table: Table, line: GedcomLine) {
        if (isExistingRow(table)) {
            index = skipOfExisting(index)
            return
        }
        db.current(table)[COLUMN_USE_IN] = useInValue(line)
    }

    /** _WRONG Y: the current name or event is known to be wrong */
    protected fun setWrong(table: Table, line: GedcomLine) {
        if (line.afterCode.trim().uppercase() == "Y") db.current(table)[COLUMN_IS_WRONG] = 1
    }

    /** Additions: the row of an individual or family of the database, which isn't changed */
    private fun isExistingRow(table: Table) = imp.currentIsExisting && (table == S.INDI || table == S.FAM)

    private fun skipOfExisting(i: Int): Int {
        val line = lines[i]
        imp.messages.add("$LINE ${line.line}: ${line.code} of an existing record is not changed")
        var last = i
        while (last + 1 < lines.size && lines[last + 1].level > line.level) last++
        return last
    }
}

/** CHAN: change date (and time) of the current record of [table] */
internal class ImportChange(imp: GedcomImporter, startLevel: Int, private val table: Table) :
    BaseImport(imp, startLevel) {
    private var date = GedcomDate.NONE
    private var time = ""

    override fun interpretLine(line: GedcomLine) {
        if (line.code == "DATE") {
            date = parseGedcomDate(line.afterCode)
            if (!date.date.hasDate) imp.warning(line, "Date")
            acceptNext1 = "TIME"
        } else if (line.code == "TIME") {
            time = line.afterCode.trim()
        }
    }

    fun store() {
        val d = date.date
        if (!d.hasDate) return
        if (d.month !in 1..12 || d.day < 1 || d.day > daysInMonth(d.month, d.year) || d.year < 1) {
            imp.messages.add("invalid date: ${d.day}-${d.month}-${d.year}")
            return
        }
        var value = "${d.year.toString().padStart(4, '0')}-${d.month.toString().padStart(2, '0')}-" +
            d.day.toString().padStart(2, '0')
        if (time.isNotEmpty()) {
            // hh:mm:ss.fs
            val parts = time.split(':')
            val h = parts.getOrNull(0)?.toIntOrNull() ?: 0
            val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val seconds = parts.getOrNull(2)?.toDoubleOrNull() ?: 0.0
            val s = seconds.toInt()
            val ms = ((seconds - s) * 1000).let { kotlin.math.round(it).toInt() }
            if (h !in 0..23 || m !in 0..59 || s !in 0..59) {
                imp.messages.add("invalid time: $time")
                return
            }
            value += " " + h.toString().padStart(2, '0') + ":" + m.toString().padStart(2, '0') + ":" +
                s.toString().padStart(2, '0') + if (ms > 0) "." + ms.toString().padStart(3, '0') else ""
        }
        db.current(table)[COLUMN_CHAN] = value
    }
}

/** HUSB / WIFE within a family event, with the AGE of the partner */
internal class ImportAge(imp: GedcomImporter, startLevel: Int, private val which: String) :
    BaseImport(imp, startLevel) {
    override fun interpretLine(line: GedcomLine) {
        if (line.code == "AGE") {
            if (parseAge(line.afterCode) == null) imp.warning(line, "Age")
            db.current(S.EVEN)[which + "_AGE"] = line.afterCode
        } else {
            interpretRest(line, S.EVEN)
        }
    }
}

/** FAMS: spouse to family link (the family itself defines the relation) */
internal class ImportFamilyLink(
    imp: GedcomImporter, startLevel: Int, private val indiId: Int, private val famId: Int,
) : BaseImport(imp, startLevel) {
    override fun interpretLine(line: GedcomLine) {
        if (line.code == "NOTE") {
            val noteId = interpretNoteLink(line.afterCode, S.LINK_INDIFAM_NOTE, famId)
            deferIndiFamNote(imp, noteId, famId, indiId)
        } else {
            interpretRest(line, S.INDI)
        }
    }
}

/** Sets link_INDIFAM_NOTE.indifam_id when the family link exists */
private fun deferIndiFamNote(imp: GedcomImporter, noteId: Int, famId: Int, indiId: Int) {
    imp.deferred.add {
        val linkId = imp.db.rows(S.LINK_INDI_FAM)
            .firstOrNull { it.int("fam_id") == famId && it.int("indi_id") == indiId }
            ?.int("id")
        imp.db.rows(S.LINK_INDIFAM_NOTE)
            .filter { it.int("note_id") == noteId }
            .forEach { it["indifam_id"] = linkId }
    }
}

/** FAMC: child to family link */
internal class ImportChildLink(
    imp: GedcomImporter, startLevel: Int, private val indiId: Int, private val famId: Int,
) : BaseImport(imp, startLevel) {
    override fun interpretLine(line: GedcomLine) {
        if (line.code == "PEDI" || line.code == "STAT") {
            // The family is not read yet, so update its link afterwards
            val column = "gc" + line.code
            val value = line.afterCode
            imp.deferred.add {
                imp.db.rows(S.LINK_INDI_FAM)
                    .filter { it.int("indi_id") == indiId && it.int("fam_id") == famId }
                    .forEach { row ->
                        row[column] = value
                        if (line.code == "PEDI" && !value.trim().equals("birth", ignoreCase = true)) {
                            row["roletype"] = S.ROLE_ADOPTED_CHILD
                        }
                    }
            }
        } else if (line.code == "NOTE") {
            val noteId = interpretNoteLink(line.afterCode, S.LINK_INDIFAM_NOTE, null)
            deferIndiFamNote(imp, noteId, famId, indiId)
        } else {
            interpretRest(line, S.INDI)
        }
    }
}

/** MAP with LATI and LONG, stored in the current record of [table] */
internal class ImportMap(imp: GedcomImporter, startLevel: Int, private val table: Table) :
    BaseImport(imp, startLevel) {
    override fun interpretLine(line: GedcomLine) {
        if ((line.code == "LATI" || line.code == "LONG") && line.afterCode.length > 1) {
            val type = if (line.code == "LATI") CoordinateType.LATITUDE else CoordinateType.LONGITUDE
            val value = parseCoordinate(line.afterCode, type)
            if (value != null) db.current(table)["gc" + line.code] = value
            else imp.warning(line, "Coordinate")
        } else {
            interpretRest(line, table)
        }
    }
}

/** DATA of a source record: the events recorded in the source */
internal class ImportEventsRecorded(imp: GedcomImporter, startLevel: Int, private val sourceId: Int) :
    BaseImport(imp, startLevel) {
    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "EVEN" -> {
                db.append(S.EVEN_REC).apply {
                    this["sour_id"] = sourceId
                    this["gcEVEN"] = line.afterCode
                    this[COLUMN_MARK_TAG] = imp.mark
                }
                acceptAllLowerLevels = true
            }
            "DATE", "PLAC" -> setField(S.EVEN_REC, line)
            "AGNC" -> setField(S.SOUR, line)
            "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_SOUR_NOTE, sourceId)
            else -> imp.warning(line, "Events recorded")
        }
    }
}

/** PLAC structure of an event */
internal class ImportPlace(imp: GedcomImporter, startLevel: Int, private val eventId: Int) :
    BaseImport(imp, startLevel) {
    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "MAP" -> sub(ImportMap(imp, startLevel + 1, S.EVEN))
            "FORM" -> setField(S.EVEN, line)
            "NOTE" -> {
                interpretNoteLink(line.afterCode, S.LINK_EVEN_NOTE, eventId)
                db.current(S.LINK_EVEN_NOTE)["code"] = "PLAC"
            }
            "SOUR" -> {
                interpretCitation(line.afterCode, S.LINK_EVEN_CIT, eventId)
                db.current(S.LINK_EVEN_CIT)["code"] = "PLAC"
            }
            else -> interpretRest(line, S.EVEN)
        }
    }
}

/** Individual and family events and attributes */
internal class ImportEvent(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {

    fun insert(code: String, attribute: String, linkTable: Table, relatedId: Int): Int {
        currentId = ++imp.eventId
        db.append(S.EVEN).apply {
            this["id"] = currentId
            this["code"] = code
            this["attribute"] = attribute
            this[COLUMN_MARK_TAG] = imp.mark
            this["sort_date"] = codeToSortDate(code)
        }
        link(linkTable, relatedId, "even_id", currentId)
        return currentId
    }

    override fun interpretLine(line: GedcomLine) {
        val event = db.current(S.EVEN)
        when {
            // Legacy family tree: date can be "CHILD", which is an age
            line.code == "DATE" && line.afterCode.trim().uppercase() == "CHILD" ->
                interpretLine(line.copy(code = "AGE"))

            line.code == "DATE" -> {
                event["gcDate"] = line.afterCode.trim()
                val date = parseGedcomDate(line.afterCode)
                if (date.date.hasDate) {
                    val (sortDate, sortDate2) = gedcomDateToSortDate(date)
                    event["sort_date"] = sortDate
                    event["sort_date2"] = sortDate2
                    // Birth date, to sort events having only an age
                    if (event.string("code") == "BIRT") imp.birthDate = date
                } else {
                    imp.warning(line, "Date")
                }
            }

            line.code == "AGE" -> {
                if (parseAge(line.afterCode) == null) imp.warning(line, "Age")
                event["gcAge"] = line.afterCode
                event["sort_date"] = dateAgeToSortDate(
                    event.string("code"), event.string("gcDate"), event.string("gcAge"), false, imp.birthDate,
                )
            }

            line.code == "PLAC" -> {
                setField(S.EVEN, line)
                sub(ImportPlace(imp, startLevel + 1, currentId))
            }

            line.code == "TYPE" -> {
                // Only useful if it is not the same as the code
                if (line.afterCode != event.string("code")) setField(S.EVEN, line)
            }

            line.code in setOf("CAUS", "AGNC", "STAT", "RESN", "TEMP") -> setField(S.EVEN, line)

            line.code == "HUSB" || line.code == "WIFE" -> sub(ImportAge(imp, startLevel + 1, line.code))

            line.code == "FAMC" -> {
                event["FAMC_FAM_ID"] = imp.familyIds.getId(line.afterCode)
                acceptNext1 = "ADOP"
            }

            line.code == "ADOP" -> setField(S.EVEN, line)
            line.code == "_USE" -> setUseIn(S.EVEN, line)
            line.code == "_WRONG" -> setWrong(S.EVEN, line)
            line.code == "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_EVEN_NOTE, currentId)
            line.code == "SOUR" -> interpretCitation(line.afterCode, S.LINK_EVEN_CIT, currentId)
            line.code == "OBJE" -> interpretObject(line.afterCode, S.LINK_EVEN_OBJE, currentId)
            line.code == "ADDR" -> interpretAddress(line.afterCode, S.LINK_EVEN_ADDR, currentId)
            isOther(line.code) -> interpretOther(line.code, line.afterCode, S.LINK_EVEN_OTHER, currentId)
            else -> interpretRest(line, S.EVEN)
        }
    }
}

/** NOTE: a reference to a note record, or an inline note */
internal class ImportInlineNote(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {

    fun insert(note: String, linkTable: Table, relatedId: Int?): Int {
        if (note.startsWith("@")) {
            currentId = imp.noteIds.getId(note)
        } else {
            currentId = imp.noteIds.newId()
            imp.insertNote(currentId, note)
        }
        link(linkTable, relatedId, "note_id", currentId)
        return currentId
    }

    /** The sub lines of the note record [id] */
    fun record(id: Int) {
        currentId = id
    }

    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "SOUR" -> interpretCitation(line.afterCode, S.LINK_NOTE_CIT, currentId)
            "REFN" -> interpretReference(line.afterCode, S.LINK_NOTE_REFN, currentId)
            // Also under a pointer to a note record, which may come later in the file
            "_USE" -> imp.setNoteUseIn(currentId, useInValue(line))
            else -> interpretRest(line, S.NOTE)
        }
    }
}

/** DATA within a source citation */
internal class ImportSourceData(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {
    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "TEXT" -> db.current(S.CIT).appendLine("gcTEXT", line.afterCode)
            "DATE" -> {
                if (!parseGedcomDate(line.afterCode).date.hasDate) imp.warning(line, "Date")
                db.current(S.CIT)["gcDate"] = line.afterCode
            }
        }
    }
}

/** SOUR: source citation, with a pointer to a source record or with an inline source */
internal class ImportCitation(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {

    fun insert(code: String, linkTable: Table, relatedId: Int) {
        val sourceId: Int
        if (code.startsWith("@")) {
            sourceId = imp.sourceIds.getId(code)
        } else {
            // Inline source: create a source record with the description as title (as advised by GEDCOM)
            sourceId = imp.sourceIds.newId()
            db.append(S.SOUR).apply {
                this["id"] = sourceId
                this[COLUMN_MARK_TAG] = imp.mark
                this["gcTITL"] = code
            }
        }
        currentId = ++imp.citationId
        db.append(S.CIT).apply {
            this["id"] = currentId
            this["sour_id"] = sourceId
            this[COLUMN_MARK_TAG] = imp.mark
        }
        link(linkTable, relatedId, "cit_id", currentId)
    }

    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "PAGE", "QUAY" -> setField(S.CIT, line)
            // More than one TEXT is appended in the same field
            "TEXT" -> db.current(S.CIT).appendLine("gcTEXT", line.afterCode)
            "EVEN" -> {
                setField(S.CIT, line)
                acceptNext1 = "ROLE"
            }
            "ROLE" -> {
                // Remove brackets, if any (for non-GEDCOM roles, permitted by GEDCOM)
                var s = line.afterCode.trim()
                if (s.length >= 2 && s.startsWith("(") && s.endsWith(")")) s = s.substring(1, s.length - 1)
                db.current(S.CIT)["gcROLE"] = s
            }
            "DATA" -> sub(ImportSourceData(imp, startLevel + 1))
            "OBJE" -> interpretObject(line.afterCode, S.LINK_CIT_OBJE, currentId)
            "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_CIT_NOTE, currentId)
            else -> interpretRest(line, S.CIT)
        }
    }
}

/**
 * REPO within a source record. Every CALN gets its own gc_RCIT record
 * (duplicating the source/repository pair), notes go to the current one.
 */
internal class ImportRepositoryCitation(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {
    private var sourceId = 0
    private var repoId = 0
    private var calnFilled = false

    fun insert(sourceId: Int, repoId: Int) {
        this.sourceId = sourceId
        this.repoId = repoId
        calnFilled = false
        currentId = ++imp.repositoryCitationId
        db.append(S.RCIT).apply {
            this["id"] = currentId
            this["sour_id"] = sourceId
            this["repo_id"] = repoId
            this[COLUMN_MARK_TAG] = imp.mark
        }
    }

    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "CALN" -> {
                if (calnFilled) insert(sourceId, repoId)
                setField(S.RCIT, line)
                acceptNext1 = "MEDI"
                calnFilled = true
            }
            "MEDI" -> setField(S.RCIT, line)
            "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_RCIT_NOTE, currentId)
            else -> interpretRest(line, S.RCIT)
        }
    }
}

/** REFN with optional TYPE */
internal class ImportReference(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {
    fun insert(refn: String, linkTable: Table, relatedId: Int) {
        currentId = ++imp.referenceId
        db.append(S.REFN).apply {
            this["id"] = currentId
            this["gcRefn"] = refn
            this["gcType"] = imp.defaultReferenceType
            this[COLUMN_MARK_TAG] = imp.mark
        }
        link(linkTable, relatedId, "refn_id", currentId)
    }

    override fun interpretLine(line: GedcomLine) {
        if (line.code == "TYPE") db.current(S.REFN)["gcType"] = line.afterCode
        else interpretRest(line, S.REFN)
    }
}

/**
 * ADDR structure. MAP is accepted too (not GEDCOM, but used by Legacy).
 * A NOTE (not GEDCOM either) is attached to the event of the address.
 */
internal class ImportAddress(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {
    private var eventId = 0

    fun insert(addr: String, linkTable: Table?, relatedId: Int) {
        currentId = ++imp.addressId
        db.append(S.ADDR).apply {
            this[COLUMN_MARK_TAG] = imp.mark
            this["id"] = currentId
            this["gcAddr"] = addr
        }
        if (linkTable != null) {
            link(linkTable, relatedId, "addr_id", currentId)
            if (linkTable === S.LINK_EVEN_ADDR) eventId = relatedId
        }
    }

    override fun interpretLine(line: GedcomLine) {
        when {
            line.code in setOf("ADR1", "ADR2", "ADR3", "POST", "STAE", "CITY", "CTRY") -> setField(S.ADDR, line)
            line.code == "MAP" -> sub(ImportMap(imp, startLevel + 1, S.ADDR))
            line.code == "NOTE" && eventId > 0 -> {
                interpretNoteLink(line.afterCode, S.LINK_EVEN_NOTE, eventId)
                db.current(S.LINK_EVEN_NOTE)["code"] = "ADDR"
            }
            else -> interpretRest(line, S.ADDR)
        }
    }
}

/** OBJE: multimedia record, multimedia link (pointer), or inline multimedia */
internal class ImportObject(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {

    /** [linkTable] null: a multimedia record (level 0) */
    fun insert(code: String, linkTable: Table?, relatedId: Int) {
        val objectId = if (code.isNotEmpty()) imp.objectIds.getId(code) else imp.objectIds.newId()
        currentId = objectId
        if (linkTable == null || code.isEmpty()) {
            imp.objectIds.define(code)
            db.append(S.OBJE).apply {
                this["id"] = objectId
                this[COLUMN_MARK_TAG] = imp.mark
                this["xref_id"] = imp.storedXref(code, "O", objectId)
            }
        }
        if (linkTable != null) {
            val row = link(linkTable, relatedId, "obje_id", objectId)
            if (linkTable === S.LINK_INDI_OBJE) individualLink = row
        }
    }

    /** The link of an individual to this object, for _PRIM and _CROP; null for other links */
    private var individualLink: Row? = null

    /** _PRIM Y: the individual's portrait, the first one of the file when there are more */
    private fun portrait(link: Row, line: GedcomLine) {
        val individual = link.int("indi_id") ?: return
        if (line.afterCode.trim().uppercase().startsWith("Y") && imp.portraits.add(individual)) link["is_portrait"] = 1
    }

    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "FORM" -> {
                setField(S.OBJE, line)
                acceptNext1 = "MEDI"
            }
            "MEDI", "TITL", "RIN" -> setField(S.OBJE, line)
            "_DATE" -> { // not standard GEDCOM, but Legacy Family Tree writes it for the date of an image
                if (!parseGedcomDate(line.afterCode).date.hasDate) imp.warning(line, "Date")
                db.current(S.OBJE)["gcDate"] = line.afterCode
            }
            "FILE" -> {
                setField(S.OBJE, line)
                imp.loadObject?.let { load ->
                    val data = load(line.afterCode)
                    if (data != null) db.current(S.OBJE)["object_data"] = data
                    else imp.messages.add(
                        "$LINE ${line.line}, Cannot load object: ${line.level} ${line.code} ${line.afterCode}",
                    )
                }
                acceptNext1 = "FORM" // FORM, MEDI at the level below (GEDCOM 5.5.1)
            }
            "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_OBJE_NOTE, currentId)
            "SOUR" -> interpretCitation(line.afterCode, S.LINK_OBJE_CIT, currentId)
            "REFN" -> interpretReference(line.afterCode, S.LINK_OBJE_REFN, currentId)
            "_PRIM" -> individualLink?.let { portrait(it, line) } ?: run { index = imp.notSupported(index) }
            "_CROP" -> individualLink?.let { sub(ImportCrop(imp, startLevel + 1, it)) } ?: run { index = imp.notSupported(index) }
            else -> interpretRest(line, S.OBJE)
        }
    }
}

/**
 * _CROP of an individual's link to an object: LEFT, TOP, WIDTH and HEIGHT in percent of the image
 * (as GEDCOM 7's CROP, but in percent: the pixels are not known), stored relative (0..1). Only a
 * complete crop within the image is kept.
 */
internal class ImportCrop(imp: GedcomImporter, startLevel: Int, private val link: Row) : BaseImport(imp, startLevel) {
    private val values = HashMap<String, Double>()

    override fun interpretLine(line: GedcomLine) {
        val value = line.afterCode.trim().toDoubleOrNull()
        if (line.code in CROP_CODES && value != null && value in 0.0..100.0) values[line.code] = value / 100
        else imp.warning(line, "Crop")
        if (values.size == CROP_CODES.size) {
            val (x, y, w, h) = CROP_CODES.map { values.getValue(it) }
            if (w > 0 && h > 0 && x + w <= 1.0001 && y + h <= 1.0001) {
                link["crop_x"] = x
                link["crop_y"] = y
                link["crop_w"] = w
                link["crop_h"] = h
            }
        }
    }

    private companion object {
        val CROP_CODES = listOf("LEFT", "TOP", "WIDTH", "HEIGHT")
    }
}

/** NAME (and variants) of an individual */
internal class ImportName(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {

    fun insert(code: String, value: String, indiId: Int, seq: Int) {
        currentId = ++imp.nameId
        db.append(S.NAME).apply {
            this[COLUMN_MARK_TAG] = imp.mark
            this["id"] = currentId
            this["indi_id"] = indiId
            this["code"] = code
            this["gcName"] = value
            this["seq"] = seq
            splitName(value)?.let { (given, surname) ->
                this["gcGIVN"] = given
                this["gcSURN"] = surname
            }
            this["searchname"] = withoutSlash(value).trim()
        }
    }

    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "SOUR" -> interpretCitation(line.afterCode, S.LINK_NAME_CIT, currentId)
            "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_NAME_NOTE, currentId)
            "NPFX", "NSFX", "NICK", "SPFX", "GIVN", "SURN", "TYPE" -> setField(S.NAME, line)
            "_USE" -> setUseIn(S.NAME, line)
            "_WRONG" -> setWrong(S.NAME, line)
            else -> interpretRest(line, S.NAME)
        }
    }
}

/**
 * The value of a _USE line as stored: "fan, -family" (as core's parseUseIn and formatUseIn; the
 * importer stands on its own); words that are not valid are left out
 */
internal fun useInValue(line: GedcomLine): String? =
    line.afterCode.split(',', ' ').map { it.trim().lowercase() }
        .filter { it.isNotEmpty() && it.length <= 30 && USE_WORD.matches(it) }
        .distinct().joinToString(", ").ifEmpty { null }

private val USE_WORD = Regex("-?[a-z][a-z0-9_]*")

/** Splits "Johann Sebastian /Bach/" into "Johann Sebastian" and "Bach"; null without slashes. */
internal fun splitName(fullName: String): Pair<String, String>? {
    val p = fullName.indexOf('/')
    if (p < 0) return null
    val q = fullName.indexOf('/', p + 1)
    if (q < 0) return null
    return fullName.substring(0, p).trim() to fullName.substring(p + 1, q).trim()
}

/** "Johann /Bach/" and "Johann/Bach/" both become "Johann Bach" */
internal fun withoutSlash(s: String): String {
    val sb = StringBuilder()
    for ((i, c) in s.withIndex()) {
        if (c != '/') sb.append(c)
        else if (i > 0 && i < s.length - 1 && s[i - 1] != ' ') sb.append(' ')
    }
    return sb.toString().trim()
}

/** ASSO (and ALIA, stored as association with relation ALIAS) */
internal class ImportAssociation(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {

    fun insert(xref: String, indiId: Int, seq: Int) {
        currentId = ++imp.assoId
        db.append(S.ASSO).apply {
            this["id"] = currentId
            this["indi_id"] = indiId
            if (xref.isNotEmpty()) {
                this["indi_id_2"] = imp.indiIds.getId(xref)
                // A reference to an individual: from now on check new individuals
                imp.checkIndiIds = true
            }
            this["seq"] = seq
            this[COLUMN_MARK_TAG] = imp.mark
        }
    }

    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "RELA" -> db.current(S.ASSO)["gcRela"] = line.afterCode
            "SOUR" -> interpretCitation(line.afterCode, S.LINK_ASSO_CIT, currentId)
            "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_ASSO_NOTE, currentId)
            else -> interpretRest(line, S.ASSO)
        }
    }
}

/** Source record */
internal class ImportSource(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {

    fun insert(code: String) {
        currentId = imp.sourceIds.getId(code)
        imp.sourceIds.define(code)
        db.append(S.SOUR).apply {
            this["id"] = currentId
            this["xref_id"] = imp.storedXref(code, "S", currentId)
            this[COLUMN_MARK_TAG] = imp.mark
        }
    }

    override fun interpretLine(line: GedcomLine) {
        when (line.code) {
            "ABBR", "AUTH", "TITL", "PUBL", "TEXT", "RIN" -> setField(S.SOUR, line)
            "DATA" -> sub(ImportEventsRecorded(imp, startLevel + 1, currentId))
            "OBJE" -> interpretObject(line.afterCode, S.LINK_SOUR_OBJE, currentId)
            "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_SOUR_NOTE, currentId)
            "REFN" -> interpretReference(line.afterCode, S.LINK_SOUR_REFN, currentId)
            "REPO" -> {
                require(line.afterCode.startsWith("@")) { "Invalid repo code: ${line.afterCode}" }
                val sourceId = currentId
                val repoId = imp.repositoryIds.getId(line.afterCode)
                sub(ImportRepositoryCitation(imp, startLevel + 1)) { insert(sourceId, repoId) }
            }
            else -> interpretRest(line, S.SOUR)
        }
    }
}

/** HEAD: all lines are stored as they are in gc_HEAD */
internal class ImportHead(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {
    override fun interpretLine(line: GedcomLine) {
        acceptAllLowerLevels = true
        db.append(S.HEAD).apply {
            this["line"] = line.line
            this["gcLevel"] = line.level
            this["code"] = line.code
            this["contents"] = line.afterCode
            this[COLUMN_MARK_TAG] = imp.mark
        }
    }
}

/** Family record */
internal class ImportFamily(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {
    private var childSeq = 0

    /** Additions to a family of the database: its members so far */
    private var existingLinks: List<BaseDatabase.FamilyLink> = emptyList()

    fun insert(code: String) {
        currentId = imp.familyIds.getId(code)
        imp.familyIds.define(code)
        imp.currentIsExisting = imp.familyIds.isExisting(code)
        if (imp.currentIsExisting) {
            val famId = currentId
            existingLinks = imp.base?.familyLinks.orEmpty().filter { it.famId == famId }
            childSeq = existingLinks.filter { it.role == S.ROLE_CHILD || it.role == S.ROLE_ADOPTED_CHILD }.maxOfOrNull { it.seq } ?: 0
            return
        }
        db.append(S.FAM).apply {
            this[COLUMN_MARK_TAG] = imp.mark
            this["xref_id"] = imp.storedXref(code, "F", currentId)
            this["id"] = currentId
        }
    }

    private fun addMember(line: GedcomLine, role: Int) {
        val indiId = imp.indiIds.getId(line.afterCode)
        if (imp.currentIsExisting) {
            // In the family already: nothing to add. A second husband or wife: refused
            if (existingLinks.any { it.indiId == indiId }) return
            if (role != S.ROLE_CHILD && existingLinks.any { it.role == role }) {
                imp.errors.add("$LINE ${line.line}: the family has a ${line.code} already")
                return
            }
        }
        db.append(S.LINK_INDI_FAM).apply {
            this["id"] = ++imp.indiFamId
            this["fam_id"] = currentId
            this["indi_id"] = indiId
            this["seq"] = if (role == S.ROLE_CHILD) ++childSeq else 0
            this["roletype"] = role
            this[COLUMN_MARK_TAG] = imp.mark
        }
    }

    override fun interpretLine(line: GedcomLine) {
        val famId = currentId
        when {
            isEvent(line.code) ->
                sub(ImportEvent(imp, startLevel + 1)) { insert(line.code, line.afterCode, S.LINK_FAM_EVEN, famId) }
            line.code == "CHIL" -> addMember(line, S.ROLE_CHILD)
            line.code == "HUSB" -> addMember(line, S.ROLE_HUSB)
            line.code == "WIFE" -> addMember(line, S.ROLE_WIFE)
            line.code == "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_FAM_NOTE, currentId)
            line.code == "SOUR" -> interpretCitation(line.afterCode, S.LINK_FAM_CIT, currentId)
            line.code == "REFN" -> interpretReference(line.afterCode, S.LINK_FAM_REFN, currentId)
            line.code == "OBJE" -> interpretObject(line.afterCode, S.LINK_FAM_OBJE, currentId)
            line.code == "RIN" -> setField(S.FAM, line)
            else -> interpretRest(line, S.FAM)
        }
    }
}

/** Repository record. It has at most one address, linked via link_REPO_ADDR. */
internal class ImportRepository(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {

    fun insert(code: String) {
        currentId = imp.repositoryIds.getId(code)
        imp.repositoryIds.define(code)
        db.append(S.REPO).apply {
            this["id"] = currentId
            this["xref_id"] = imp.storedXref(code, "R", currentId)
            this[COLUMN_MARK_TAG] = imp.mark
        }
    }

    override fun interpretLine(line: GedcomLine) {
        when {
            line.code == "NAME" || line.code == "RIN" -> setField(S.REPO, line)
            line.code == "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_REPO_NOTE, currentId)
            line.code == "REFN" -> interpretReference(line.afterCode, S.LINK_REPO_REFN, currentId)
            line.code == "ADDR" -> interpretAddress(line.afterCode, S.LINK_REPO_ADDR, currentId)
            isOther(line.code) -> interpretOther(line.code, line.afterCode, S.LINK_REPO_OTHER, currentId)
            else -> interpretRest(line, S.REPO)
        }
    }
}

/** Individual record */
internal class ImportIndividual(imp: GedcomImporter, startLevel: Int) : BaseImport(imp, startLevel) {
    private var nameSeq = 0
    private var assoSeq = 0

    fun insert(code: String) {
        currentId = imp.indiIds.getId(code, imp.checkIndiIds)
        imp.indiIds.define(code)
        imp.birthDate = GedcomDate.NONE
        imp.currentIsExisting = imp.indiIds.isExisting(code)
        if (imp.currentIsExisting) {
            // Its names so far keep their order: the first stays the main name
            nameSeq = imp.base?.nameSeq?.get(currentId) ?: 0
            return
        }
        db.append(S.INDI).apply {
            this["id"] = currentId
            this["xref_id"] = imp.storedXref(code, "I", currentId)
            this[COLUMN_MARK_TAG] = imp.mark
        }
    }

    override fun interpretLine(line: GedcomLine) {
        val indiId = currentId
        when {
            isEvent(line.code) ->
                sub(ImportEvent(imp, startLevel + 1)) { insert(line.code, line.afterCode, S.LINK_INDI_EVEN, indiId) }

            // _AKAN, _OTHN: Brother's Keeper
            line.code in setOf("NAME", "_AKAN", "_OTHN", "NICK", "NAMR") ->
                sub(ImportName(imp, startLevel + 1)) { insert(line.code, line.afterCode, indiId, ++nameSeq) }

            line.code == "ASSO" ->
                sub(ImportAssociation(imp, startLevel + 1)) { insert(line.afterCode, indiId, ++assoSeq) }

            line.code == "ALIA" -> {
                // An alias is stored as association; its sub lines are not interpreted
                ImportAssociation(imp, startLevel + 1).insert(line.afterCode, indiId, ++assoSeq)
                db.current(S.ASSO)["gcRela"] = "ALIAS"
            }

            line.code == "NOTE" -> interpretNoteLink(line.afterCode, S.LINK_INDI_NOTE, indiId)
            line.code == "SOUR" -> interpretCitation(line.afterCode, S.LINK_INDI_CIT, indiId)
            line.code == "OBJE" -> interpretObject(line.afterCode, S.LINK_INDI_OBJE, indiId)
            line.code == "REFN" -> interpretReference(line.afterCode, S.LINK_INDI_REFN, indiId)
            line.code in setOf("RIN", "SEX", "RESN", "RFN", "AFN") -> setField(S.INDI, line)
            line.code == "_USE" -> setUseIn(S.INDI, line)

            // The families are not read yet; the family records define the relations.
            // These links can contain notes or a pedigree (PEDI).
            line.code == "FAMS" ->
                sub(ImportFamilyLink(imp, startLevel + 1, indiId, imp.familyIds.getId(line.afterCode)))
            line.code == "FAMC" ->
                sub(ImportChildLink(imp, startLevel + 1, indiId, imp.familyIds.getId(line.afterCode)))

            line.code == "ADDR" -> {
                // Not GEDCOM (Legacy family tree): an address of an individual.
                // Stored as RESI event without date/place.
                val eventId = ImportEvent(imp, startLevel + 1).insert("RESI", "", S.LINK_INDI_EVEN, indiId)
                interpretAddress(line.afterCode, S.LINK_EVEN_ADDR, eventId)
            }

            isOther(line.code) -> interpretOther(line.code, line.afterCode, S.LINK_INDI_OTHER, indiId)
            else -> interpretRest(line, S.INDI)
        }
    }
}
