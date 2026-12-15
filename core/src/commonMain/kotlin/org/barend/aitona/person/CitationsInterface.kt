package org.barend.aitona.person

import kotlinx.serialization.Serializable

// The sources and the citations of an individual (the Studio, a user with EDIT):
//   POST /sources                 (no body): all sources, to choose from (SourcesResponse)
//   POST /person/citation         with CitationRequest: a new citation (no id), or a change of one
//   POST /person/citation/delete  with DeleteCitationRequest
//   POST /person/citation/move    with MoveCitationRequest: one place up or down
// The answer of the last three is the individual's new PersonResponse. A citation belongs to the
// individual, to one of their names, to one of their (or their families') events, or to one of
// the notes they see: the request says which (name, event, note; none for the individual). The
// sources themselves are edited apart (SourcesInterface.kt).

const val PATH_SOURCES = "sources"
const val PATH_PERSON_CITATION = "person/citation"
const val PATH_PERSON_CITATION_DELETE = "person/citation/delete"
const val PATH_PERSON_CITATION_MOVE = "person/citation/move"

/** The longest page of a citation */
const val MAX_CITATION_PAGE_LENGTH = 1000

/** GEDCOM QUAY: 0 (unreliable) to 3 (direct and primary evidence) */
val CITATION_QUALITIES: List<String> = listOf("0", "1", "2", "3")

/** One citation of a source (GEDCOM SOUR under a record or structure) */
@Serializable
data class PersonCitation(
    /** The citation (gc_CIT), to change it */
    val id: Int,
    /** The source record (gc_SOUR); null for a citation without one */
    val source: Int? = null,
    /** The title of the source, else its abbreviation */
    val title: String? = null,
    /** Where in the source: "p. 12" */
    val page: String? = null,
    /** QUAY, one of [CITATION_QUALITIES] */
    val quality: String? = null,
    /** Text from the source */
    val text: String? = null,
    /** GEDCOM EVEN: the type of event the source records about this ("BIRT") */
    val eventType: String? = null,
    /** GEDCOM ROLE: the individual's role in that event ("WITN") */
    val role: String? = null,
)

@Serializable
data class SourceSummary(
    val id: Int,
    val title: String? = null,
    val author: String? = null,
    val abbreviation: String? = null,
)

@Serializable
data class SourcesResponse(val sources: List<SourceSummary>)

@Serializable
data class CitationRequest(val individual: Int, val citation: CitationEdit)

@Serializable
data class CitationEdit(
    /** Null for a new citation */
    val id: Int? = null,
    /** The source cited; ignored for a change */
    val source: Int = 0,
    val page: String = "",
    /** One of [CITATION_QUALITIES], or empty */
    val quality: String = "",
    /** The owner, when not the individual: one of their names, */
    val name: Int? = null,
    /** … one of their events, */
    val event: Int? = null,
    /** … or one of their notes */
    val note: Int? = null,
    /** GEDCOM EVEN: the type of event cited ("BIRT"); may be empty */
    val eventType: String = "",
    /** GEDCOM ROLE: the role in that event ("WITN"); may be empty */
    val role: String = "",
)

@Serializable
data class DeleteCitationRequest(
    val individual: Int,
    val citation: Int,
    val name: Int? = null,
    val event: Int? = null,
    val note: Int? = null,
)

/** [up]: one place up (earlier), else down; among the citations of the same owner */
@Serializable
data class MoveCitationRequest(
    val individual: Int,
    val citation: Int,
    val up: Boolean,
    val name: Int? = null,
    val event: Int? = null,
    val note: Int? = null,
)

/** Why [citation] cannot be saved; null when it can */
fun citationProblem(citation: CitationEdit): EditProblem? {
    val page = citation.page.trim()
    return when {
        citation.id == null && citation.source <= 0 -> EditProblem.CITATION_NO_SOURCE
        page.length > MAX_CITATION_PAGE_LENGTH || page.any { it < ' ' } -> EditProblem.CITATION_PAGE_INVALID
        citation.quality.isNotEmpty() && citation.quality !in CITATION_QUALITIES -> EditProblem.CITATION_QUALITY_INVALID
        listOf(citation.eventType, citation.role).any { field -> field.trim().let { it.length > MAX_SOURCE_LINE_LENGTH || it.any { c -> c < ' ' } } } ->
            EditProblem.CITATION_FIELD_INVALID
        else -> null
    }
}
