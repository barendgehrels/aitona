package aitona.gedcom

/**
 * The genealogy database schema.
 *
 * Originally an MS Access database. It was never written down as DDL;
 * it is reconstructed from the fields the Delphi importer (ga_import.pas)
 * writes. Table names are kept as they were.
 *
 * Every table also has `mark_tag` (which import a record belongs to) and
 * `gcCHAN` (GEDCOM change date), as in the original.
 */
enum class ColumnType(val sql: String) {
    INTEGER("INTEGER"),
    TEXT("TEXT"),
    REAL("REAL"),
    BLOB("BLOB"),
}

class Column(val name: String, val type: ColumnType)

class Table(val name: String, columns: List<Column>, val indexed: List<String> = emptyList()) {
    /** All columns, starting with `id`, ending with the common columns. */
    val columns: List<Column> = buildList {
        add(Column("id", ColumnType.INTEGER))
        addAll(columns)
        add(Column(COLUMN_MARK_TAG, ColumnType.TEXT))
        add(Column(COLUMN_CHAN, ColumnType.TEXT))
    }

    private val byLowerName = this.columns.associateBy { it.name.lowercase() }

    /** Resolves a column name case-insensitively (Access was case-insensitive, and so is SQLite). */
    fun column(name: String): Column =
        byLowerName[name.lowercase()] ?: throw IllegalArgumentException("Table ${this.name} has no column '$name'")

    fun createSql(): String =
        "CREATE TABLE $name (" +
            columns.joinToString(", ") { c ->
                if (c.name == "id") "id INTEGER PRIMARY KEY" else "${c.name} ${c.type.sql}"
            } + ")"

    fun indexSql(): List<String> =
        indexed.map { "CREATE INDEX idx_${name}_$it ON $name($it)" }
}

const val COLUMN_MARK_TAG = "mark_tag"
const val COLUMN_CHAN = "gcCHAN"

private fun int(name: String) = Column(name, ColumnType.INTEGER)
private fun text(name: String) = Column(name, ColumnType.TEXT)
private fun real(name: String) = Column(name, ColumnType.REAL)
private fun blob(name: String) = Column(name, ColumnType.BLOB)

/**
 * Link table `link_<A>_<B>`, with the columns `<a>_id` and `<b>_id`.
 */
private fun link(a: String, b: String, vararg extra: Column): Table {
    val first = "${a.lowercase()}_id"
    val second = "${b.lowercase()}_id"
    return Table("link_${a}_$b", listOf(int(first), int(second)) + extra, indexed = listOf(first, second))
}

object Schema {
    val HEAD = Table("gc_HEAD", listOf(int("line"), int("gcLevel"), text("code"), text("contents")))
    val NOT_SUPPORTED = Table("not_supported", listOf(int("line"), int("gcLevel"), text("code"), text("contents")))

    val INDI = Table(
        "gc_INDI",
        listOf(text("xref_id"), text("gcRIN"), text("gcSEX"), text("gcRESN"), text("gcRFN"), text("gcAFN")),
    )
    val FAM = Table("gc_FAM", listOf(text("xref_id"), text("gcRIN")))
    val EVEN = Table(
        "gc_EVEN",
        listOf(
            text("code"), text("attribute"), text("gcDate"), text("sort_date"), text("sort_date2"),
            text("gcAge"), text("gcPLAC"), text("gcFORM"), real("gcLATI"), real("gcLONG"),
            text("gcTYPE"), text("gcCAUS"), text("gcAGNC"), text("gcSTAT"), text("gcRESN"), text("gcTEMP"),
            text("HUSB_AGE"), text("WIFE_AGE"), int("FAMC_FAM_ID"), text("gcADOP"),
        ),
    )
    val SOUR = Table(
        "gc_SOUR",
        listOf(
            text("xref_id"), text("gcTITL"), text("gcABBR"), text("gcAUTH"), text("gcPUBL"),
            text("gcTEXT"), text("gcRIN"), text("gcAGNC"),
        ),
    )
    val NAME = Table(
        "gc_NAME",
        listOf(
            int("indi_id"), text("code"), int("seq"), text("gcName"), text("gcGIVN"), text("gcSURN"),
            text("gcNPFX"), text("gcNSFX"), text("gcNICK"), text("gcSPFX"), text("searchname"),
        ),
        indexed = listOf("indi_id"),
    )
    val NOTE = Table("gc_NOTE", listOf(text("xref_id"), text("gcNote"), text("notetype")))
    val OBJE = Table(
        "gc_OBJE",
        listOf(
            text("xref_id"), text("gcFILE"), text("gcFORM"), text("gcMEDI"), text("gcTITL"),
            text("gcRIN"), text("gcDate"), blob("object_data"),
        ),
    )
    val CIT = Table(
        "gc_CIT",
        listOf(
            int("sour_id"), text("gcPAGE"), text("gcQUAY"), text("gcTEXT"), text("gcEVEN"),
            text("gcROLE"), text("gcDate"),
        ),
        indexed = listOf("sour_id"),
    )
    val ADDR = Table(
        "gc_ADDR",
        listOf(
            text("gcAddr"), text("gcADR1"), text("gcADR2"), text("gcADR3"), text("gcCITY"),
            text("gcSTAE"), text("gcPOST"), text("gcCTRY"), real("gcLATI"), real("gcLONG"),
        ),
    )
    val REFN = Table("gc_REFN", listOf(text("gcRefn"), text("gcType")))
    val ASSO = Table(
        "gc_ASSO",
        listOf(int("indi_id"), int("indi_id_2"), int("seq"), text("gcRela")),
        indexed = listOf("indi_id"),
    )
    val OTHER = Table("gc_OTHER", listOf(text("code"), text("contents")))
    val REPO = Table("gc_REPO", listOf(text("xref_id"), text("gcNAME"), text("gcRIN")))
    val RCIT = Table(
        "gc_RCIT",
        listOf(int("sour_id"), int("repo_id"), text("gcCALN"), text("gcMEDI")),
        indexed = listOf("sour_id"),
    )
    val EVEN_REC = Table(
        "gc_EVEN_REC",
        listOf(int("sour_id"), text("gcEVEN"), text("gcDATE"), text("gcPLAC")),
        indexed = listOf("sour_id"),
    )

