package org.barend.aitona.tree

import org.barend.aitona.person.MediaLinkRequest
import org.barend.aitona.person.MediaLinkResponse
import org.barend.aitona.person.PATH_MEDIA_LINK
import org.barend.aitona.foundation.NetworkClient
import org.barend.aitona.foundation.SessionStore
import org.barend.aitona.gedcom.ExportRequest
import org.barend.aitona.gedcom.PATH_EXPORT
import org.barend.aitona.person.DeleteEventRequest
import org.barend.aitona.person.DeleteNoteRequest
import org.barend.aitona.person.AddRelativeRequest
import org.barend.aitona.person.AddRelativeResponse
import org.barend.aitona.person.PATH_PERSON_RELATIVE
import org.barend.aitona.person.FamiliesResponse
import org.barend.aitona.person.SourceDetails
import org.barend.aitona.person.SourceEdit
import org.barend.aitona.person.SourceRequest
import org.barend.aitona.person.RepositoriesResponse
import org.barend.aitona.person.RepositoryEdit
import org.barend.aitona.person.RepositoryRequest
import org.barend.aitona.person.RepositorySummary
import org.barend.aitona.person.PATH_SOURCE
import org.barend.aitona.person.PATH_SOURCE_SAVE
import org.barend.aitona.person.PATH_SOURCE_DELETE
import org.barend.aitona.person.PATH_REPOSITORIES
import org.barend.aitona.person.PATH_REPOSITORY_SAVE
import org.barend.aitona.person.PATH_REPOSITORY_DELETE
import org.barend.aitona.person.LinkRelativeRequest
import org.barend.aitona.person.UnlinkRequest
import org.barend.aitona.person.SortChildrenRequest
import org.barend.aitona.person.PATH_PERSON_RELATIVE_LINK
import org.barend.aitona.person.PATH_PERSON_RELATIVE_UNLINK
import org.barend.aitona.person.PATH_PERSON_CHILDREN_SORT
import org.barend.aitona.person.DeleteIndividualRequest
import org.barend.aitona.person.DeleteIndividualResponse
import org.barend.aitona.person.PATH_PERSON_DELETE
import org.barend.aitona.person.ChangeMediaRequest
import org.barend.aitona.person.DeleteMediaRequest
import org.barend.aitona.person.MediaArrowRequest
import org.barend.aitona.person.MediaPersonRequest
import org.barend.aitona.person.MEDIA_INDIVIDUAL_PARAMETER
import org.barend.aitona.person.MEDIA_NAME_PARAMETER
import org.barend.aitona.person.MEDIA_DATE_PARAMETER
import org.barend.aitona.person.MEDIA_TITLE_PARAMETER
import org.barend.aitona.person.PATH_PERSON_MEDIA
import org.barend.aitona.person.PATH_PERSON_MEDIA_CHANGE
import org.barend.aitona.person.PATH_PERSON_MEDIA_ARROW
import org.barend.aitona.person.PATH_PERSON_MEDIA_PORTRAIT
import org.barend.aitona.person.MediaPortraitRequest
import org.barend.aitona.person.PATH_PERSON_MEDIA_DELETE
import org.barend.aitona.person.PATH_PERSON_MEDIA_PERSON
import org.barend.aitona.person.contentTypeOf
import org.barend.aitona.person.NoteRequest
import org.barend.aitona.person.PATH_PERSON_NOTE
import org.barend.aitona.person.PATH_PERSON_NOTE_DELETE
import org.barend.aitona.person.PATH_PERSON_NOTE_MOVE
import org.barend.aitona.person.MoveNoteRequest
import org.barend.aitona.person.CitationRequest
import org.barend.aitona.person.DeleteCitationRequest
import org.barend.aitona.person.MoveCitationRequest
import org.barend.aitona.person.SourcesResponse
import org.barend.aitona.person.PATH_SOURCES
import org.barend.aitona.person.PATH_EVENT_TYPES
import org.barend.aitona.person.EventTypesResponse
import org.barend.aitona.person.PATH_PERSON_CITATION
import org.barend.aitona.person.PATH_PERSON_CITATION_DELETE
import org.barend.aitona.person.PATH_PERSON_CITATION_MOVE
import org.barend.aitona.person.EventRequest
import org.barend.aitona.person.NamesRequest
import org.barend.aitona.person.PATH_PERSON_EVENT
import org.barend.aitona.person.PATH_PERSON_EVENT_DELETE
import org.barend.aitona.person.PATH_PERSON_NAMES
import org.barend.aitona.person.PersonRequest
import org.barend.aitona.person.PersonResponse

