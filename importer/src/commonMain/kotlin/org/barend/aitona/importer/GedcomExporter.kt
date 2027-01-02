package org.barend.aitona.importer

import org.barend.aitona.gedcom.GEDCOM_MONTHS
import org.barend.aitona.importer.Schema as S

class ExportOptions(
    /** HEAD.DATE, as GEDCOM writes a date: "6 DEC 2026" (see [gedcomDate]); none when empty */
    val date: String = "",
    /** HEAD.FILE: the name the file gets */
    val fileName: String = "",
    /**
     * Writes the sources, repositories, objects and notes only where a record refers to them (a
     * branch), and not all of them (the whole database)
     */
    val referencedOnly: Boolean = false,
)

/** A date as GEDCOM writes it: 6 DEC 2026 */
fun gedcomDate(year: Int, month: Int, day: Int): String = "$day ${GEDCOM_MONTHS[month - 1]} $year"

/** The tables the exporter reads; gc_HEAD and not_supported are not among them */
val EXPORTED_TABLES: List<Table> = S.tables.filter { it != S.HEAD && it != S.NOT_SUPPORTED }

/** The columns the exporter reads: all but the media data */
fun exportColumns(table: Table): List<Column> = table.columns.filter { it.type != ColumnType.BLOB }

/** Reads [table] for the exporter, from SQLite or D1: [exportColumns], in the order of the ids */
fun exportQuery(table: Table): String =
    "SELECT ${exportColumns(table).joinToString(", ") { it.name }} FROM ${table.name} ORDER BY id"

/** A row of [exportQuery]: [values] in the order of [exportColumns] */
fun exportRow(table: Table, values: List<Any?>): Row = Row(table).apply {
    for ((column, value) in exportColumns(table).zip(values)) this[column.name] = value
}

/**
 * Writes the database as a GEDCOM 5.5.1 file (UTF-8): the inverse of [GedcomImporter]. Every
 * record and structure the importer stores is written back where the importer reads it, so that
 * importing the file gives the same data again.
 *
 * Not written: the header of the imported file (a new one is written), the lines in
 * not_supported (nothing tells where they were), what is derived (sort dates, the search name)
 * and object_data (the media files are separate). A source without XREF (an inline source of
 * the imported file) becomes a source record, and so does an object without XREF that several
 * records link to.
 *
 * [rowsOf] gives the rows of each table of [EXPORTED_TABLES], from an import or a database, in
 * the order of their ids (the order of the imported file; the link rows of an import have no id
 * yet, but are in that order already).
 */
class GedcomExporter(private val rowsOf: (Table) -> List<Row>, private val options: ExportOptions = ExportOptions()) {

    private val out = GedcomWriter()

    private val individuals = records(S.INDI)
    private val families = records(S.FAM)
    private val sources = records(S.SOUR)
    private val repositories = records(S.REPO)
    private val objects = records(S.OBJE)
    private val notes = records(S.NOTE)

    private val xrefs = Xrefs()

    private val namesOf = byOwner(S.NAME, "indi_id", "seq")
    private val associationsOf = byOwner(S.ASSO, "indi_id", "seq")
    private val familyLinksOfIndividual = byOwner(S.LINK_INDI_FAM, "indi_id")
    private val membersOfFamily = byOwner(S.LINK_INDI_FAM, "fam_id")
    private val notesOfFamilyLink = byOwner(S.LINK_INDIFAM_NOTE, "indifam_id")
    private val eventsRecorded = byOwner(S.EVEN_REC, "sour_id")
    private val repositoryCitations = byOwner(S.RCIT, "sour_id")

    private val events = records(S.EVEN)
    private val citations = records(S.CIT)
    private val addresses = records(S.ADDR)
    private val references = records(S.REFN)
    private val others = records(S.OTHER)

    /** The records of sources, repositories, objects and notes still to write, in the order they were found */
    private val pending = ArrayDeque<Pair<Table, Row>>()
    private val queued = HashSet<Pair<Table, Int>>()

    /** Queues a record of [table] to be written, once */
    private fun want(table: Table, row: Row) {
        if (queued.add(table to row.id())) pending.add(table to row)
    }

