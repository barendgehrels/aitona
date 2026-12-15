package org.barend.aitona.importer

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

/** What happens to a row when the row it refers to is deleted */
enum class OnDelete(val sql: String) {
    CASCADE("CASCADE"),
    SET_NULL("SET NULL"),

    /** The row referred to can't be deleted while this one refers to it */
    RESTRICT("RESTRICT"),

    /** As RESTRICT, but checked at the end of the statement, so a cascade may delete this row first */
    NO_ACTION("NO ACTION"),
}

/** A foreign key: the column refers to `id` of [table] */
class Reference(val table: String, val onDelete: OnDelete)

/**
 * [since]: the migration that adds the column (SqlExport.migrations). A column of a later migration
 * comes after the common columns, as ALTER TABLE ADD COLUMN puts it there. [droppedIn]: the
 * migration that drops it again, if any; the column is kept here for the migrations before it.
 */
class Column(
    val name: String,
    val type: ColumnType,
    val references: Reference? = null,
    val since: Int = 1,
    val droppedIn: Int? = null,
) {
    /** Whether the column exists after migration [migration] */
    fun existsAfter(migration: Int): Boolean = since <= migration && (droppedIn == null || droppedIn > migration)
}

/**
 * A table. [imported]: filled by the importer from GEDCOM, with the common columns `mark_tag` and
 * `gcCHAN`; else one of the program's own tables (`ai_`), which no import touches. Every table
 * has `id INTEGER PRIMARY KEY AUTOINCREMENT`, so an id is never handed out twice; every column
 * that refers to a row has an index (see docs/SCHEMA.md). [unique]: a column, or several as "a, b".
 */
class Table(
    val name: String,
    columns: List<Column>,
    indexed: List<String> = emptyList(),
    val unique: List<String> = emptyList(),
    val imported: Boolean = true,
    /** The migration that creates the table (SqlExport.migrations) */
    val since: Int = 1,
) {
    /** All columns, starting with `id`, for an imported table ending with the common columns. */
    val columns: List<Column> = buildList {
        add(Column("id", ColumnType.INTEGER))
        addAll(columns.filter { it.since == 1 })
        if (imported) {
            add(Column(COLUMN_MARK_TAG, ColumnType.TEXT))
            add(Column(COLUMN_CHAN, ColumnType.TEXT))
        }
        addAll(columns.filter { it.since > 1 }.sortedBy { it.since })
    }

    /** The columns that refer to another row */
    val references: List<Column> = this.columns.filter { it.references != null }

    /** The columns with an index: the ones asked for, and the references */
    val indexed: List<String> = (indexed + references.map { it.name }).distinct().filter { it !in unique }

    private val byLowerName = this.columns.associateBy { it.name.lowercase() }

    /** Resolves a column name case-insensitively (Access was case-insensitive, and so is SQLite). */
    fun column(name: String): Column =
        byLowerName[name.lowercase()] ?: throw IllegalArgumentException("Table ${this.name} has no column '$name'")

    /** [upTo]: only the columns of that migration and before */
    fun createSql(upTo: Int = Int.MAX_VALUE): String =
        "CREATE TABLE IF NOT EXISTS $name (" +
            columns.filter { it.existsAfter(upTo) }.joinToString(", ") { c ->
                val reference = c.references?.let { " REFERENCES ${it.table}(id) ON DELETE ${it.onDelete.sql}" }.orEmpty()
                if (c.name == "id") "id INTEGER PRIMARY KEY AUTOINCREMENT" else "${c.name} ${c.type.sql}$reference"
            } + ")"

    fun indexSql(): List<String> =
        unique.map { "CREATE UNIQUE INDEX IF NOT EXISTS idx_${name}_${it.replace(", ", "_")} ON $name($it)" } +
            indexed.map { "CREATE INDEX IF NOT EXISTS idx_${name}_${it.replace(", ", "_")} ON $name($it)" }
}

const val COLUMN_MARK_TAG = "mark_tag"
const val COLUMN_CHAN = "gcCHAN"