interface TreeGateway {
    suspend fun tree(): Result<Genealogy>

    suspend fun person(id: Int): Result<PersonResponse>

    /** Stores all names of an individual; the answer is the individual anew */
    suspend fun saveNames(request: NamesRequest): Result<PersonResponse>

    /** Stores a new or changed event; the answer is the individual anew */
    suspend fun saveEvent(request: EventRequest): Result<PersonResponse>

    suspend fun deleteEvent(request: DeleteEventRequest): Result<PersonResponse>

    /** Stores a new or changed note; the answer is the individual anew */
    suspend fun saveNote(request: NoteRequest): Result<PersonResponse>

    suspend fun deleteNote(request: DeleteNoteRequest): Result<PersonResponse>

    suspend fun moveNote(request: MoveNoteRequest): Result<PersonResponse>

    /** All sources, to cite one */
    suspend fun sources(): Result<SourcesResponse>

    suspend fun saveCitation(request: CitationRequest): Result<PersonResponse>

    /** One source with all its fields */
    suspend fun source(id: Int): Result<SourceDetails>

    /** A new or changed source, as it is now */
    suspend fun saveSource(edit: SourceEdit): Result<SourceDetails>

    /** Deletes a source nobody cites; the sources left */
    suspend fun deleteSource(id: Int): Result<SourcesResponse>

    suspend fun repositories(): Result<RepositoriesResponse>

    /** The EVEN and FACT types of the tree, for the event picker */
    suspend fun eventTypes(): Result<EventTypesResponse>

    /** A new or changed repository, as it is now */
    suspend fun saveRepository(edit: RepositoryEdit): Result<RepositorySummary>

    /** Deletes a repository no source names; the repositories left */
    suspend fun deleteRepository(id: Int): Result<RepositoriesResponse>

    suspend fun deleteCitation(request: DeleteCitationRequest): Result<PersonResponse>

    suspend fun moveCitation(request: MoveCitationRequest): Result<PersonResponse>

    /** Adds a new individual as a relative; the answer has the individual anew, and the tree's changes */
    suspend fun addRelative(request: AddRelativeRequest): Result<AddRelativeResponse>

    /** Links someone in the tree as a relative; the answer has the individual anew, and the changed family */
    suspend fun linkRelative(request: LinkRelativeRequest): Result<FamiliesResponse>

    /** Takes the individual out of a family */
    suspend fun unlink(request: UnlinkRequest): Result<FamiliesResponse>

    /** The children of one of the individual's families, by birth date */
    suspend fun sortChildren(request: SortChildrenRequest): Result<FamiliesResponse>

    /** Deletes an individual, or tells what would go with them (preview) */
    suspend fun deleteIndividual(request: DeleteIndividualRequest): Result<DeleteIndividualResponse>

    /** Uploads a file ([name], [bytes]) for [individual], with [title]; the answer is the individual anew */
    suspend fun addMedia(individual: Int, name: String, title: String, date: String?, bytes: ByteArray): Result<PersonResponse>

    suspend fun changeMedia(request: ChangeMediaRequest): Result<PersonResponse>

    suspend fun deleteMedia(request: DeleteMediaRequest): Result<PersonResponse>

    /** POST /person/media/arrow: the arrow to someone on an image; the individual's new details */
    suspend fun setArrow(request: MediaArrowRequest): Result<PersonResponse>
    suspend fun setPortrait(request: MediaPortraitRequest): Result<PersonResponse>