    /** Roles in link_INDI_FAM.roletype */
    const val ROLE_HUSB = 1
    const val ROLE_WIFE = 2
    const val ROLE_CHILD = 3
    const val ROLE_ADOPTED_CHILD = 4

    val LINK_INDI_FAM = link("INDI", "FAM", int("seq"), int("roletype"), text("gcPEDI"), text("gcSTAT"))

    val LINK_INDI_EVEN = link("INDI", "EVEN")
    val LINK_INDI_CIT = link("INDI", "CIT")
    val LINK_INDI_NOTE = link("INDI", "NOTE")
    val LINK_INDI_OBJE = link("INDI", "OBJE")
    val LINK_INDI_REFN = link("INDI", "REFN")
    val LINK_INDI_OTHER = link("INDI", "OTHER")

    val LINK_FAM_EVEN = link("FAM", "EVEN")
    val LINK_FAM_CIT = link("FAM", "CIT")
    val LINK_FAM_NOTE = link("FAM", "NOTE")
    val LINK_FAM_OBJE = link("FAM", "OBJE")
    val LINK_FAM_REFN = link("FAM", "REFN")

    /** `code` is 'PLAC' or 'ADDR' when the note/citation belongs to the place or address of the event. */
    val LINK_EVEN_CIT = link("EVEN", "CIT", text("code"))
    val LINK_EVEN_NOTE = link("EVEN", "NOTE", text("code"))
    val LINK_EVEN_OBJE = link("EVEN", "OBJE")
    val LINK_EVEN_ADDR = link("EVEN", "ADDR")
    val LINK_EVEN_OTHER = link("EVEN", "OTHER")

    val LINK_NAME_CIT = link("NAME", "CIT")
    val LINK_NAME_NOTE = link("NAME", "NOTE")
    val LINK_NOTE_CIT = link("NOTE", "CIT")
    val LINK_NOTE_REFN = link("NOTE", "REFN")
    val LINK_ASSO_NOTE = link("ASSO", "NOTE")
    val LINK_ASSO_CIT = link("ASSO", "CIT")
    val LINK_OBJE_NOTE = link("OBJE", "NOTE")
    val LINK_OBJE_CIT = link("OBJE", "CIT")
    val LINK_OBJE_REFN = link("OBJE", "REFN")
    val LINK_CIT_OBJE = link("CIT", "OBJE")
    val LINK_CIT_NOTE = link("CIT", "NOTE")
    val LINK_SOUR_NOTE = link("SOUR", "NOTE")
    val LINK_SOUR_OBJE = link("SOUR", "OBJE")
    val LINK_SOUR_REFN = link("SOUR", "REFN")
    val LINK_REPO_NOTE = link("REPO", "NOTE")
    val LINK_REPO_ADDR = link("REPO", "ADDR")
    val LINK_REPO_REFN = link("REPO", "REFN")
    val LINK_REPO_OTHER = link("REPO", "OTHER")
    val LINK_RCIT_NOTE = link("RCIT", "NOTE")

    /** Note on a FAMS/FAMC link: indifam_id refers to link_INDI_FAM.id */
    val LINK_INDIFAM_NOTE = link("INDIFAM", "NOTE")

    val tables: List<Table> = listOf(
        HEAD, INDI, FAM, LINK_INDI_FAM, EVEN, SOUR, NAME, NOTE, OBJE,
        LINK_INDI_EVEN, LINK_INDI_CIT, LINK_INDI_NOTE, LINK_INDI_OBJE,
        LINK_FAM_EVEN, LINK_FAM_CIT, LINK_FAM_NOTE, LINK_FAM_OBJE,
        LINK_EVEN_CIT, LINK_EVEN_NOTE, LINK_NAME_CIT, LINK_NAME_NOTE, LINK_NOTE_CIT,
        NOT_SUPPORTED, CIT, ADDR, REFN, LINK_INDI_REFN,
        ASSO, LINK_ASSO_NOTE, LINK_ASSO_CIT, LINK_OBJE_NOTE, LINK_EVEN_OBJE, LINK_CIT_OBJE,
        LINK_CIT_NOTE, LINK_SOUR_NOTE, OTHER, LINK_SOUR_OBJE,
        REPO, LINK_REPO_NOTE, RCIT, LINK_RCIT_NOTE,
        LINK_EVEN_ADDR, LINK_REPO_ADDR, LINK_INDIFAM_NOTE,
        LINK_FAM_REFN, LINK_SOUR_REFN, LINK_OBJE_REFN, LINK_NOTE_REFN, LINK_REPO_REFN,
        LINK_INDI_OTHER, LINK_EVEN_OTHER, LINK_REPO_OTHER, LINK_OBJE_CIT, EVEN_REC,
    )

    /** DDL statements creating the complete schema. */
    fun createStatements(): List<String> =
        tables.map { it.createSql() } + tables.flatMap { it.indexSql() }
}
