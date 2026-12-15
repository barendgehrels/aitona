package org.barend.aitona.person

import kotlinx.serialization.Serializable

// Sources and repositories (the Studio, a user with EDIT), as in the Delphi version:
//   POST /source             with SourceRequest: one source with all its fields (SourceDetails)
//   POST /source/save        with SourceEdit: a new source (no id), or a change; the answer is SourceDetails
//   POST /source/delete      with SourceRequest: refused while it is cited
//   POST /repositories       (no body): all repositories (RepositoriesResponse)
//   POST /repository/save    with RepositoryEdit: a new repository (no id), or a change; the answer is RepositorySummary
//   POST /repository/delete  with RepositoryRequest: refused while a source names it
// The recorded events of a source and the repositories it is in go as the names do: a row with an
// id keeps it (and its notes), one without is added, one left out is removed.

const val PATH_SOURCE = "source"
const val PATH_SOURCE_SAVE = "source/save"
const val PATH_SOURCE_DELETE = "source/delete"
const val PATH_REPOSITORIES = "repositories"
const val PATH_REPOSITORY_SAVE = "repository/save"
const val PATH_REPOSITORY_DELETE = "repository/delete"

/** The longest one-line field of a source or a repository: abbreviation, event, call number, name, … */
const val MAX_SOURCE_LINE_LENGTH = 250

/** The longest title, author, publication or text of a source */
const val MAX_SOURCE_TEXT_LENGTH = 10_000

/** The media types of GEDCOM 5.5.1 (SOURCE_MEDIA_TYPE); any other value is allowed too */
val SOURCE_MEDIA_TYPES: List<String> = listOf(
    "audio", "book", "card", "electronic", "fiche", "film", "magazine", "manuscript", "map", "newspaper", "photo", "tombstone", "video",
)

@Serializable
data class SourceRequest(val id: Int)

/** Events that a source records (GEDCOM SOUR.DATA.EVEN): "BIRT, DEAT", with the period and the place */
@Serializable
data class RecordedEvent(
    /** The row; null for a new one */
    val id: Int? = null,
    val events: String = "",
    val date: String = "",
    val place: String = "",
)

/** A repository in which the source is (GEDCOM SOUR.REPO), with the call number and the media type there */
@Serializable
data class SourceRepository(
    /** The row (gc_RCIT); null for a new one */
    val id: Int? = null,
    val repository: Int = 0,
    val callNumber: String = "",
    /** One of [SOURCE_MEDIA_TYPES], a value of one's own, or empty */
    val mediaType: String = "",
)

@Serializable
data class SourceDetails(
    val id: Int,
    val abbreviation: String? = null,
    val title: String? = null,
    val author: String? = null,
    val publication: String? = null,
    val text: String? = null,
    val events: List<RecordedEvent> = emptyList(),
    val repositories: List<SourceRepository> = emptyList(),
    /** How often it is cited: it can only be deleted when never */
    val citations: Int = 0,
)

/** A source as the editor gives it; [id] null for a new one */
@Serializable
data class SourceEdit(
    val id: Int? = null,
    val abbreviation: String = "",
    val title: String = "",
    val author: String = "",
    val publication: String = "",
    val text: String = "",
    val events: List<RecordedEvent> = emptyList(),
    val repositories: List<SourceRepository> = emptyList(),
)

@Serializable
data class RepositoryRequest(val id: Int)

@Serializable
data class RepositorySummary(
    val id: Int,
    val name: String? = null,
    /** The address lines, the city and the country of its (first) address */
    val address: String? = null,
    val city: String? = null,
    val country: String? = null,
    /** How many sources name it: it can only be deleted when none */
    val sources: Int = 0,
)

@Serializable
data class RepositoriesResponse(val repositories: List<RepositorySummary>)

/** A repository as the editor gives it; [id] null for a new one */
@Serializable
data class RepositoryEdit(
    val id: Int? = null,
    val name: String = "",
    /** The street and the other lines before the city; may hold new lines */
    val address: String = "",
    val city: String = "",
    val country: String = "",
)

private fun isLine(text: String) = text.trim().let { it.length <= MAX_SOURCE_LINE_LENGTH && it.none { c -> c < ' ' } }

private fun isText(text: String) = text.trim().length <= MAX_SOURCE_TEXT_LENGTH

/** Why [source] cannot be saved; null when it can */
fun sourceProblem(source: SourceEdit): EditProblem? {
    val ids = source.events.mapNotNull { it.id } + source.repositories.mapNotNull { it.id }
    return when {
        source.title.isBlank() && source.abbreviation.isBlank() -> EditProblem.SOURCE_NO_TITLE
        !isLine(source.abbreviation) -> EditProblem.SOURCE_LINE_INVALID
        listOf(source.title, source.author, source.publication, source.text).any { !isText(it) } -> EditProblem.SOURCE_TEXT_TOO_LONG
        source.events.any { it.events.isBlank() } -> EditProblem.SOURCE_EVENT_EMPTY
        source.events.any { !isLine(it.events) || !isLine(it.date) || !isLine(it.place) } -> EditProblem.SOURCE_LINE_INVALID
        source.repositories.any { it.repository <= 0 } -> EditProblem.SOURCE_NO_REPOSITORY
        source.repositories.any { !isLine(it.callNumber) || !isLine(it.mediaType) } -> EditProblem.SOURCE_LINE_INVALID
        ids.size != ids.toSet().size -> EditProblem.SOURCE_ROW_TWICE
        else -> null
    }
}

/** Why [repository] cannot be saved; null when it can */
fun repositoryProblem(repository: RepositoryEdit): EditProblem? = when {
    repository.name.isBlank() -> EditProblem.REPOSITORY_NO_NAME
    !isLine(repository.name) || !isLine(repository.city) || !isLine(repository.country) -> EditProblem.SOURCE_LINE_INVALID
    repository.address.trim().length > MAX_SOURCE_LINE_LENGTH * 4 -> EditProblem.SOURCE_LINE_INVALID
    else -> null
}
