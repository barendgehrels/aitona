package org.barend.aitona.person

import org.barend.aitona.foundation.UiText

/** Whom a citation belongs to: the individual (all null), one of their names, events or notes */
data class CitationTarget(val name: Int? = null, val event: Int? = null, val note: Int? = null)

/** A citation of the individual's details, with whom it belongs to */
data class CitationItem(val citation: PersonCitation, val target: CitationTarget)

/** All notes the individual sees, of every owner: those can cite sources too */
private fun notesOf(person: PersonResponse): List<PersonNote> = allNotes(person).map { it.note }.distinctBy { it.id }

/**
 * All citations of [person]: the individual's, then those of the names, the events and the
 * notes; each group in its order.
 */
fun allCitations(person: PersonResponse): List<CitationItem> =
    person.cited.map { CitationItem(it, CitationTarget()) } +
        person.names.flatMap { name -> name.id?.let { id -> name.cited.map { CitationItem(it, CitationTarget(name = id)) } }.orEmpty() } +
        person.events.flatMap { event -> event.cited.map { CitationItem(it, CitationTarget(event = event.id)) } } +
        notesOf(person).flatMap { note -> note.id?.let { id -> note.cited.map { CitationItem(it, CitationTarget(note = id)) } }.orEmpty() }

/** Whether the citation at [index] of [items] can move one place up (or down): within its own group */
fun canMoveCitation(items: List<CitationItem>, index: Int, up: Boolean): Boolean {
    val other = items.getOrNull(if (up) index - 1 else index + 1) ?: return false
    return other.target == items[index].target
}

/** What a new citation can belong to: the individual, their names, events and notes */
fun citationTargets(person: PersonResponse): List<CitationTarget> =
    listOf(CitationTarget()) +
        person.names.mapNotNull { it.id }.map { CitationTarget(name = it) } +
        person.events.map { CitationTarget(event = it.id) } +
        notesOf(person).mapNotNull { it.id }.map { CitationTarget(note = it) }

/** "Church book, p. 12": the source and where in it */
fun citationText(citation: PersonCitation): String =
    listOfNotNull(citation.title?.takeIf { it.isNotBlank() } ?: "?", citation.page?.takeIf { it.isNotBlank() }).joinToString(", ")

/** The first words of a note, to name it */
fun noteBeginning(note: PersonNote, length: Int = 40): String {
    val text = note.text.orEmpty().lineSequence().firstOrNull().orEmpty()
    return if (text.length <= length) text else text.take(length).trimEnd() + "…"
}

/** A citation while it is edited: a new one (of a chosen source), or a change of page and quality */
data class CitationDraft(
    val individual: Int,
    /** Null for a new citation */
    val id: Int?,
    val target: CitationTarget,
    /** The source cited; 0 while none is chosen */
    val source: Int = 0,
    val sourceTitle: String = "",
    val page: String = "",
    /** One of CITATION_QUALITIES, or empty */
    val quality: String = "",
    /** The type of event cited ("BIRT"), and the role in it ("WITN") */
    val eventType: String = "",
    val role: String = "",
    /** Delete was pressed once: the editor asks to confirm */
    val confirmingDelete: Boolean = false,
    private val original: CitationEdit? = null,
) {
    val isNew: Boolean get() = id == null

    val edit: CitationEdit get() = CitationEdit(id, source, page, quality, target.name, target.event, target.note, eventType, role)

    /** Null when the citation can be saved */
    val problem: UiText? get() = citationProblem(edit)?.text()

    val isChanged: Boolean get() = original == null || edit.copy(page = page.trim(), eventType = eventType.trim(), role = role.trim()) != original

    /** A new citation gets the source, page, quality, event and role of a copied one */
    fun pasted(copied: CitationEdit, title: String) = copy(
        source = copied.source, sourceTitle = title, page = copied.page, quality = copied.quality,
        eventType = copied.eventType, role = copied.role,
    )

    companion object {
        fun new(individual: Int) = CitationDraft(individual, id = null, target = CitationTarget())

        fun of(individual: Int, item: CitationItem): CitationDraft {
            val c = item.citation
            val draft = CitationDraft(
                individual, c.id, item.target, c.source ?: 0, c.title.orEmpty(), c.page.orEmpty(), c.quality.orEmpty(),
                c.eventType.orEmpty(), c.role.orEmpty(),
            )
            return draft.copy(original = draft.edit)
        }
    }
}

/** A source in words: its title, else its abbreviation; with the author */
fun sourceTitle(source: SourceSummary): String {
    val title = source.title?.takeIf { it.isNotBlank() } ?: source.abbreviation?.takeIf { it.isNotBlank() } ?: "#${source.id}"
    val author = source.author?.takeIf { it.isNotBlank() }
    return if (author != null) "$title ($author)" else title
}

/** The sources with every word of [query] in their title, abbreviation or author (case ignored) */
fun searchSources(sources: List<SourceSummary>, query: String): List<SourceSummary> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return sources
    return sources.filter { source ->
        val text = listOfNotNull(source.title, source.abbreviation, source.author).joinToString(" ").lowercase()
        words.all { it in text }
    }
}