    fun export(): String {
        header()
        if (!options.referencedOnly) {
            for (source in sources.values) want(S.SOUR, source)
            for (repository in repositories.values) want(S.REPO, repository)
            for (obje in objects.values) want(S.OBJE, obje)
            for (note in notes.values) want(S.NOTE, note)
        }
        for (indi in individuals.values) individual(indi)
        for (family in families.values) family(family)
        // Writing a record can queue others (a source's repository): the queue is done before the trailer
        while (pending.isNotEmpty()) {
            val (table, row) = pending.removeFirst()
            when (table) {
                S.SOUR -> source(row)
                S.REPO -> repository(row)
                S.OBJE -> if (row.isRecord()) objectRecord(row)
                S.NOTE -> if (row.isNoteRecord()) noteRecord(row)
            }
        }
        submitter()
        out.line(0, "TRLR")
        return out.text()
    }

    // ---- the records ----

    private fun header() {
        out.line(0, "HEAD")
        out.line(1, "SOUR", "AITONA")
        out.line(2, "NAME", "Aitona")
        out.field(1, "DATE", options.date)
        out.line(1, "SUBM", SUBMITTER)
        out.field(1, "FILE", options.fileName)
        out.line(1, "GEDC")
        out.line(2, "VERS", "5.5.1")
        out.line(2, "FORM", "LINEAGE-LINKED")
        out.line(1, "CHAR", "UTF-8")
    }

    /** GEDCOM 5.5.1 needs a submitter */
    private fun submitter() {
        out.line(0, SUBMITTER, "SUBM")
        out.line(1, "NAME", "Aitona")
    }

    private fun individual(indi: Row) {
        val id = indi.id()
        out.line(0, xrefs.of(S.INDI, indi), "INDI")
        for (name in namesOf(id)) name(name)
        for (field in listOf("SEX", "RIN", "RESN", "RFN", "AFN")) out.field(1, field, indi.text("gc$field"))
        out.field(1, "_USE", indi.text(COLUMN_USE_IN))
        for (link in linked(S.LINK_INDI_EVEN, id)) events[link.id("even_id")]?.let { event(1, it) }
        for (link in familyLinksOfIndividual(id)) {
            val family = families[link.id("fam_id")] ?: continue
            val isChild = link.id("roletype") == S.ROLE_CHILD || link.id("roletype") == S.ROLE_ADOPTED_CHILD
            out.line(1, if (isChild) "FAMC" else "FAMS", xrefs.of(S.FAM, family))
            if (isChild) {
                out.field(2, "PEDI", link.text("gcPEDI"))
                out.field(2, "STAT", link.text("gcSTAT"))
            }
            for (noteLink in notesOfFamilyLink(link.id())) noteAt(2, noteLink)
        }
        for (association in associationsOf(id)) association(association)
        commonLinks(1, id, S.LINK_INDI_OBJE, S.LINK_INDI_NOTE, S.LINK_INDI_CIT, S.LINK_INDI_REFN)
        for (link in linked(S.LINK_INDI_OTHER, id)) other(1, link)
        change(1, indi)
    }

    private fun name(name: Row) {
        val gedcom = name.text("gcName").orEmpty()
        out.line(1, name.text("code") ?: "NAME", gedcom)
        // GIVN and SURN only when they differ from what the importer takes from the name itself
        val (given, surname) = splitName(gedcom) ?: (null to null)
        name.text("gcNPFX")?.let { out.field(2, "NPFX", it) }
        name.text("gcGIVN")?.takeIf { it != (given ?: "") }?.let { out.field(2, "GIVN", it) }
        name.text("gcNICK")?.let { out.field(2, "NICK", it) }
        name.text("gcSPFX")?.let { out.field(2, "SPFX", it) }
        name.text("gcSURN")?.takeIf { it != (surname ?: "") }?.let { out.field(2, "SURN", it) }
        name.text("gcNSFX")?.let { out.field(2, "NSFX", it) }
        name.text("gcTYPE")?.let { out.field(2, "TYPE", it) }
        out.field(2, "_USE", name.text(COLUMN_USE_IN))
        if (name.id(COLUMN_IS_WRONG) == 1) out.field(2, "_WRONG", "Y")
        for (link in linked(S.LINK_NAME_CIT, name.id())) citationAt(2, link)
        for (link in linked(S.LINK_NAME_NOTE, name.id())) noteAt(2, link)
    }

