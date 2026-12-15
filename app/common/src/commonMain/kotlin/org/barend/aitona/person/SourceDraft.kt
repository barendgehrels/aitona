package org.barend.aitona.person

import org.barend.aitona.foundation.UiText

/** A recorded event in the editor; [key] identifies the row while rows come and go */
data class DraftRecordedEvent(val key: Int, val event: RecordedEvent)

/** A repository of the source in the editor; [key] identifies the row */
data class DraftSourceRepository(val key: Int, val repository: SourceRepository)

/** A source while it is edited: a new one, or one loaded with all its fields */
data class SourceDraft(
    val id: Int? = null,
    val abbreviation: String = "",
    val title: String = "",
    val author: String = "",
    val publication: String = "",
    val text: String = "",
    val events: List<DraftRecordedEvent> = emptyList(),
    val repositories: List<DraftSourceRepository> = emptyList(),
    /** How often it is cited: deleting is only possible when never */
    val citations: Int = 0,
    /** Delete was pressed once: the editor asks to confirm */
    val confirmingDelete: Boolean = false,
    private val nextKey: Int = 0,
    private val original: SourceEdit? = null,
) {
    val isNew: Boolean get() = id == null

    val edit: SourceEdit
        get() = SourceEdit(
            id, abbreviation, title, author, publication, text,
            events.map { it.event }, repositories.map { it.repository },
        )

    /** Null when it can be saved */
    val problem: UiText? get() = sourceProblem(edit)?.text()

    val isChanged: Boolean get() = original == null || edit.normalized() != original.normalized()

    val canDelete: Boolean get() = !isNew && citations == 0

    fun addEvent() = copy(events = events + DraftRecordedEvent(nextKey, RecordedEvent()), nextKey = nextKey + 1)

    fun changeEvent(key: Int, change: (RecordedEvent) -> RecordedEvent) =
        copy(events = events.map { if (it.key == key) it.copy(event = change(it.event)) else it })

    fun removeEvent(key: Int) = copy(events = events.filter { it.key != key })

    fun addRepository(repository: Int = 0) =
        copy(repositories = repositories + DraftSourceRepository(nextKey, SourceRepository(repository = repository)), nextKey = nextKey + 1)

    fun changeRepository(key: Int, change: (SourceRepository) -> SourceRepository) =
        copy(repositories = repositories.map { if (it.key == key) it.copy(repository = change(it.repository)) else it })

    fun removeRepository(key: Int) = copy(repositories = repositories.filter { it.key != key })

    companion object {
        fun of(details: SourceDetails): SourceDraft {
            val events = details.events.mapIndexed { index, event -> DraftRecordedEvent(index, event) }
            val repositories = details.repositories.mapIndexed { index, repository -> DraftSourceRepository(events.size + index, repository) }
            val draft = SourceDraft(
                details.id, details.abbreviation.orEmpty(), details.title.orEmpty(), details.author.orEmpty(),
                details.publication.orEmpty(), details.text.orEmpty(), events, repositories, details.citations,
                nextKey = events.size + repositories.size,
            )
            return draft.copy(original = draft.edit)
        }
    }
}

private fun SourceEdit.normalized() = copy(
    abbreviation = abbreviation.trim(), title = title.trim(), author = author.trim(), publication = publication.trim(), text = text.trim(),
    events = events.map { it.copy(events = it.events.trim(), date = it.date.trim(), place = it.place.trim()) },
    repositories = repositories.map { it.copy(callNumber = it.callNumber.trim(), mediaType = it.mediaType.trim()) },
)

/** A repository while it is edited; [forRow]: the row of the source editor that gets it, once saved */
data class RepositoryDraft(
    val id: Int? = null,
    val name: String = "",
    val address: String = "",
    val city: String = "",
    val country: String = "",
    /** How many sources name it: deleting is only possible when none */
    val sources: Int = 0,
    val forRow: Int? = null,
    val confirmingDelete: Boolean = false,
    private val original: RepositoryEdit? = null,
) {
    val edit: RepositoryEdit get() = RepositoryEdit(id, name, address, city, country)

    val problem: UiText? get() = repositoryProblem(edit)?.text()

    val isChanged: Boolean
        get() = original == null || edit.copy(name = name.trim(), address = address.trim(), city = city.trim(), country = country.trim()) != original

    val canDelete: Boolean get() = id != null && sources == 0

    companion object {
        fun of(summary: RepositorySummary): RepositoryDraft {
            val draft = RepositoryDraft(
                summary.id, summary.name.orEmpty(), summary.address.orEmpty(), summary.city.orEmpty(), summary.country.orEmpty(), summary.sources,
            )
            return draft.copy(original = draft.edit)
        }
    }
}

/** A repository in words: its name, with its city */
fun repositoryText(repository: RepositorySummary): String {
    val name = repository.name?.takeIf { it.isNotBlank() } ?: "#${repository.id}"
    val city = repository.city?.takeIf { it.isNotBlank() }
    return if (city != null) "$name ($city)" else name
}