/**
 * Where a record is used, or not (GEDCOM _USE): "fan, -family", see core's UseIn.kt. In gc_INDI,
 * gc_NAME, gc_EVEN and gc_NOTE.
 */
const val COLUMN_USE_IN = "use_in"

/**
 * 1 for a name or an event that is known to be wrong: kept, to show that it was looked at, but
 * not used for the tree and the charts; in GEDCOM the custom tag _WRONG Y
 */
const val COLUMN_IS_WRONG = "is_wrong"

private fun int(name: String, since: Int = 1, droppedIn: Int? = null) = Column(name, ColumnType.INTEGER, since = since, droppedIn = droppedIn)
private fun text(name: String, since: Int = 1, droppedIn: Int? = null) = Column(name, ColumnType.TEXT, since = since, droppedIn = droppedIn)
private fun real(name: String, since: Int = 1) = Column(name, ColumnType.REAL, since = since)
private fun blob(name: String) = Column(name, ColumnType.BLOB)
private fun ref(name: String, table: String, onDelete: OnDelete = OnDelete.CASCADE) =
    Column(name, ColumnType.INTEGER, Reference(table, onDelete))

/** The table of a record type of a link table: gc_<RECORD>, or link_INDI_FAM for INDIFAM */
private fun recordTable(record: String) = if (record == "INDIFAM") "link_INDI_FAM" else "gc_$record"

/**
 * The records that always belong to exactly one owner, through a link table: when the link goes,
 * the record goes too, by a trigger (Schema.triggers).
 */
private val OWNED_RECORDS = setOf("EVEN", "CIT", "ADDR", "REFN", "OTHER")

/**
 * Link table `link_<A>_<B>`, with the columns `<a>_id` and `<b>_id`; a link goes when its owner
 * (A) is deleted, or B. But an owned record (B in [OWNED_RECORDS]) can't be deleted while it is
 * linked: its link goes, and the trigger deletes it. Else D1 refuses the deletes: the trigger and
 * the cascade back to the links would nest deeper than the 10 levels D1 allows.
 */
private fun link(a: String, b: String, vararg extra: Column): Table {
    val first = "${a.lowercase()}_id"
    val second = "${b.lowercase()}_id"
    val onDelete = if (b in OWNED_RECORDS) OnDelete.NO_ACTION else OnDelete.CASCADE
    val order = if (b in ORDERED_RECORDS) listOf(int(COLUMN_SEQ, since = 2)) else emptyList()
    return Table("link_${a}_$b", listOf(ref(first, recordTable(a)), ref(second, recordTable(b), onDelete)) + extra + order)
}

/** The records whose links have an order of their own: `seq`, per owner, from 1 */
private val ORDERED_RECORDS = setOf("NOTE", "CIT")

const val COLUMN_SEQ = "seq"

object Schema {
    val HEAD = Table("gc_HEAD", listOf(int("line"), int("gcLevel"), text("code"), text("contents")))
    val NOT_SUPPORTED = Table("not_supported", listOf(int("line"), int("gcLevel"), text("code"), text("contents")))