    private fun association(association: Row) {
        val other = association.id("indi_id_2")?.let { individuals[it] }?.let { xrefs.of(S.INDI, it) }
        val citationLinks = linked(S.LINK_ASSO_CIT, association.id())
        val noteLinks = linked(S.LINK_ASSO_NOTE, association.id())
        val relation = association.text("gcRela")
        // ALIA has no sub lines: an alias with sources or notes stays an ASSO
        if (relation == "ALIAS" && citationLinks.isEmpty() && noteLinks.isEmpty()) {
            out.line(1, "ALIA", other)
            return
        }
        out.line(1, "ASSO", other)
        out.field(2, "RELA", relation)
        for (link in citationLinks) citationAt(2, link)
        for (link in noteLinks) noteAt(2, link)
    }

    private fun family(family: Row) {
        val id = family.id()
        out.line(0, xrefs.of(S.FAM, family), "FAM")
        for (link in membersOfFamily(id)) {
            val indi = individuals[link.id("indi_id")] ?: continue
            val tag = when (link.id("roletype")) {
                S.ROLE_HUSB -> "HUSB"
                S.ROLE_WIFE -> "WIFE"
                else -> "CHIL"
            }
            out.line(1, tag, xrefs.of(S.INDI, indi))
        }
        out.field(1, "RIN", family.text("gcRIN"))
        for (link in linked(S.LINK_FAM_EVEN, id)) events[link.id("even_id")]?.let { event(1, it) }
        commonLinks(1, id, S.LINK_FAM_OBJE, S.LINK_FAM_NOTE, S.LINK_FAM_CIT, S.LINK_FAM_REFN)
        change(1, family)
    }

    private fun source(source: Row) {
        val id = source.id()
        out.line(0, xrefs.of(S.SOUR, source), "SOUR")
        for (field in listOf("TITL", "ABBR", "AUTH", "PUBL", "TEXT")) out.field(1, field, source.text("gc$field"))
        val recorded = eventsRecorded(id)
        val agency = source.text("gcAGNC")
        if (recorded.isNotEmpty() || !agency.isNullOrEmpty()) {
            out.line(1, "DATA")
            for (event in recorded) {
                out.line(2, "EVEN", event.text("gcEVEN"))
                out.field(3, "DATE", event.text("gcDATE"))
                out.field(3, "PLAC", event.text("gcPLAC"))
            }
            out.field(2, "AGNC", agency)
        }
        for (citation in repositoryCitations(id)) {
            val repository = repositories[citation.id("repo_id")] ?: continue
            out.line(1, "REPO", xrefs.of(S.REPO, repository))
            val number = citation.text("gcCALN")
            out.field(2, "CALN", number)
            out.field(if (number.isNullOrEmpty()) 2 else 3, "MEDI", citation.text("gcMEDI"))
            for (link in linked(S.LINK_RCIT_NOTE, citation.id())) noteAt(2, link)
        }
        out.field(1, "RIN", source.text("gcRIN"))
        commonLinks(1, id, S.LINK_SOUR_OBJE, S.LINK_SOUR_NOTE, null, S.LINK_SOUR_REFN)
        change(1, source)
    }

    private fun repository(repository: Row) {
        val id = repository.id()
        out.line(0, xrefs.of(S.REPO, repository), "REPO")
        out.field(1, "NAME", repository.text("gcNAME"))
        for (link in linked(S.LINK_REPO_ADDR, id)) addresses[link.id("addr_id")]?.let { address(1, it, emptyList()) }
        for (link in linked(S.LINK_REPO_OTHER, id)) other(1, link)
        out.field(1, "RIN", repository.text("gcRIN"))
        commonLinks(1, id, null, S.LINK_REPO_NOTE, null, S.LINK_REPO_REFN)
        change(1, repository)
    }

    private fun objectRecord(obje: Row) {
        out.line(0, xrefs.of(S.OBJE, obje), "OBJE")
        objectLines(1, obje)
        change(1, obje)
    }

    private fun noteRecord(note: Row) {
        out.text(0, xrefs.of(S.NOTE, note), "NOTE", noteText(note))
        out.field(1, "_USE", note.text(COLUMN_USE_IN))
        for (citation in linked(S.LINK_NOTE_CIT, note.id())) citationAt(1, citation)
        for (reference in linked(S.LINK_NOTE_REFN, note.id())) referenceAt(1, reference)
        change(1, note)
    }

