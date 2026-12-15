package org.barend.aitona.person

/**
 * Whom a note belongs to: the individual (all null), one of the families in which they are a
 * partner, one of their names, one of their events (or of those families), or one of their
 * images or files.
 */
data class NoteTarget(val family: Int? = null, val name: Int? = null, val event: Int? = null, val media: Int? = null)

/** A note of the individual's details, with whom it belongs to */
data class NoteItem(val note: PersonNote, val target: NoteTarget)

/**
 * All notes of [person]: the own ones, those of the families, then those of the names and of the
 * events; each group in its order.
 */
fun allNotes(person: PersonResponse): List<NoteItem> =
    person.notes.map { NoteItem(it, NoteTarget(family = it.family)) } +
        person.names.flatMap { name -> name.id?.let { id -> name.notes.map { NoteItem(it, NoteTarget(name = id)) } }.orEmpty() } +
        person.events.flatMap { event -> event.notes.map { NoteItem(it, NoteTarget(event = event.id)) } } +
        person.media.flatMap { media -> media.notes.map { NoteItem(it, NoteTarget(media = media.id)) } }

/** Whether the note at [index] of [items] can move one place up (or down): within its own group */
fun canMove(items: List<NoteItem>, index: Int, up: Boolean): Boolean {
    val other = items.getOrNull(if (up) index - 1 else index + 1) ?: return false
    return other.target == items[index].target && items[index].note.id != null
}

/** Where a new note can go: the individual, their families, their names and their events */
fun noteTargets(person: PersonResponse, families: List<Int>): List<NoteTarget> =
    listOf(NoteTarget()) + families.map { NoteTarget(family = it) } +
        person.names.mapNotNull { it.id }.map { NoteTarget(name = it) } +
        person.events.map { NoteTarget(event = it.id) } +
        person.media.map { NoteTarget(media = it.id) }
