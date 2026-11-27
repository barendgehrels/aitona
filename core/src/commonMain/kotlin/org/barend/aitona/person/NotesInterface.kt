package org.barend.aitona.person

import kotlinx.serialization.Serializable

// Changing the notes of an individual (the Studio, a user with EDIT), one at a time:
//   POST /person/note         with NoteRequest: a new note (no id), or a change of one
//   POST /person/note/delete  with DeleteNoteRequest
// The answer is the individual's new PersonResponse. A note belongs to the individual, or to one
// of the families in which they are husband or wife. A note that is also used elsewhere (a NOTE
// record of GEDCOM) changes there too; deleting it here only unlinks it.

const val PATH_PERSON_NOTE = "person/note"
const val PATH_PERSON_NOTE_DELETE = "person/note/delete"

/** The longest note; the longest of the Delphi era is some 7,000 characters */
const val MAX_NOTE_LENGTH = 50_000

@Serializable
data class NoteRequest(
    /** The individual whose details are shown: the answer is theirs */
    val individual: Int,
    val note: NoteEdit,
)

@Serializable
data class DeleteNoteRequest(val individual: Int, val note: Int)

@Serializable
data class NoteEdit(
    /** Null for a new note */
    val id: Int? = null,
    /** A new family note: the family (one in which the individual is a partner); ignored for a change */
    val family: Int? = null,
    /** Lines separated by newlines */
    val text: String,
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
        else -> null
    }
}