    val INDI = Table(
        "gc_INDI",
        listOf(text("xref_id"), text("gcRIN"), text("gcSEX"), text("gcRESN"), text("gcRFN"), text("gcAFN"), text(COLUMN_USE_IN, since = 4)),
    )
    val FAM = Table("gc_FAM", listOf(text("xref_id"), text("gcRIN")))
    val EVEN = Table(
        "gc_EVEN",
        listOf(
            text("code"), text("attribute"), text("gcDate"), text("sort_date"), text("sort_date2"),
            text("gcAge"), text("gcPLAC"), text("gcFORM"), real("gcLATI"), real("gcLONG"),
            text("gcTYPE"), text("gcCAUS"), text("gcAGNC"), text("gcSTAT"), text("gcRESN"), text("gcTEMP"),
            text("HUSB_AGE"), text("WIFE_AGE"), ref("FAMC_FAM_ID", "gc_FAM", OnDelete.SET_NULL), text("gcADOP"),
            text(COLUMN_USE_IN, since = 4),
            int(COLUMN_IS_WRONG, since = 8),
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
            ref("indi_id", "gc_INDI"), text("code"), int("seq"), text("gcName"), text("gcGIVN"), text("gcSURN"),
            text("gcNPFX"), text("gcNSFX"), text("gcNICK"), text("gcSPFX"), text("searchname"),
            // GEDCOM NAME.TYPE: birth, aka, immigrant, maiden, married, or a value of one's own
            text("gcTYPE", since = 2),
            text(COLUMN_USE_IN, since = 4),
            int(COLUMN_IS_WRONG, since = 8),
        ),
        indexed = listOf("indi_id"),
    )
    val NOTE = Table("gc_NOTE", listOf(text("xref_id"), text("gcNote"), text("notetype"), text(COLUMN_USE_IN, since = 4)))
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
            ref("sour_id", "gc_SOUR", OnDelete.RESTRICT), text("gcPAGE"), text("gcQUAY"), text("gcTEXT"), text("gcEVEN"),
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
        listOf(ref("indi_id", "gc_INDI"), ref("indi_id_2", "gc_INDI"), int("seq"), text("gcRela")),
        indexed = listOf("indi_id"),
    )
    val OTHER = Table("gc_OTHER", listOf(text("code"), text("contents")))
    val REPO = Table("gc_REPO", listOf(text("xref_id"), text("gcNAME"), text("gcRIN")))
    val RCIT = Table(
        "gc_RCIT",
        listOf(ref("sour_id", "gc_SOUR"), ref("repo_id", "gc_REPO", OnDelete.RESTRICT), text("gcCALN"), text("gcMEDI")),
        indexed = listOf("sour_id"),
    )
    val EVEN_REC = Table(
        "gc_EVEN_REC",
        listOf(ref("sour_id", "gc_SOUR"), text("gcEVEN"), text("gcDATE"), text("gcPLAC")),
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
    /**
     * is_portrait: 1 for the individual's portrait (GEDCOM _PRIM Y), at most one per individual.
     * crop_x, crop_y, crop_w, crop_h: the part of the image that is the portrait, relative to its
     * width and height (0..1, as the arrows; GEDCOM _CROP, in percent); null for the whole image.
     */
    val LINK_INDI_OBJE = link(
        "INDI", "OBJE",
        int("is_portrait", since = 3),
        real("crop_x", since = 3), real("crop_y", since = 3), real("crop_w", since = 3), real("crop_h", since = 3),
    )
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

    /** All imported tables, a table after the ones it refers to (the order of the inserts) */
    val tables: List<Table> = listOf(
        HEAD, NOT_SUPPORTED,
        INDI, FAM, SOUR, REPO, NOTE, OBJE,
        EVEN, NAME, CIT, ADDR, REFN, OTHER, ASSO, RCIT, EVEN_REC,
        LINK_INDI_FAM,
        LINK_INDI_EVEN, LINK_INDI_CIT, LINK_INDI_NOTE, LINK_INDI_OBJE, LINK_INDI_REFN, LINK_INDI_OTHER,
        LINK_FAM_EVEN, LINK_FAM_CIT, LINK_FAM_NOTE, LINK_FAM_OBJE, LINK_FAM_REFN,
        LINK_EVEN_CIT, LINK_EVEN_NOTE, LINK_EVEN_OBJE, LINK_EVEN_ADDR, LINK_EVEN_OTHER,
        LINK_NAME_CIT, LINK_NAME_NOTE, LINK_NOTE_CIT, LINK_NOTE_REFN,
        LINK_ASSO_NOTE, LINK_ASSO_CIT, LINK_OBJE_NOTE, LINK_OBJE_CIT, LINK_OBJE_REFN,
        LINK_CIT_OBJE, LINK_CIT_NOTE, LINK_SOUR_NOTE, LINK_SOUR_OBJE, LINK_SOUR_REFN,
        LINK_REPO_NOTE, LINK_REPO_ADDR, LINK_REPO_REFN, LINK_REPO_OTHER, LINK_RCIT_NOTE,
        LINK_INDIFAM_NOTE,
    )

    /**
     * The records that always belong to exactly one owner, through a link table: when the link
     * goes, the record goes too (a trigger per link table). Notes and objects may be shared, so
     * they stay, unused (see docs/SCHEMA.md).
     */
    val OWNED: List<Table> = listOf(EVEN, CIT, ADDR, REFN, OTHER)

    init {
        check(OWNED.map { it.name.removePrefix("gc_") }.toSet() == OWNED_RECORDS)
    }

    /** The triggers that delete an owned record with its link, for the link tables of [of] */
    fun triggers(of: List<Table> = tables): List<String> = of.mapNotNull { link ->
        val owned = link.references.getOrNull(1)?.takeIf { link.name.startsWith("link_") } ?: return@mapNotNull null
        val target = owned.references!!.table
        if (OWNED.none { it.name == target }) return@mapNotNull null
        "CREATE TRIGGER IF NOT EXISTS ${link.name}_deleted AFTER DELETE ON ${link.name} " +
            "BEGIN DELETE FROM $target WHERE id = OLD.${owned.name}; END"
    }

    // The program's own tables (ai_, for Aitona; gnlg_ in the Delphi version, for Genealogio).
    // Lower snake_case columns, no mark_tag or gcCHAN; never emptied by an import.

    /**
     * A media file: an OBJE file (by its path, as gc_OBJE.gcFILE writes it) or another document,
     * stored in R2. The original under r2_key; for an image also a WebP of at most 1024 px under
     * display_key. sha256: of the original, so an unchanged file is not uploaded again.
     */
    val MEDIA = Table(
        "ai_media",
        listOf(
            text("file"), text("r2_key"), text("display_key"), text("content_type"), int("byte_count"),
            int("width"), int("height"), text("sha256"), text("audience"),
        ),
        indexed = listOf("sha256"),
        unique = listOf("file"),
        imported = false,
    )

    /**
     * The users, by invite only (docs/ACCOUNTS-PLAN.md). email in lower case; password_hash NULL
     * until they chose a password, else "pbkdf2-sha256$<iterations>$<salt>$<hash>". may_edit,
     * may_upload_media, is_admin: 0 or 1. status: invited, active, blocked. Times in ISO 8601
     * (UTC); last_login_at is updated on every login and refresh. tokens_valid_after: Unix seconds,
     * set by a new password; access tokens issued before it are refused.
     */
    val USERS = Table(
        "ai_users",
        listOf(
            text("email"), text("name"), text("password_hash"),
            int("may_edit"), int("may_upload_media"), int("is_admin"), text("status"),
            ref("invited_by", "ai_users", OnDelete.SET_NULL),
            text("created_at"), text("activated_at"), text("last_login_at"), int("tokens_valid_after"),
            ref("indi_id", "gc_INDI", OnDelete.SET_NULL),
            // The language of their emails ("nl"); null for the default
            text("language", since = 2),
            // The lock after wrong passwords per account, replaced in 0007 by one per network (LOGIN_FAILURES)
            int("failed_logins", since = 6, droppedIn = 7), text("locked_until", since = 6, droppedIn = 7),
        ),
        unique = listOf("email"),
        imported = false,
    )

    /**
     * A logged-in device. Its refresh token is "<id>.<secret>": token_hash is the SHA-256 of the
     * current secret, previous_hash of the one before (a retry within a minute, else a sign of
     * theft); rotated_at: when token_hash last changed. The session ends at expires_at, which
     * each refresh moves forward.
     */
    val SESSIONS = Table(
        "ai_sessions",
        listOf(
            ref("user_id", "ai_users"), text("token_hash"), text("previous_hash"), text("rotated_at"),
            text("created_at"), text("expires_at"),
        ),
        indexed = listOf("user_id", "expires_at"),
        unique = listOf("token_hash"),
        imported = false,
    )

    /**
     * The token of the link in an invite or password email, at most one per user. purpose:
     * invite or reset. token_hash: SHA-256 of the token in the link.
     */
    val PASSWORD_TOKENS = Table(
        "ai_password_tokens",
        listOf(ref("user_id", "ai_users"), text("purpose"), text("token_hash"), text("created_at"), text("expires_at")),
        unique = listOf("token_hash", "user_id"),
        imported = false,
    )

    /**
     * An arrow on an image (gc_OBJE) to an individual on it, at most one per individual per image,
     * as gnlg_arrow in the Delphi version. pos_x, pos_y: the point the arrow points to, relative to
     * the width and height of the image (0..1), so it doesn't depend on the size it is shown in.
     */
    val ARROWS = Table(
        "ai_arrow",
        listOf(ref("indi_id", "gc_INDI"), ref("obje_id", "gc_OBJE"), real("pos_x"), real("pos_y")),
        unique = listOf("obje_id, indi_id"),
        imported = false,
    )

    /**
     * A token for uploading media with the CLI, instead of logging in: valid for a few hours, and
     * on every request only while its user may upload. token_hash: SHA-256 of the token.
     */
    val UPLOAD_TOKENS = Table(
        "ai_upload_tokens",
        listOf(ref("user_id", "ai_users"), text("token_hash"), text("created_at"), text("expires_at")),
        unique = listOf("token_hash"),
        imported = false,
        since = 2,
    )

    /**
     * Who changed what, and when: one row per changed record, appended in the same transaction as
     * the change; an import adds one row. user_id: of ai_users, without a reference, so the row
     * keeps it when the user is deleted; NULL when unknown. at: ISO 8601 (UTC). action: insert,
     * update or delete (of the record, or of the part the detail names), or import. table_name
     * and record_id: the changed record (record_id NULL for an import). detail: what changed,
     * such as the field names ("given, surname"), or the part ("link to individual 12").
     */
    val EDIT_HISTORY = Table(
        "ai_edit_history",
        listOf(int("user_id"), text("at"), text("action"), text("table_name"), int("record_id"), text("detail")),
        indexed = listOf("table_name, record_id", "user_id"),
        imported = false,
        since = 5,
    )

    /**
     * Wrong passwords of a user from one network (an IPv4 address, or an IPv6 /64), since the last
     * good one from there, and until when (ISO) logging in from there is refused. Per network, so
     * that someone guessing locks out only themselves, not the member. A new password by email
     * removes the user's rows.
     */
    val LOGIN_FAILURES = Table(
        "ai_login_failures",
        listOf(ref("user_id", "ai_users"), text("network"), int("failures"), text("locked_until"), text("updated_at")),
        unique = listOf("user_id, network"),
        imported = false,
        since = 7,
    )

    val programTables: List<Table> =
        listOf(MEDIA, USERS, SESSIONS, PASSWORD_TOKENS, ARROWS, UPLOAD_TOKENS, EDIT_HISTORY, LOGIN_FAILURES)

    /** An individual's arrow on an image goes when they are no longer linked to it */
    private val ARROW_TRIGGER =
        "CREATE TRIGGER IF NOT EXISTS ${LINK_INDI_OBJE.name}_arrow AFTER DELETE ON ${LINK_INDI_OBJE.name} " +
            "BEGIN DELETE FROM ${ARROWS.name} WHERE indi_id = OLD.indi_id AND obje_id = OLD.obje_id; END"

    /** The link tables with an order of their own (`seq` per owner), apart from link_INDI_FAM */
    val orderedLinks: List<Table> get() = tables.filter { t -> t.name.startsWith("link_") && t != LINK_INDI_FAM && t.columns.any { it.name == COLUMN_SEQ } }

    /** DDL statements creating [of] (all tables, by default). */
    fun createStatements(of: List<Table> = tables + programTables, upTo: Int = Int.MAX_VALUE): List<String> =
        of.map { it.createSql(upTo) } + of.flatMap { it.indexSql() } + triggers(of) +
            listOfNotNull(ARROW_TRIGGER.takeIf { ARROWS in of && LINK_INDI_OBJE in of })
}
