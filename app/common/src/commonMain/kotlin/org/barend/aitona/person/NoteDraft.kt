package org.barend.aitona.person

import org.barend.aitona.foundation.UiText

/**
 * One note while it is edited: a new one, or a change of one of the individual's (or of one of
 * their families). Saved, or deleted, on its own.
 */
data class NoteDraft(
    /** The individual whose details are shown */
    val individual: Int,
    /** Null for a new note */
    val id: Int?,
    /** A family note: its family; null for a note of the individual */
    val family: Int?,
    val text: String = "",
    /** The sources cited for the stored note: they go when it is deleted */
    val citations: Int = 0,
    /** Also used elsewhere: a change shows there too, deleting only unlinks it here */
    val shared: Boolean = false,
    /** Delete was pressed once: the editor asks to confirm */
    val confirmingDelete: Boolean = false,
    private val original: String? = null,
) {
    val isNew: Boolean get() = id == null

    val edit: NoteEdit get() = NoteEdit(id, family, text)

    /** Null when the note can be saved */
    val problem: UiText? get() = noteProblem(edit)?.text()

    val isChanged: Boolean get() = original == null || normalizedNoteText(text) != normalizedNoteText(original)

    companion object {
        fun new(individual: Int) = NoteDraft(individual, id = null, family = null)

        fun of(individual: Int, note: PersonNote): NoteDraft? {
            val id = note.id ?: return null
            val text = note.text.orEmpty()
            return NoteDraft(individual, id, note.family, text, note.citations, note.shared, original = text)
        }
    }
}