    /** POST /person/media/person: someone else on an image, or no longer; the individual's new details */
    suspend fun linkMediaPerson(request: MediaPersonRequest): Result<PersonResponse>

    /** A media file; [variant]: MEDIA_DISPLAY or MEDIA_ORIGINAL */
    suspend fun media(sha256: String, variant: String): Result<ByteArray>

    /** The whole tree as a GEDCOM file: its name and its text */
    suspend fun exportGedcom(request: ExportRequest): Result<ExportedFile>

    /** A short-lived URL of an original, to open it outside the app (which cannot send the token) */
    suspend fun mediaLink(sha256: String): Result<String>
}

data class ExportedFile(val name: String, val text: String)

/** Every call with the user's token; reading in the showcase without. */
class CloudTreeGateway(private val session: SessionStore) : TreeGateway {
    override suspend fun tree(): Result<Genealogy> = session.withReadToken { idToken ->
        NetworkClient.postJson<Unit, TreeResponse>("tree", idToken = idToken).map { Genealogy(it) }
    }

    override suspend fun person(id: Int): Result<PersonResponse> = session.withReadToken { idToken ->
        NetworkClient.postJson<PersonRequest, PersonResponse>("person", PersonRequest(id), idToken)
    }

    override suspend fun saveNames(request: NamesRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<NamesRequest, PersonResponse>(PATH_PERSON_NAMES, request, idToken)
    }

    override suspend fun media(sha256: String, variant: String): Result<ByteArray> = session.withReadToken { idToken ->
        NetworkClient.getBytes("media/$sha256/$variant", idToken)
    }

    override suspend fun saveEvent(request: EventRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<EventRequest, PersonResponse>(PATH_PERSON_EVENT, request, idToken)
    }

    override suspend fun deleteEvent(request: DeleteEventRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<DeleteEventRequest, PersonResponse>(PATH_PERSON_EVENT_DELETE, request, idToken)
    }

    override suspend fun saveNote(request: NoteRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<NoteRequest, PersonResponse>(PATH_PERSON_NOTE, request, idToken)
    }

    override suspend fun deleteNote(request: DeleteNoteRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<DeleteNoteRequest, PersonResponse>(PATH_PERSON_NOTE_DELETE, request, idToken)
    }

    override suspend fun moveNote(request: MoveNoteRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<MoveNoteRequest, PersonResponse>(PATH_PERSON_NOTE_MOVE, request, idToken)
    }

