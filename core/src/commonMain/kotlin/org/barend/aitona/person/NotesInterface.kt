package org.barend.aitona.person

import kotlinx.serialization.Serializable

// Changing the notes of an individual (the Studio, a user with EDIT), one at a time:
//   POST /person/note         with NoteRequest: a new note (no id), or a change of one
//   POST /person/note/delete  with DeleteNoteRequest
//   POST /person/note/move    with MoveNoteRequest: one place up or down among its owner's notes
// The answer is the individual's new PersonResponse. A note belongs to the individual, to one of
// the families in which they are husband or wife, to one of their names, to one of their (or
// those families') events, or to one of their images or files: the request says which (family,
// name, event, media; none for the individual). A note that is also used elsewhere (a NOTE record of GEDCOM) changes there too;
// deleting it here only unlinks it.

const val PATH_PERSON_NOTE = "person/note"
const val PATH_PERSON_NOTE_DELETE = "person/note/delete"
const val PATH_PERSON_NOTE_MOVE = "person/note/move"

/** The longest note; the longest of the Delphi era is some 7,000 characters */
const val MAX_NOTE_LENGTH = 50_000

@Serializable
data class NoteRequest(
    /** The individual whose details are shown: the answer is theirs */
    val individual: Int,
    val note: NoteEdit,
)

@Serializable
data class DeleteNoteRequest(
    val individual: Int,
    val note: Int,
    val family: Int? = null,
    val name: Int? = null,
    val event: Int? = null,
    val media: Int? = null,
)

/** [up]: one place up (earlier), else down; among the notes of the same owner */
@Serializable
data class MoveNoteRequest(
    val individual: Int,
    val note: Int,
    val up: Boolean,
    val family: Int? = null,
    val name: Int? = null,
    val event: Int? = null,
    val media: Int? = null,
)

@Serializable
data class NoteEdit(
    /** Null for a new note */
    val id: Int? = null,
    /** The owner, when not the individual: a family in which they are a partner, */
    val family: Int? = null,
    /** Lines separated by newlines */
    val text: String,
    /** … one of their names, */
    val name: Int? = null,
    /** … or one of their events (or of those families) */
    val event: Int? = null,
    /** … or one of their images or files */
    val media: Int? = null,
    /** Where it is used, or not: "fan, -family" (see UseIn.kt); null leaves it as it is, empty clears it */
    val useIn: String? = null,
)

/** The text as it is stored: Unix line ends, no trailing spaces per line, no empty lines around it */
fun normalizedNoteText(text: String): String =
    text.replace("\r\n", "\n").replace('\r', '\n').lines().joinToString("\n") { it.trimEnd() }.trim('\n')

/** Why [note] cannot be saved; null when it can */
fun noteProblem(note: NoteEdit): EditProblem? {
    val text = normalizedNoteText(note.text)
    return when {
        text.isBlank() -> EditProblem.NOTE_EMPTY
        text.length > MAX_NOTE_LENGTH -> EditProblem.NOTE_TOO_LONG
        !isValidUseIn(parseUseIn(note.useIn)) -> EditProblem.USE_IN_INVALID
        else -> null
    }
}