    // ---- the structures within records ----

    /** An event or attribute: [level] is that of its own line */
    private fun event(level: Int, event: Row) {
        val id = event.id()
        val sub = level + 1
        out.text(level, event.text("code") ?: "EVEN", event.text("attribute"))
        out.field(sub, "TYPE", event.text("gcTYPE"))
        out.field(sub, "DATE", event.text("gcDate"))
        out.field(sub, "AGE", event.text("gcAge"))
        out.field(sub, "_USE", event.text(COLUMN_USE_IN))
        if (event.id(COLUMN_IS_WRONG) == 1) out.field(sub, "_WRONG", "Y")
        val noteLinks = linked(S.LINK_EVEN_NOTE, id)
        val citationLinks = linked(S.LINK_EVEN_CIT, id)
        val placeNotes = noteLinks.filter { it.text("code") == "PLAC" }
        val placeCitations = citationLinks.filter { it.text("code") == "PLAC" }
        val place = event.text("gcPLAC")
        val latitude = event.real("gcLATI")
        val longitude = event.real("gcLONG")
        val form = event.text("gcFORM")
        if (place != null || latitude != null || longitude != null || form != null || placeNotes.isNotEmpty() || placeCitations.isNotEmpty()) {
            out.line(sub, "PLAC", place)
            out.field(sub + 1, "FORM", form)
            map(sub + 1, latitude, longitude)
            for (link in placeNotes) noteAt(sub + 1, link)
            for (link in placeCitations) citationAt(sub + 1, link)
        }
        for (field in listOf("CAUS", "AGNC", "STAT", "RESN", "TEMP")) out.field(sub, field, event.text("gc$field"))
        for (partner in listOf("HUSB", "WIFE")) {
            val age = event.text("${partner}_AGE") ?: continue
            out.line(sub, partner)
            out.field(sub + 1, "AGE", age)
        }
        val adoptedBy = event.id("FAMC_FAM_ID")?.let { families[it] }
        if (adoptedBy != null) {
            out.line(sub, "FAMC", xrefs.of(S.FAM, adoptedBy))
            out.field(sub + 1, "ADOP", event.text("gcADOP"))
        } else {
            out.field(sub, "ADOP", event.text("gcADOP"))
        }
        val addressNotes = noteLinks.filter { it.text("code") == "ADDR" }
        for ((index, link) in linked(S.LINK_EVEN_ADDR, id).withIndex()) {
            // The importer gives the notes of an address to the event: they go with its first address
            addresses[link.id("addr_id")]?.let { address(sub, it, if (index == 0) addressNotes else emptyList()) }
        }
        for (link in linked(S.LINK_EVEN_OTHER, id)) other(sub, link)
        for (link in noteLinks) if (link.text("code").isNullOrEmpty()) noteAt(sub, link)
        for (link in citationLinks) if (link.text("code") != "PLAC") citationAt(sub, link)
        for (link in linked(S.LINK_EVEN_OBJE, id)) objectAt(sub, link)
    }

    private fun address(level: Int, address: Row, noteLinks: List<Row>) {
        out.text(level, "ADDR", address.text("gcAddr").orEmpty())
        for (field in listOf("ADR1", "ADR2", "ADR3", "CITY", "STAE", "POST", "CTRY")) {
            out.field(level + 1, field, address.text("gc$field"))
        }
        map(level + 1, address.real("gcLATI"), address.real("gcLONG"))
        for (link in noteLinks) noteAt(level + 1, link)
    }

    private fun map(level: Int, latitude: Double?, longitude: Double?) {
        if (latitude == null && longitude == null) return
        out.line(level, "MAP")
        latitude?.let { out.line(level + 1, "LATI", coordinate(it, 'N', 'S')) }
        longitude?.let { out.line(level + 1, "LONG", coordinate(it, 'E', 'W')) }
    }

