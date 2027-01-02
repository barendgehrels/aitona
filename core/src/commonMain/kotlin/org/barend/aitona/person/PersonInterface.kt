package org.barend.aitona.person

import kotlinx.serialization.Serializable

/** The request of POST /person: the details of one individual. */
@Serializable
data class PersonRequest(val id: Int)

/**
 * The answer of POST /person: what the tree's index (TreeResponse) leaves out. The relations
 * (parents, spouses, children) are not here: the apps take them from the tree they already have.
 */
@Serializable
data class PersonResponse(
    val id: Int,
    /** The GEDCOM cross reference, such as "@I1@" */
    val xrefId: String? = null,
    val sex: String? = null,
    /** GEDCOM RIN, RFN and AFN */
    val rin: String? = null,
    val rfn: String? = null,
    val afn: String? = null,
    /** GEDCOM RESN: "confidential", "locked" or "privacy" */
    val resn: String? = null,
    /** Where it is used, or not: "fan, -family" (see UseIn.kt); null for none */
    val useIn: String? = null,
    val refns: List<PersonRefn> = emptyList(),
    /** In order of sequence: the first is the main name */
    val names: List<PersonName> = emptyList(),
    /** Own events and those of the families in which the individual is a partner (such as MARR), by date */
    val events: List<PersonEvent> = emptyList(),
    /** Own notes and those of the families in which the individual is a partner */
    val notes: List<PersonNote> = emptyList(),
    /** The sources cited for the individual, in their order */
    val cited: List<PersonCitation> = emptyList(),
    val media: List<PersonMedia> = emptyList(),
)

@Serializable
data class PersonRefn(
    val value: String? = null,
    val type: String? = null,
    /** The row, to change the reference with POST /person/names */
    val id: Int? = null,
)

@Serializable
data class PersonName(
    /** The row, to change the name with POST /person/names */
    val id: Int? = null,
    /** NAME, or another tag (such as _AKA or _MARNM) */
    val code: String? = null,
    /** As GEDCOM writes it: "Johann Sebastian /Bach/ Sr" */
    val gedcom: String? = null,
    /** Without slashes: "Johann Sebastian Bach" */
    val name: String? = null,
    val given: String? = null,
    val surname: String? = null,
    val prefix: String? = null,
    val suffix: String? = null,
    val nickname: String? = null,
    /** GEDCOM NAME.TYPE: "maiden", "married", … (NAME_TYPES), or a value of one's own */
    val type: String? = null,
    /** Where it is used, or not: "fan, -family" (see UseIn.kt); null for none */
    val useIn: String? = null,
    /** Known to be wrong: kept, but not used for the tree and the charts, and not shown in the Viewer */
    val wrong: Boolean = false,
    /** The sources cited for this name: they go when the name is removed */
    val citations: Int = 0,
    /** Its notes, in their order */
    val notes: List<PersonNote> = emptyList(),
    /** Its citations, in their order */
    val cited: List<PersonCitation> = emptyList(),
)

@Serializable
data class PersonEvent(
    val id: Int,
    /** The GEDCOM tag: BIRT, DEAT, MARR, OCCU, EVEN, ... */
    val code: String? = null,
    /** The value of an attribute such as OCCU ("organist") */
    val attribute: String? = null,
    val date: String? = null,
    val sortDate: String? = null,
    val place: String? = null,
    val age: String? = null,
    /** GEDCOM TYPE: what an EVEN is, or a further description */
    val type: String? = null,
    val cause: String? = null,
    /** For a family event: the family, so the app can name the partner */
    val family: Int? = null,
    /** Of a family event: the age of the husband, and of the wife, at it */
    val husbandAge: String? = null,
    val wifeAge: String? = null,
    /** Known to be wrong: kept, but not used for the tree and the charts, and not shown in the Viewer */
    val wrong: Boolean = false,
    /** Where it is used, or not: "fan, -family" (see UseIn.kt); null for none */
    val useIn: String? = null,
    /** Its notes, in their order; also those on its place or address */
    val notes: List<PersonNote> = emptyList(),
    /** The sources cited for this event: they go when the event is removed */
    val citations: Int = 0,
    /** Its citations, in their order */
    val cited: List<PersonCitation> = emptyList(),
)

@Serializable
data class PersonNote(
    /** The note, to change it with POST /person/note */
    val id: Int? = null,
    val text: String? = null,
    /** Such as "Research", from notes written as "(Research):..." */
    val type: String? = null,
    /** For a note of a family */
    val family: Int? = null,
    /** Where it is used, or not: "fan, -family" (see UseIn.kt); null for none */
    val useIn: String? = null,
    /** The sources cited for this note: they go when the note is deleted */
    val citations: Int = 0,
    /** Also used elsewhere (a NOTE record): a change shows there too, deleting only unlinks it here */
    val shared: Boolean = false,
    /** Its citations, in their order */
    val cited: List<PersonCitation> = emptyList(),
)

/**
 * A multimedia object (OBJE). When its file is uploaded: [sha256] identifies it, for
 * GET /media/<sha256>/original, and, when [display] is true, GET /media/<sha256>/display.
 */
@Serializable
data class PersonMedia(
    val id: Int,
    val title: String? = null,
    val file: String? = null,
    val form: String? = null,
    /** The date of the image (GEDCOM _DATE, not standard GEDCOM): "15 MAY 1995", null for none */
    val date: String? = null,
    /** Null when the file is not uploaded */
    val sha256: String? = null,
    val contentType: String? = null,
    /** An image with a display copy (a WebP of at most 1024 px) */
    val display: Boolean = false,
    val width: Int? = null,
    val height: Int? = null,
    /** The size of the original file in bytes; null when not uploaded */
    val byteCount: Long? = null,
    /** Also linked elsewhere (an OBJE record): another title shows there too, deleting only unlinks it here */
    val shared: Boolean = false,
    /** The individuals linked to it, this one too: those with an arrow from left to right, then the others */
    val people: List<MediaPerson> = emptyList(),
    /** The individual's portrait (in the charts and the heading), at most one */
    val portrait: Boolean = false,
    /** The part of the image that is the portrait; null for the whole image */
    val crop: Crop? = null,
    /** Its notes, in their order */
    val notes: List<PersonNote> = emptyList(),
)

/**
 * A part of an image: its upper left corner [x], [y] and its width [w] and height [h], relative to
 * the width and height of the image (0..1), as the arrows.
 */
@Serializable
data class Crop(val x: Double, val y: Double, val w: Double, val h: Double) {
    val isValid: Boolean
        get() = x >= 0.0 && y >= 0.0 && w > 0.0 && h > 0.0 && x + w <= 1.0 + CROP_EPSILON && y + h <= 1.0 + CROP_EPSILON
}

/** Room for rounding in [Crop.isValid] */
private const val CROP_EPSILON = 1e-6

/**
 * An individual linked to an image, with the point of their arrow on it ([x], [y]: relative to the
 * width and height, 0..1), as in the Delphi version; null without an arrow.
 */
@Serializable
data class MediaPerson(val id: Int, val x: Double? = null, val y: Double? = null) {
    val hasArrow: Boolean get() = x != null && y != null
}
