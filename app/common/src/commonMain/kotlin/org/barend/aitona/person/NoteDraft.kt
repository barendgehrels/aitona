package org.barend.aitona.person

import org.barend.aitona.foundation.UiText

/**
 * One note while it is edited: a new one, or a change of one of the individual's (or of one of
 * their families, names or events). Saved, or deleted, on its own.
 */
data class NoteDraft(
    /** The individual whose details are shown */
    val individual: Int,
    /** Null for a new note */
    val id: Int?,
    /** Whom it belongs to */
    val target: NoteTarget,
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

    val edit: NoteEdit get() = NoteEdit(id, target.family, text, target.name, target.event, target.media)

    /** Null when the note can be saved */
    val problem: UiText? get() = noteProblem(edit)?.text()

    val isChanged: Boolean get() = original == null || normalizedNoteText(text) != normalizedNoteText(original)

    companion object {
        fun new(individual: Int, target: NoteTarget = NoteTarget()) = NoteDraft(individual, id = null, target = target)

        fun of(individual: Int, item: NoteItem): NoteDraft? {
            val note = item.note
            val id = note.id ?: return null
            val text = note.text.orEmpty()
            return NoteDraft(individual, id, item.target, text, note.citations, note.shared, original = text)
        }
    }
}