    /** A citation, from the row of a link table with cit_id */
    private fun citationAt(level: Int, link: Row) {
        val citation = citations[link.id("cit_id")] ?: return
        val source = sources[citation.id("sour_id")] ?: return
        val sub = level + 1
        out.line(level, "SOUR", xrefs.of(S.SOUR, source))
        out.field(sub, "PAGE", citation.text("gcPAGE"))
        val event = citation.text("gcEVEN")
        val role = citation.text("gcROLE")?.let { if (it in ROLES) it else "($it)" }
        if (!event.isNullOrEmpty()) {
            out.line(sub, "EVEN", event)
            out.field(sub + 1, "ROLE", role)
        } else {
            out.field(sub, "ROLE", role)
        }
        val date = citation.text("gcDate")
        val text = citation.text("gcTEXT")
        if (!date.isNullOrEmpty() || !text.isNullOrEmpty()) {
            out.line(sub, "DATA")
            out.field(sub + 1, "DATE", date)
            out.field(sub + 1, "TEXT", text)
        }
        out.field(sub, "QUAY", citation.text("gcQUAY"))
        for (objectLink in linked(S.LINK_CIT_OBJE, citation.id())) objectAt(sub, objectLink)
        for (noteLink in linked(S.LINK_CIT_NOTE, citation.id())) noteAt(sub, noteLink)
    }

    /**
     * A note: a pointer to a note record, or the note itself; from the row of a link table with
     * note_id. Its sources and references are in the record: GEDCOM 5.5.1 has no place for them
     * under a pointer, nor under a note written in place.
     */
    private fun noteAt(level: Int, link: Row) {
        val note = notes[link.id("note_id")] ?: return
        if (note.isNoteRecord()) {
            out.line(level, "NOTE", xrefs.of(S.NOTE, note))
        } else {
            out.text(level, "NOTE", noteText(note))
            out.field(level + 1, "_USE", note.text(COLUMN_USE_IN))
        }
    }

    /** "(Research):text": the importer takes the type from there again */
    private fun noteText(note: Row): String {
        val type = note.text("notetype")
        val text = note.text("gcNote").orEmpty()
        return if (type.isNullOrEmpty()) text else "($type):$text"
    }

    /** A multimedia link: a pointer to an object record, or the object itself */
    private fun objectAt(level: Int, link: Row) {
        val obje = objects[link.id("obje_id")] ?: return
        if (obje.isRecord()) {
            out.line(level, "OBJE", xrefs.of(S.OBJE, obje))
        } else {
            out.line(level, "OBJE")
            objectLines(level + 1, obje)
        }
        if (link.table == S.LINK_INDI_OBJE) portrait(level + 1, link)
    }

    /** An individual's portrait: _PRIM Y, with the _CROP in percent when it isn't the whole image */
    private fun portrait(level: Int, link: Row) {
        if (link.id("is_portrait") != 1) return
        out.line(level, "_PRIM", "Y")
        val crop = listOf("LEFT" to "crop_x", "TOP" to "crop_y", "WIDTH" to "crop_w", "HEIGHT" to "crop_h")
            .map { (code, column) -> code to (link.real(column) ?: return) }
        out.line(level, "_CROP")
        for ((code, value) in crop) out.line(level + 1, code, percent(value))
    }

    private fun objectLines(level: Int, obje: Row) {
        val file = obje.text("gcFILE")
        if (file != null) {
            out.line(level, "FILE", file)
            out.field(level + 1, "FORM", obje.text("gcFORM"))
        } else {
            out.field(level, "FORM", obje.text("gcFORM"))
        }
        out.field(level, "MEDI", obje.text("gcMEDI"))
        out.field(level, "TITL", obje.text("gcTITL"))
        out.field(level, "_DATE", obje.text("gcDate")) // not standard GEDCOM: Legacy Family Tree uses it too
        out.field(level, "RIN", obje.text("gcRIN"))
        val id = obje.id()
        for (link in linked(S.LINK_OBJE_NOTE, id)) noteAt(level, link)
        for (link in linked(S.LINK_OBJE_CIT, id)) citationAt(level, link)
        for (link in linked(S.LINK_OBJE_REFN, id)) referenceAt(level, link)
    }

    private fun referenceAt(level: Int, link: Row) {
        val reference = references[link.id("refn_id")] ?: return
        out.line(level, "REFN", reference.text("gcRefn"))
        out.field(level + 1, "TYPE", reference.text("gcType"))
    }

    /** PHON, EMAIL, FAX, WWW */
    private fun other(level: Int, link: Row) {
        val other = others[link.id("other_id")] ?: return
        out.line(level, other.text("code") ?: return, other.text("contents"))
    }

