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
    val refns: List<PersonRefn> = emptyList(),
    /** In order of sequence: the first is the main name */
    val names: List<PersonName> = emptyList(),
    /** Own events and those of the families in which the individual is a partner (such as MARR), by date */
    val events: List<PersonEvent> = emptyList(),
    /** Own notes and those of the families in which the individual is a partner */
    val notes: List<PersonNote> = emptyList(),
    val media: List<PersonMedia> = emptyList(),
)

@Serializable
data class PersonRefn(val value: String? = null, val type: String? = null)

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
    /** The sources cited for this name: they go when the name is removed */
    val citations: Int = 0,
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
    val notes: List<String> = emptyList(),
    /** The sources cited for this event: they go when the event is removed */
    val citations: Int = 0,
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
    /** The sources cited for this note: they go when the note is deleted */
    val citations: Int = 0,
    /** Also used elsewhere (a NOTE record): a change shows there too, deleting only unlinks it here */
    val shared: Boolean = false,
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
    /** Null when the file is not uploaded */
    val sha256: String? = null,
    val contentType: String? = null,
    /** An image with a display copy (a WebP of at most 1024 px) */
    val display: Boolean = false,
    val width: Int? = null,
    val height: Int? = null,
    /** Also linked elsewhere (an OBJE record): another title shows there too, deleting only unlinks it here */
    val shared: Boolean = false,
    /** The individuals linked to it, this one too: those with an arrow from left to right, then the others */
    val people: List<MediaPerson> = emptyList(),
)

/**
 * An individual linked to an image, with the point of their arrow on it ([x], [y]: relative to the
 * width and height, 0..1), as in the Delphi version; null without an arrow.
 */
@Serializable
data class MediaPerson(val id: Int, val x: Double? = null, val y: Double? = null) {
    val hasArrow: Boolean get() = x != null && y != null
}