    override suspend fun sources(): Result<SourcesResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<Unit, SourcesResponse>(PATH_SOURCES, idToken = idToken)
    }

    override suspend fun saveCitation(request: CitationRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<CitationRequest, PersonResponse>(PATH_PERSON_CITATION, request, idToken)
    }

    override suspend fun source(id: Int): Result<SourceDetails> = session.withIdToken { idToken ->
        NetworkClient.postJson<SourceRequest, SourceDetails>(PATH_SOURCE, SourceRequest(id), idToken)
    }

    override suspend fun saveSource(edit: SourceEdit): Result<SourceDetails> = session.withIdToken { idToken ->
        NetworkClient.postJson<SourceEdit, SourceDetails>(PATH_SOURCE_SAVE, edit, idToken)
    }

    override suspend fun deleteSource(id: Int): Result<SourcesResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<SourceRequest, SourcesResponse>(PATH_SOURCE_DELETE, SourceRequest(id), idToken)
    }

    override suspend fun eventTypes(): Result<EventTypesResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<Unit, EventTypesResponse>(PATH_EVENT_TYPES, idToken = idToken)
    }

    override suspend fun repositories(): Result<RepositoriesResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<Unit, RepositoriesResponse>(PATH_REPOSITORIES, idToken = idToken)
    }

    override suspend fun saveRepository(edit: RepositoryEdit): Result<RepositorySummary> = session.withIdToken { idToken ->
        NetworkClient.postJson<RepositoryEdit, RepositorySummary>(PATH_REPOSITORY_SAVE, edit, idToken)
    }

    override suspend fun deleteRepository(id: Int): Result<RepositoriesResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<RepositoryRequest, RepositoriesResponse>(PATH_REPOSITORY_DELETE, RepositoryRequest(id), idToken)
    }

    override suspend fun deleteCitation(request: DeleteCitationRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<DeleteCitationRequest, PersonResponse>(PATH_PERSON_CITATION_DELETE, request, idToken)
    }

    override suspend fun moveCitation(request: MoveCitationRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<MoveCitationRequest, PersonResponse>(PATH_PERSON_CITATION_MOVE, request, idToken)
    }

    override suspend fun addRelative(request: AddRelativeRequest): Result<AddRelativeResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<AddRelativeRequest, AddRelativeResponse>(PATH_PERSON_RELATIVE, request, idToken)
    }

    override suspend fun linkRelative(request: LinkRelativeRequest): Result<FamiliesResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<LinkRelativeRequest, FamiliesResponse>(PATH_PERSON_RELATIVE_LINK, request, idToken)
    }

    override suspend fun unlink(request: UnlinkRequest): Result<FamiliesResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<UnlinkRequest, FamiliesResponse>(PATH_PERSON_RELATIVE_UNLINK, request, idToken)
    }

    override suspend fun sortChildren(request: SortChildrenRequest): Result<FamiliesResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<SortChildrenRequest, FamiliesResponse>(PATH_PERSON_CHILDREN_SORT, request, idToken)
    }

    override suspend fun deleteIndividual(request: DeleteIndividualRequest): Result<DeleteIndividualResponse> =
        session.withIdToken { idToken ->
            NetworkClient.postJson<DeleteIndividualRequest, DeleteIndividualResponse>(PATH_PERSON_DELETE, request, idToken)
        }

    override suspend fun addMedia(individual: Int, name: String, title: String, date: String?, bytes: ByteArray): Result<PersonResponse> =
        session.withIdToken { idToken ->
            val parameters = buildMap {
                put(MEDIA_INDIVIDUAL_PARAMETER, "$individual")
                put(MEDIA_NAME_PARAMETER, name)
                put(MEDIA_TITLE_PARAMETER, title)
                date?.let { put(MEDIA_DATE_PARAMETER, it) }
            }
            NetworkClient.postBytes<PersonResponse>(PATH_PERSON_MEDIA, parameters, bytes, contentTypeOf(name), idToken)
        }

    override suspend fun changeMedia(request: ChangeMediaRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<ChangeMediaRequest, PersonResponse>(PATH_PERSON_MEDIA_CHANGE, request, idToken)
    }

    override suspend fun deleteMedia(request: DeleteMediaRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<DeleteMediaRequest, PersonResponse>(PATH_PERSON_MEDIA_DELETE, request, idToken)
    }

    override suspend fun setArrow(request: MediaArrowRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<MediaArrowRequest, PersonResponse>(PATH_PERSON_MEDIA_ARROW, request, idToken)
    }

    override suspend fun setPortrait(request: MediaPortraitRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<MediaPortraitRequest, PersonResponse>(PATH_PERSON_MEDIA_PORTRAIT, request, idToken)
    }

    override suspend fun linkMediaPerson(request: MediaPersonRequest): Result<PersonResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<MediaPersonRequest, PersonResponse>(PATH_PERSON_MEDIA_PERSON, request, idToken)
    }

    override suspend fun exportGedcom(request: ExportRequest): Result<ExportedFile> = session.withReadToken { idToken ->
        NetworkClient.getTextFile("$PATH_EXPORT${request.query()}", idToken).map { (name, text) -> ExportedFile(name ?: "aitona.ged", text) }
    }

    // Opened in the browser, which can't send the token: needs a signed link (step 4 of the plan)

    override suspend fun mediaLink(sha256: String): Result<String> = session.withReadToken { idToken ->
        NetworkClient.postJson<MediaLinkRequest, MediaLinkResponse>(PATH_MEDIA_LINK, MediaLinkRequest(sha256), idToken).map { it.url }
    }
}