    /** Objects, notes, citations and references of a record */
    private fun commonLinks(level: Int, id: Int, objectLinks: Table?, noteLinks: Table?, citationLinks: Table?, referenceLinks: Table?) {
        objectLinks?.let { for (link in linked(it, id)) objectAt(level, link) }
        noteLinks?.let { for (link in linked(it, id)) noteAt(level, link) }
        citationLinks?.let { for (link in linked(it, id)) citationAt(level, link) }
        referenceLinks?.let { for (link in linked(it, id)) referenceAt(level, link) }
    }

    /** CHAN of a record: the date, and the time if there is one */
    private fun change(level: Int, row: Row) {
        val value = row.text(COLUMN_CHAN)?.takeIf { it.length >= 10 } ?: return
        val year = value.substring(0, 4).toIntOrNull() ?: return
        val month = value.substring(5, 7).toIntOrNull()?.takeIf { it in 1..12 } ?: return
        val day = value.substring(8, 10).toIntOrNull() ?: return
        out.line(level, "CHAN")
        out.line(level + 1, "DATE", gedcomDate(year, month, day))
        out.field(level + 2, "TIME", value.substring(10).trim())
    }

    // ---- access to the rows ----

    private fun records(table: Table): Map<Int, Row> =
        rowsOf(table).filter { it.id("id") != null }.sortedBy { it.id() }.associateBy { it.id() }

    private val linkCache = HashMap<Table, Map<Int, List<Row>>>()

    /** The rows of a link table that belong to [ownerId], in the order given (the file's order) */
    /** The links of an owner: in their order (`seq`) where the table has one, else as stored */
    private fun linked(table: Table, ownerId: Int): List<Row> =
        linkCache.getOrPut(table) {
            group(table, table.columns[1].name, COLUMN_SEQ.takeIf { c -> table.columns.any { it.name == c } && table != S.LINK_INDI_FAM })
        }[ownerId].orEmpty()

    private fun byOwner(table: Table, column: String, order: String? = null): (Int) -> List<Row> {
        val grouped = group(table, column, order)
        return { grouped[it].orEmpty() }
    }

    /** Grouped by [column], each group in the order of [order] and else as given (stable) */
    private fun group(table: Table, column: String, order: String?): Map<Int, List<Row>> =
        rowsOf(table).filter { it.id(column) != null }
            .let { rows -> if (order == null) rows else rows.sortedBy { it.id(order) ?: Int.MAX_VALUE } }
            .groupBy { it.id(column)!! }

    private fun Row.hasXref() = !text("xref_id").isNullOrBlank()

    /**
     * The objects without XREF that more than one record links to (an image shared in the Studio):
     * written as a record too, else each link would write a copy, and an import make two objects.
     */
    private val sharedObjects: Set<Int> by lazy {
        EXPORTED_TABLES.filter { table -> table.columns.any { it.name == "obje_id" } && !table.name.startsWith("link_OBJE_") }
            .flatMap { table -> rowsOf(table).mapNotNull { it.id("obje_id") } }
            .groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    }

    /**
     * An object written as a record: one with an XREF, a shared one, and one with notes, sources or
     * references, which GEDCOM 5.5.1 only allows in a record (other programs, such as Gramps, drop
     * them under an object written in place).
     */
    private fun Row.isRecord() = hasXref() || id() in sharedObjects ||
        listOf(S.LINK_OBJE_NOTE, S.LINK_OBJE_CIT, S.LINK_OBJE_REFN).any { linked(it, id()).isNotEmpty() }

    /** A note written as a record: one with an XREF, and one with sources or references (as objects) */
    private fun Row.isNoteRecord() = hasXref() ||
        listOf(S.LINK_NOTE_CIT, S.LINK_NOTE_REFN).any { linked(it, id()).isNotEmpty() }

    /** XREFs: the stored ones, or one made from the id when a record has none (an inline source) */
    private inner class Xrefs {
        private val used = HashSet<String>().apply {
            for (table in listOf(individuals, families, sources, repositories, objects, notes)) {
                for (row in table.values) row.text("xref_id")?.let { add(it) }
            }
        }
        private val made = HashMap<Pair<Table, Int>, String>()

        fun of(table: Table, row: Row): String {
            if (table == S.SOUR || table == S.REPO || table == S.OBJE || table == S.NOTE) want(table, row)
            row.text("xref_id")?.takeIf { it.isNotBlank() }?.let { return it }
            return made.getOrPut(table to row.id()) {
                val prefix = PREFIXES.getValue(table)
                var xref = "@$prefix${row.id()}@"
                var n = 1
                while (xref in used) xref = "@$prefix${row.id()}_${n++}@"
                used.add(xref)
                xref
            }
        }
    }

    private companion object {
        const val SUBMITTER = "@SUBM1@"
        val PREFIXES = mapOf(S.INDI to "I", S.FAM to "F", S.SOUR to "S", S.REPO to "R", S.OBJE to "O", S.NOTE to "N")
        /** The roles GEDCOM knows; others are written between brackets */
        val ROLES = setOf("CHIL", "HUSB", "WIFE", "MOTH", "FATH", "SPOU")
    }
}

// Values from an import (Int), from SQLite over JDBC (Integer, Long) or from D1 (a JS number)
private fun Row.id(column: String = "id"): Int? = (get(column) as? Number)?.toInt()
private fun Row.id(): Int = id("id")!!
private fun Row.text(column: String): String? = get(column)?.toString()
private fun Row.real(column: String): Double? = (get(column) as? Number)?.toDouble()

/** A part (0..1) in percent, with at most two decimals: 0.225 → "22.5" */
internal fun percent(value: Double): String {
    val hundredths = kotlin.math.round(value * 10000).toLong()
    val whole = hundredths / 100
    val decimals = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
    return if (decimals.isEmpty()) "$whole" else "$whole.$decimals"
}

/** 52.1 as N52.1, -4.25 as W4.25: at most six decimals, never an exponent */
internal fun coordinate(value: Double, positive: Char, negative: Char): String {
    val micro = kotlin.math.round(kotlin.math.abs(value) * 1_000_000).toLong()
    val decimals = (micro % 1_000_000).toString().padStart(6, '0').trimEnd('0')
    val number = if (decimals.isEmpty()) "${micro / 1_000_000}" else "${micro / 1_000_000}.$decimals"
    return "${if (value < 0) negative else positive}$number"
}

/** GEDCOM lines: long values split with CONC, line breaks as CONT */
internal class GedcomWriter {
    private val text = StringBuilder()

    fun text(): String = text.toString()

    /** "level code value"; without value when it is null or empty */
    fun line(level: Int, code: String, value: String? = null) {
        text(level, code, value)
    }

    /** A line only when there is a value */
    fun field(level: Int, code: String, value: String?) {
        if (!value.isNullOrEmpty()) text(level, code, value)
    }

    /** A record line with an XREF ("0 @N1@ NOTE text"), or else a line ("1 NOTE text"); the value may be long and have line breaks */
    fun text(level: Int, code: String, tagOrValue: String?, value: String? = null) {
        val head = if (value == null) "$level $code" else "$level $code $tagOrValue"
        val content = if (value == null) tagOrValue else value
        if (content.isNullOrEmpty()) {
            text.append(head).append('\n')
            return
        }
        for ((index, part) in content.replace("\r\n", "\n").replace('\r', '\n').split('\n').withIndex()) {
            val chunks = chunks(part)
            for ((chunkIndex, chunk) in chunks.withIndex()) {
                val prefix = when {
                    index == 0 && chunkIndex == 0 -> head
                    chunkIndex == 0 -> "${level + 1} CONT"
                    else -> "${level + 1} CONC"
                }
                text.append(prefix)
                if (chunk.isNotEmpty()) text.append(' ').append(chunk)
                text.append('\n')
            }
        }
    }

    /**
     * Pieces of at most [MAX_CHUNK] characters, never split next to a space: many programs drop
     * the spaces at the end or start of a line.
     */
    private fun chunks(s: String): List<String> {
        if (s.length <= MAX_CHUNK) return listOf(s)
        val result = mutableListOf<String>()
        var start = 0
        while (s.length - start > MAX_CHUNK) {
            var end = start + MAX_CHUNK
            while (end > start + 1 && (s[end - 1] == ' ' || s[end] == ' ')) end--
            if (end == start + 1) end = start + MAX_CHUNK
            result.add(s.substring(start, end))
            start = end
        }
        result.add(s.substring(start))
        return result
    }

    private companion object {
        const val MAX_CHUNK = 200
    }
}
