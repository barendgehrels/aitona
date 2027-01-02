package org.barend.aitona.tree

import org.barend.aitona.gedcom.ExportRequest
import org.barend.aitona.person.CitationTarget
import org.barend.aitona.person.MediaDraft
import org.barend.aitona.person.PersonCitation
import org.barend.aitona.person.CitationItem
import org.barend.aitona.person.MoveCitationRequest
import org.barend.aitona.person.DeleteCitationRequest
import org.barend.aitona.person.CitationEdit
import org.barend.aitona.person.CitationRequest
import org.barend.aitona.person.SourcesResponse
import org.barend.aitona.person.SourceSummary
import org.barend.aitona.person.SourceDetails
import org.barend.aitona.person.SourceEdit
import org.barend.aitona.person.SourceRepository
import org.barend.aitona.person.RepositoriesResponse
import org.barend.aitona.person.EventTypesResponse
import org.barend.aitona.person.OwnEventType
import org.barend.aitona.person.RepositoryEdit
import org.barend.aitona.person.RepositorySummary
import org.barend.aitona.person.allNotes
import org.barend.aitona.person.NoteItem
import org.barend.aitona.person.MoveNoteRequest
import org.barend.aitona.foundation.UiText
import org.barend.aitona.resources.Res
import org.barend.aitona.foundation.uiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.barend.aitona.foundation.ApiException
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.foundation.ERROR_CODE_EDIT_CONFLICT
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.LocalStorage
import org.barend.aitona.foundation.MemoryKeyValueStore
import org.barend.aitona.foundation.StorageEntries
import org.barend.aitona.charts.ChartTab
import org.barend.aitona.person.DeleteEventRequest
import org.barend.aitona.person.DeleteNoteRequest
import org.barend.aitona.person.ChangeMediaRequest
import org.barend.aitona.person.DeleteMediaRequest
import org.barend.aitona.person.MediaArrowRequest
import org.barend.aitona.person.MediaPerson
import org.barend.aitona.person.MediaPersonRequest
import org.barend.aitona.person.MediaPortraitRequest
import org.barend.aitona.person.moved
import org.barend.aitona.person.firstPortraitCrop
import org.barend.aitona.person.PersonMedia
import org.barend.aitona.person.AddRelativeRequest
import org.barend.aitona.person.AddRelativeResponse
import org.barend.aitona.person.RelativeKind
import org.barend.aitona.person.FamiliesResponse
import org.barend.aitona.person.LinkRelativeRequest
import org.barend.aitona.person.UnlinkRequest
import org.barend.aitona.person.SortChildrenRequest
import org.barend.aitona.person.DeleteIndividualRequest
import org.barend.aitona.person.DeleteIndividualResponse
import org.barend.aitona.foundation.DroppedFile
import org.barend.aitona.person.proposedMediaTitle
import org.barend.aitona.foundation.PickedFile
import org.barend.aitona.foundation.ServiceSettings
import org.barend.aitona.person.NoteEdit
import org.barend.aitona.person.NoteRequest
import org.barend.aitona.person.NoteTarget
import org.barend.aitona.person.PersonNote
import org.barend.aitona.person.EventEdit
import org.barend.aitona.person.EventRequest
import org.barend.aitona.person.NameEdit
import org.barend.aitona.person.PersonEvent
import org.barend.aitona.person.NamesRequest
import org.barend.aitona.person.PersonName
import org.barend.aitona.person.parts
import org.barend.aitona.person.gedcom
import org.barend.aitona.person.plain
import org.barend.aitona.person.PersonResponse
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeTreeGateway(var result: Result<Genealogy>) : TreeGateway {
    var calls = 0
    val personCalls = mutableListOf<Int>()
    override suspend fun tree(): Result<Genealogy> {
        calls++
        return result
    }

    override suspend fun person(id: Int): Result<PersonResponse> {
        personCalls += id
        return Result.success(PersonResponse(id, names = listOf(PersonName(name = "Person $id")), events = events, notes = notes, media = media))
    }

    val deleteRequests = mutableListOf<DeleteIndividualRequest>()

    /** Joe (3): his adoptive family 2 goes (only Robert would be left), family 1 stays */
    override suspend fun deleteIndividual(request: DeleteIndividualRequest): Result<DeleteIndividualResponse> {
        deleteRequests += request
        return Result.success(
            DeleteIndividualResponse(
                request.individual, deleted = !request.preview, names = 1, events = 2,
                removedFamilies = listOf(2), keptFamilies = listOf(TreeFamily(1, husband = 1, wife = 2)),
            ),
        )
    }

    val addedRelatives = mutableListOf<AddRelativeRequest>()

    /** A new father of Robert (1): John (4), in a new family 3 */
    override suspend fun addRelative(request: AddRelativeRequest): Result<AddRelativeResponse> {
        addedRelatives += request
        return Result.success(
            AddRelativeResponse(
                PersonResponse(request.individual, names = listOf(PersonName(name = "Robert Eugene Williams"))),
                TreeIndividual(4, "${request.given} ${request.surname}", request.surname, request.sex),
                TreeFamily(3, husband = 4, children = listOf(TreeChild(request.individual))),
            ),
        )
    }

    val linked = mutableListOf<LinkRelativeRequest>()

    /** The other one becomes the father, in a new family 3 */
    override suspend fun linkRelative(request: LinkRelativeRequest): Result<FamiliesResponse> {
        linked += request
        return Result.success(
            FamiliesResponse(
                PersonResponse(request.individual, names = listOf(PersonName(name = "Person ${request.individual}"))),
                families = listOf(TreeFamily(3, husband = request.other, children = listOf(TreeChild(request.individual)))),
            ),
        )
    }

    val unlinked = mutableListOf<UnlinkRequest>()

    /** The family goes */
    override suspend fun unlink(request: UnlinkRequest): Result<FamiliesResponse> {
        unlinked += request
        return Result.success(
            FamiliesResponse(PersonResponse(request.individual, names = listOf(PersonName(name = "Person ${request.individual}"))), removedFamilies = listOf(request.family)),
        )
    }

    override suspend fun sortChildren(request: SortChildrenRequest): Result<FamiliesResponse> = Result.failure(NotImplementedError())

    var media = listOf(PersonMedia(50, title = "Wedding", file = "photos/wedding.jpg"))
    val addedMedia = mutableListOf<Triple<Int, String, String>>()
    val changedMedia = mutableListOf<ChangeMediaRequest>()
    val deletedMedia = mutableListOf<DeleteMediaRequest>()

    override suspend fun addMedia(individual: Int, name: String, title: String, date: String?, bytes: ByteArray): Result<PersonResponse> {
        addedMedia += Triple(individual, name, title)
        media = media + PersonMedia(51, title = title, file = "aitona/x/$name")
        return Result.success(PersonResponse(individual, media = media))
    }

    /** Another user changed the data meanwhile */
    var conflict = false

    override suspend fun changeMedia(request: ChangeMediaRequest): Result<PersonResponse> {
        if (conflict) return Result.failure(ApiException(ERROR_CODE_EDIT_CONFLICT, "The image was changed meanwhile", 409))
        changedMedia += request
        media = media.map { if (it.id == request.media) it.copy(title = request.title) else it }
        return Result.success(PersonResponse(request.individual, media = media))
    }

    override suspend fun deleteMedia(request: DeleteMediaRequest): Result<PersonResponse> {
        deletedMedia += request
        media = media.filterNot { it.id == request.media }
        return Result.success(PersonResponse(request.individual, media = media))
    }

    val arrows = mutableListOf<MediaArrowRequest>()
    val mediaPeople = mutableListOf<MediaPersonRequest>()

    override suspend fun setArrow(request: MediaArrowRequest): Result<PersonResponse> {
        arrows += request
        media = media.map { item ->
            if (item.id != request.media) item
            else item.copy(people = item.people.map { if (it.id == request.person) MediaPerson(it.id, request.x, request.y) else it })
        }
        return Result.success(PersonResponse(request.individual, media = media))
    }

    val portraits = mutableListOf<MediaPortraitRequest>()

    override suspend fun setPortrait(request: MediaPortraitRequest): Result<PersonResponse> {
        portraits += request
        media = media.map { item ->
            when {
                item.id == request.media -> item.copy(portrait = request.portrait, crop = request.crop.takeIf { request.portrait })
                request.portrait -> item.copy(portrait = false, crop = null)
                else -> item
            }
        }
        return Result.success(PersonResponse(request.individual, media = media))
    }

    override suspend fun linkMediaPerson(request: MediaPersonRequest): Result<PersonResponse> {
        mediaPeople += request
        media = media.map { item ->
            when {
                item.id != request.media -> item
                request.remove -> item.copy(people = item.people.filterNot { it.id == request.person })
                else -> item.copy(people = item.people + MediaPerson(request.person))
            }
        }.filter { item -> item.people.any { it.id == request.individual } }
        return Result.success(PersonResponse(request.individual, media = media))
    }

    var notes = listOf(PersonNote(30, "Organist", citations = 1))
    val savedNotes = mutableListOf<NoteRequest>()
    val deletedNotes = mutableListOf<DeleteNoteRequest>()

    override suspend fun saveNote(request: NoteRequest): Result<PersonResponse> {
        savedNotes += request
        val n = request.note
        notes = notes.filterNot { it.id == n.id } + PersonNote(n.id ?: 31, n.text, family = n.family)
        return Result.success(PersonResponse(request.individual, events = events, notes = notes))
    }

    var sourceList = listOf(SourceSummary(1, "Church book"))
    val savedCitations = mutableListOf<CitationRequest>()
    val deletedCitations = mutableListOf<DeleteCitationRequest>()
    val movedCitations = mutableListOf<MoveCitationRequest>()

    override suspend fun sources(): Result<SourcesResponse> = Result.success(SourcesResponse(sourceList))

    val savedSources = mutableListOf<SourceEdit>()

    override suspend fun source(id: Int): Result<SourceDetails> =
        Result.success(SourceDetails(id, title = "Church book", repositories = listOf(SourceRepository(1, 1)), citations = 1))

    /** A new source gets id 9, and is in the list from then on */
    override suspend fun saveSource(edit: SourceEdit): Result<SourceDetails> {
        savedSources += edit
        val id = edit.id ?: 9
        sourceList = sourceList.filter { it.id != id } + SourceSummary(id, edit.title.trim())
        return Result.success(SourceDetails(id, title = edit.title.trim(), repositories = edit.repositories))
    }

    override suspend fun deleteSource(id: Int): Result<SourcesResponse> {
        sourceList = sourceList.filter { it.id != id }
        return Result.success(SourcesResponse(sourceList))
    }

    override suspend fun eventTypes(): Result<EventTypesResponse> =
        Result.success(EventTypesResponse(listOf(OwnEventType("EVEN", "Graduation"))))

    override suspend fun repositories(): Result<RepositoriesResponse> =
        Result.success(RepositoriesResponse(listOf(RepositorySummary(1, "Town archive", city = "Dover", sources = 1))))

    val savedRepositories = mutableListOf<RepositoryEdit>()

    /** A new repository gets id 2 */
    override suspend fun saveRepository(edit: RepositoryEdit): Result<RepositorySummary> {
        savedRepositories += edit
        return Result.success(RepositorySummary(edit.id ?: 2, edit.name.trim()))
    }

    override suspend fun deleteRepository(id: Int): Result<RepositoriesResponse> = Result.success(RepositoriesResponse(emptyList()))

    override suspend fun saveCitation(request: CitationRequest): Result<PersonResponse> {
        savedCitations += request
        return Result.success(PersonResponse(request.individual, events = events, notes = notes))
    }

    override suspend fun deleteCitation(request: DeleteCitationRequest): Result<PersonResponse> {
        deletedCitations += request
        return Result.success(PersonResponse(request.individual, events = events, notes = notes))
    }

    override suspend fun moveCitation(request: MoveCitationRequest): Result<PersonResponse> {
        movedCitations += request
        return Result.success(PersonResponse(request.individual, events = events, notes = notes))
    }

    val movedNotes = mutableListOf<MoveNoteRequest>()

    override suspend fun moveNote(request: MoveNoteRequest): Result<PersonResponse> {
        movedNotes += request
        return Result.success(PersonResponse(request.individual, events = events, notes = notes))
    }

    override suspend fun deleteNote(request: DeleteNoteRequest): Result<PersonResponse> {
        deletedNotes += request
        notes = notes.filterNot { it.id == request.note }
        return Result.success(PersonResponse(request.individual, events = events, notes = notes))
    }

    var events = listOf(PersonEvent(7, code = "BIRT", date = "2 OCT 1822", sortDate = "18221002e"))
    val savedEvents = mutableListOf<EventRequest>()
    val deletedEvents = mutableListOf<DeleteEventRequest>()

    override suspend fun saveEvent(request: EventRequest): Result<PersonResponse> {
        savedEvents += request
        val e = request.event
        events = events.filterNot { it.id == e.id } + PersonEvent(e.id ?: 8, code = e.code, date = e.date, sortDate = "18231003e")
        return Result.success(PersonResponse(request.individual, names = listOf(PersonName(name = "Robert Eugene Williams")), events = events))
    }

    override suspend fun deleteEvent(request: DeleteEventRequest): Result<PersonResponse> {
        deletedEvents += request
        events = events.filterNot { it.id == request.event }
        return Result.success(PersonResponse(request.individual, names = listOf(PersonName(name = "Robert Eugene Williams")), events = events))
    }

    val savedNames = mutableListOf<NamesRequest>()
    override suspend fun saveNames(request: NamesRequest): Result<PersonResponse> {
        savedNames += request
        val names = request.names.mapIndexed { index, edit ->
            val parts = edit.parts()
            PersonName(id = edit.id ?: (100 + index), gedcom = parts.gedcom(), name = parts.plain(), surname = parts.surname)
        }
        return Result.success(PersonResponse(request.individual, names = names))
    }

    override suspend fun media(sha256: String, variant: String): Result<ByteArray> = Result.failure(Exception("no media"))

    override suspend fun exportGedcom(request: ExportRequest): Result<ExportedFile> = Result.success(ExportedFile("aitona-2026-12-06.ged", "0 HEAD\n0 TRLR\n"))

    override suspend fun mediaLink(sha256: String): Result<String> =
        Result.success("https://service/media/$sha256/original?expires=1&signature=s")
}

@OptIn(ExperimentalCoroutinesApi::class)
class TreeViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun state(viewModel: TreeViewModel) = viewModel.treeUiState.value

    @Test
    fun loadsTheTreeAndSelectsTheFirstRow() = runTest(dispatcher) {
        val viewModel = TreeViewModel(FakeTreeGateway(Result.success(Genealogy(sampleTree))), MessageStore())
        assertTrue(state(viewModel).isLoading)
        advanceUntilIdle()
        assertFalse(state(viewModel).isLoading)
        assertEquals(listOf("d/1", "s"), state(viewModel).rows.map { it.key })
        assertEquals("d/1", state(viewModel).selectedKey)
    }

    @Test
    fun continuesWhereTheUserWas() = runTest(dispatcher) {
        val storage = LocalStorage(MemoryKeyValueStore())
        storage.set(StorageEntries.INDIVIDUAL, 3)
        storage.set(StorageEntries.NODE_TEXT, NodeText.ID)
        storage.set(StorageEntries.CHART, ChartTab.Pedigree)
        storage.set(StorageEntries.GENERATIONS, 3)
        val viewModel = TreeViewModel(FakeTreeGateway(Result.success(Genealogy(sampleTree))), MessageStore(), storage = storage)
        advanceUntilIdle()
        assertEquals("d/1/3", state(viewModel).selectedKey)   // Joe, under Robert, opened
        assertEquals(NodeText.ID, state(viewModel).nodeText)
        assertEquals(ChartTab.Pedigree, state(viewModel).chart)
        assertEquals(3, state(viewModel).familyGenerations)

        viewModel.onAction(TreeAction.Up)
        viewModel.onAction(TreeAction.SetNodeText(NodeText.NAME))
        viewModel.onAction(TreeAction.ShowChart(ChartTab.Family))
        viewModel.onAction(TreeAction.SetFamilyGenerations(5))
        advanceUntilIdle()
        assertEquals(1, storage.get(StorageEntries.INDIVIDUAL))
        assertEquals(NodeText.NAME, storage.get(StorageEntries.NODE_TEXT))
        assertEquals(ChartTab.Family, storage.get(StorageEntries.CHART))
        assertEquals(5, storage.get(StorageEntries.GENERATIONS))
    }

    @Test
    fun keyboardExpandsMovesAndCollapses() = runTest(dispatcher) {
        val viewModel = TreeViewModel(FakeTreeGateway(Result.success(Genealogy(sampleTree))), MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.Right)          // expand Robert
        assertEquals(listOf("d/1", "d/1/3", "s"), state(viewModel).rows.map { it.key })
        viewModel.onAction(TreeAction.Right)          // to Joe, his first child
        assertEquals("d/1/3", state(viewModel).selectedKey)
        viewModel.onAction(TreeAction.Left)           // Joe has no children: to his parent
        assertEquals("d/1", state(viewModel).selectedKey)
        viewModel.onAction(TreeAction.Left)           // collapse Robert
        assertEquals(listOf("d/1", "s"), state(viewModel).rows.map { it.key })
        viewModel.onAction(TreeAction.Down)
        assertEquals("s", state(viewModel).selectedKey)
        viewModel.onAction(TreeAction.Down)           // stays at the last row
        assertEquals("s", state(viewModel).selectedKey)
    }

    @Test
    fun pedigreeAndBackKeepsTheDescendants() = runTest(dispatcher) {
        val viewModel = TreeViewModel(FakeTreeGateway(Result.success(Genealogy(sampleTree))), MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.Toggle("d/1"))
        viewModel.onAction(TreeAction.Select("d/1/3"))
        viewModel.onAction(TreeAction.ShowPedigree)
        assertEquals(TreeMode.Pedigree(3), state(viewModel).mode)
        assertEquals("Joe Williams", state(viewModel).pedigreeOf)
        assertEquals(listOf("p/3", "p/3/1", "p/3/2"), state(viewModel).rows.map { it.key })
        viewModel.onAction(TreeAction.ShowDescendants)
        assertEquals(listOf("d/1", "d/1/3", "s"), state(viewModel).rows.map { it.key })
        assertEquals("d/1/3", state(viewModel).selectedKey)
    }

    @Test
    fun nodeTextChangesTheRows() = runTest(dispatcher) {
        val viewModel = TreeViewModel(FakeTreeGateway(Result.success(Genealogy(sampleTree))), MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.SetNodeText(NodeText.ID))
        assertEquals("Robert Eugene Williams [1]", state(viewModel).rows.first().text)
    }

    @Test
    fun aFailureIsAMessage() = runTest(dispatcher) {
        val messages = MessageStore()
        val viewModel = TreeViewModel(FakeTreeGateway(Result.failure(ApiException(103, "Not authorized", 401))), messages)
        advanceUntilIdle()
        assertFalse(state(viewModel).isLoading)
        assertEquals(emptyList(), state(viewModel).rows)
        assertTrue(messages.messages.value.single().isError)
    }

    @Test
    fun theSelectedIndividualHasRelationsAndDetails() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        val relations = state(viewModel).relations!!
        assertEquals(1, relations.individual.id)
        assertEquals(listOf(2), relations.spouses.map { it.id })
        assertEquals(listOf(3), relations.children.map { it.id })
        assertEquals(emptyList(), relations.parents)
        assertEquals(2, relations.partnerOfFamily[1]?.id)
        assertEquals("Person 1", state(viewModel).person?.names?.first()?.name)
        assertFalse(state(viewModel).isPersonLoading)
    }

    @Test
    fun browsingQuicklyLoadsOnlyWhereItStops() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.Right)   // expand Robert
        viewModel.onAction(TreeAction.Down)    // Joe
        advanceTimeBy(PERSON_LOAD_DELAY_MS / 2)
        viewModel.onAction(TreeAction.Down)    // the spouses group: no person
        viewModel.onAction(TreeAction.Up)      // Joe again
        advanceUntilIdle()
        assertEquals(listOf(1, 3), gateway.personCalls)
        assertEquals(3, state(viewModel).person?.id)
    }

    @Test
    fun revealExpandsTheTreeToARelation() = runTest(dispatcher) {
        val viewModel = TreeViewModel(FakeTreeGateway(Result.success(Genealogy(sampleTree))), MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.Reveal(3))   // Joe, below Robert
        assertEquals("d/1/3", state(viewModel).selectedKey)
        viewModel.onAction(TreeAction.Reveal(2))   // Mary, in the spouses group
        assertEquals("s/2", state(viewModel).selectedKey)
        assertEquals(listOf("d/1", "d/1/3", "s", "s/2"), state(viewModel).rows.map { it.key })
        // In a pedigree, someone who is not an ancestor: back to the descendants
        viewModel.onAction(TreeAction.Reveal(1))
        viewModel.onAction(TreeAction.ShowPedigree)   // of Robert: no ancestors
        viewModel.onAction(TreeAction.Reveal(3))
        assertEquals(TreeMode.Descendants, state(viewModel).mode)
        assertEquals("d/1/3", state(viewModel).selectedKey)
    }

    @Test
    fun searchSelectsTheFirstResult() = runTest(dispatcher) {
        val viewModel = TreeViewModel(FakeTreeGateway(Result.success(Genealogy(sampleTree))), MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.Search("joe"))
        assertEquals(listOf(3), state(viewModel).searchResults?.map { it.id })
        assertEquals("d/1/3", state(viewModel).selectedKey)
        viewModel.onAction(TreeAction.Search("nobody"))
        assertEquals(emptyList(), state(viewModel).searchResults)
        assertEquals("d/1/3", state(viewModel).selectedKey)
        viewModel.onAction(TreeAction.ClearSearch)
        assertEquals(null, state(viewModel).searchResults)
    }

    @Test
    fun arrowsAndPeopleOnAnImage() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        gateway.media = listOf(PersonMedia(50, title = "Wedding", people = listOf(MediaPerson(1))))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()                                  // Robert (1) selected, his details loaded
        viewModel.onAction(TreeAction.ShowImage(50))
        val view = state(viewModel).imageView!!
        assertEquals(1, view.placing)                       // a click places Robert's arrow
        assertTrue(view.names.getValue(1).startsWith("Robert Eugene Williams"))

        viewModel.onAction(TreeAction.SetArrow(1, 0.6, 0.3))
        advanceUntilIdle()
        assertEquals(listOf(MediaArrowRequest(1, 50, 1, 0.6, 0.3)), gateway.arrows)
        assertEquals(listOf(MediaPerson(1, 0.6, 0.3)), state(viewModel).person!!.media.single().people)

        // Mary is on it too: found by the search (not Robert, who is on it), added; her arrow is next
        viewModel.onAction(TreeAction.SearchImagePerson("Wil"))
        assertEquals(listOf(2, 3), state(viewModel).imageView!!.searchResults!!.map { it.id }.sorted())
        viewModel.onAction(TreeAction.AddImagePerson(2))
        advanceUntilIdle()
        assertEquals(listOf(MediaPersonRequest(1, 50, 2)), gateway.mediaPeople)
        assertEquals(2, state(viewModel).imageView!!.placing)
        assertEquals(null, state(viewModel).imageView!!.searchResults)
        assertTrue(state(viewModel).imageView!!.names.getValue(2).startsWith("Mary Ann Wilson"))

        viewModel.onAction(TreeAction.RemoveImagePerson(2))
        advanceUntilIdle()
        assertEquals(setOf(1), state(viewModel).imageView!!.names.keys)
        assertEquals(1, state(viewModel).imageView!!.placing)

        // Robert himself no longer on it: it is no longer his, so it closes
        viewModel.onAction(TreeAction.RemoveImagePerson(1))
        advanceUntilIdle()
        assertEquals(null, state(viewModel).imageView)
    }

    @Test
    fun aPortraitIsChosenOnAnImage() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val sha = "a".repeat(64)
        gateway.media = listOf(
            PersonMedia(50, title = "Wedding", sha256 = sha, display = true, width = 1000, height = 800, people = listOf(MediaPerson(1, 0.5, 0.5))),
        )
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.ShowImage(50))

        // The first crop: around Robert's arrow, 3:4
        viewModel.onAction(TreeAction.StartPortrait)
        val first = state(viewModel).imageView!!.cropping!!
        assertEquals(firstPortraitCrop(1000, 800, 0.5 to 0.5), first)
        assertEquals(null, state(viewModel).imageView!!.placing)
        val moved = first.moved(0.1, 0.0)
        viewModel.onAction(TreeAction.ChangeCrop(moved))
        viewModel.onAction(TreeAction.SavePortrait)
        advanceUntilIdle()
        assertEquals(listOf(MediaPortraitRequest(1, 50, crop = moved)), gateway.portraits)
        assertEquals(null, state(viewModel).imageView!!.cropping)
        // The tree knows it, for the charts
        assertEquals(TreePortrait(sha, moved), state(viewModel).genealogy?.get(1)?.portrait)

        // Changing it starts from the present crop; cancelled
        viewModel.onAction(TreeAction.StartPortrait)
        assertEquals(moved, state(viewModel).imageView!!.cropping)
        viewModel.onAction(TreeAction.CancelPortrait)
        assertEquals(null, state(viewModel).imageView!!.cropping)

        viewModel.onAction(TreeAction.RemovePortrait)
        advanceUntilIdle()
        assertEquals(MediaPortraitRequest(1, 50, portrait = false), gateway.portraits.last())
        assertEquals(null, state(viewModel).genealogy?.get(1)?.portrait)
    }

    @Test
    fun aReloadLoadsTheDetailsAgainAndAConflictReloadsEverything() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val refresh = RefreshSignal()
        val messages = MessageStore()
        val viewModel = TreeViewModel(gateway, messages, refresh = refresh)
        advanceUntilIdle()
        assertEquals(listOf(1), gateway.personCalls)
        // The same first row after the Reload: its details all the same, they may have changed
        refresh.request()
        advanceUntilIdle()
        assertEquals(listOf(1, 1), gateway.personCalls)

        // Changed meanwhile: the editor closes, the tree and the details load anew, with a message
        gateway.conflict = true
        viewModel.onAction(TreeAction.EditMedia(50))
        viewModel.onAction(TreeAction.ChangeMedia(state(viewModel).mediaDraft!!.copy(title = "Our wedding")))
        viewModel.onAction(TreeAction.SaveMedia)
        advanceUntilIdle()
        assertEquals(null, state(viewModel).mediaDraft)
        assertEquals(false, state(viewModel).isSavingMedia)
        assertEquals(3, gateway.calls)
        assertEquals(listOf(1, 1, 1), gateway.personCalls)
        assertEquals(1, state(viewModel).selectedRow?.individualId)
        assertEquals(1, messages.messages.value.size)
    }

    @Test
    fun openMediaOpensTheOriginal() = runTest(dispatcher) {
        val opened = mutableListOf<String>()
        val viewModel = TreeViewModel(FakeTreeGateway(Result.success(Genealogy(sampleTree))), MessageStore())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.urlRequests.urls.collect { opened += it } }
        advanceUntilIdle()
        viewModel.onAction(TreeAction.OpenMedia("aa"))
        advanceUntilIdle()
        assertEquals(listOf("https://service/media/aa/original?expires=1&signature=s"), opened)
        // An image that cannot be loaded: no image, no message, no crash
        viewModel.onAction(TreeAction.LoadImage("aa"))
        advanceUntilIdle()
        assertEquals(emptyMap(), state(viewModel).images)
    }
    @Test
    fun savedNamesRenameTheIndividualInTheTree() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()                                  // Robert selected, his details loaded
        viewModel.onAction(TreeAction.EditNames)
        val draft = state(viewModel).namesDraft!!
        viewModel.onAction(TreeAction.ChangeNames(draft.change(draft.names[0].key, given = "Bob", surname = "Williams")))
        viewModel.onAction(TreeAction.SaveNames)
        advanceUntilIdle()
        assertEquals(listOf(NamesRequest(1, listOf(NameEdit(null, "Bob", "Williams")))), gateway.savedNames)
        assertEquals(null, state(viewModel).namesDraft)
        assertEquals("Bob Williams", state(viewModel).person?.names?.first()?.name)
        assertTrue(state(viewModel).rows.first().text.startsWith("Bob Williams"))
        assertTrue(state(viewModel).relations!!.individual.text.startsWith("Bob Williams"))
    }

    @Test
    fun invalidNamesAreNotSent() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val messages = MessageStore()
        val viewModel = TreeViewModel(gateway, messages)
        advanceUntilIdle()
        viewModel.onAction(TreeAction.EditNames)
        val draft = state(viewModel).namesDraft!!
        viewModel.onAction(TreeAction.ChangeNames(draft.change(draft.names[0].key, given = "", surname = "")))
        viewModel.onAction(TreeAction.SaveNames)
        advanceUntilIdle()
        assertTrue(gateway.savedNames.isEmpty())
        assertTrue(state(viewModel).namesDraft != null)     // the editor stays open
        assertTrue(messages.messages.value.single().isError)
    }
    @Test
    fun aChangedBirthIsInTheTreeAtOnce() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()                                  // Robert selected, his details loaded
        viewModel.onAction(TreeAction.EditEvent(7))
        val draft = state(viewModel).eventDraft!!
        assertEquals("2 OCT 1822", draft.date)
        viewModel.onAction(TreeAction.ChangeEvent(draft.copy(date = "3 OCT 1822")))
        viewModel.onAction(TreeAction.SaveEvent)
        advanceUntilIdle()
        assertEquals(listOf(EventRequest(1, EventEdit(id = 7, code = "BIRT", date = "3 OCT 1822"))), gateway.savedEvents)
        assertEquals(null, state(viewModel).eventDraft)
        assertEquals("3 OCT 1822", state(viewModel).person!!.events.single().date)
        // The tree takes birth and death from the new details (here without a death)
        assertEquals("Robert Eugene Williams (1823–)", state(viewModel).rows.first().text)
    }

    @Test
    fun theTypesOfOnesOwnComeWithTheEditor() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        assertEquals(null, state(viewModel).eventTypes)
        viewModel.onAction(TreeAction.AddEvent)
        advanceUntilIdle()
        assertEquals(listOf(OwnEventType("EVEN", "Graduation")), state(viewModel).eventTypes)
        // A saved type of one's own is one at once
        viewModel.onAction(TreeAction.ChangeEvent(state(viewModel).eventDraft!!.copy(code = "EVEN", type = "Anniversary")))
        viewModel.onAction(TreeAction.SaveEvent)
        advanceUntilIdle()
        assertEquals(listOf("Anniversary", "Graduation"), state(viewModel).eventTypes!!.map { it.type })
    }

    @Test
    fun deleteAsksFirst() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.EditEvent(7))
        viewModel.onAction(TreeAction.DeleteEvent)
        assertTrue(state(viewModel).eventDraft!!.confirmingDelete)
        assertTrue(gateway.deletedEvents.isEmpty())
        viewModel.onAction(TreeAction.DeleteEvent)
        advanceUntilIdle()
        assertEquals(listOf(DeleteEventRequest(1, 7)), gateway.deletedEvents)
        assertTrue(state(viewModel).person!!.events.isEmpty())
        // No birth any more: the tree shows none
        assertTrue("1822" !in state(viewModel).relations!!.individual.text)
    }

    @Test
    fun aNoteForAnImageFromItsEditor() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.AddNoteTo(NoteTarget(media = 7)))
        val draft = state(viewModel).noteDraft!!
        assertTrue(draft.isNew)
        assertEquals(NoteTarget(media = 7), draft.target)
        viewModel.onAction(TreeAction.ChangeNote(draft.copy(text = "Scanned in 1990")))
        viewModel.onAction(TreeAction.SaveNote)
        advanceUntilIdle()
        assertEquals(listOf(NoteRequest(1, NoteEdit(text = "Scanned in 1990", media = 7))), gateway.savedNotes)
        assertEquals(null, state(viewModel).noteDraft)
    }

    @Test
    fun addChangeAndDeleteANote() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.AddNote)
        val draft = state(viewModel).noteDraft!!
        assertTrue(draft.isNew)
        viewModel.onAction(TreeAction.ChangeNote(draft.copy(text = "Emigrated\nin 1850")))
        viewModel.onAction(TreeAction.SaveNote)
        advanceUntilIdle()
        assertEquals(listOf(NoteRequest(1, NoteEdit(text = "Emigrated\nin 1850"))), gateway.savedNotes)
        assertEquals(null, state(viewModel).noteDraft)
        assertEquals(2, state(viewModel).person!!.notes.size)

        // Unchanged: closes without a call
        viewModel.onAction(TreeAction.EditNote(noteItem(viewModel, 30)))
        assertEquals(1, state(viewModel).noteDraft!!.citations)
        viewModel.onAction(TreeAction.SaveNote)
        assertEquals(1, gateway.savedNotes.size)
        assertEquals(null, state(viewModel).noteDraft)

        viewModel.onAction(TreeAction.EditNote(noteItem(viewModel, 30)))
        viewModel.onAction(TreeAction.DeleteNote)
        assertTrue(state(viewModel).noteDraft!!.confirmingDelete)
        assertTrue(gateway.deletedNotes.isEmpty())
        viewModel.onAction(TreeAction.DeleteNote)
        advanceUntilIdle()
        assertEquals(listOf(DeleteNoteRequest(1, 30)), gateway.deletedNotes)
        assertEquals(listOf("Emigrated\nin 1850"), state(viewModel).person!!.notes.map { it.text })

        viewModel.onAction(TreeAction.AddNote)
        viewModel.onAction(TreeAction.ChangeNote(state(viewModel).noteDraft!!.copy(text = "Later")))
        viewModel.onAction(TreeAction.SaveNote)
        advanceUntilIdle()
        viewModel.onAction(TreeAction.MoveNote(noteItem(viewModel, 31), up = true))
        advanceUntilIdle()
        assertEquals(listOf(MoveNoteRequest(1, 31, up = true)), gateway.movedNotes)
    }

    @Test
    fun citeASource() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.AddCitation)
        advanceUntilIdle()
        assertEquals(listOf("Church book"), state(viewModel).sources!!.map { it.title })
        val draft = state(viewModel).citationDraft!!
        assertTrue(draft.problem != null)   // no source yet
        viewModel.onAction(TreeAction.ChangeCitation(draft.copy(source = 1, sourceTitle = "Church book", page = "p. 12", quality = "3")))
        viewModel.onAction(TreeAction.SaveCitation)
        advanceUntilIdle()
        assertEquals(listOf(CitationRequest(1, CitationEdit(source = 1, page = "p. 12", quality = "3"))), gateway.savedCitations)
        assertEquals(null, state(viewModel).citationDraft)

        val item = CitationItem(PersonCitation(40, 1, "Church book", "p. 12"), CitationTarget(event = 7))
        viewModel.onAction(TreeAction.EditCitation(item))
        viewModel.onAction(TreeAction.DeleteCitation)
        viewModel.onAction(TreeAction.DeleteCitation)
        advanceUntilIdle()
        assertEquals(listOf(DeleteCitationRequest(1, 40, event = 7)), gateway.deletedCitations)
        viewModel.onAction(TreeAction.MoveCitation(item, up = false))
        advanceUntilIdle()
        assertEquals(listOf(MoveCitationRequest(1, 40, up = false, event = 7)), gateway.movedCitations)
    }

    @Test
    fun aNewSourceWithANewRepositoryIsCited() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.AddCitation)
        viewModel.onAction(TreeAction.NewSource)
        advanceUntilIdle()
        assertEquals(listOf("Town archive"), state(viewModel).repositories!!.map { it.name })
        val draft = state(viewModel).sourceDraft!!.copy(title = "Census 1851").addRepository()
        viewModel.onAction(TreeAction.ChangeSource(draft))
        assertTrue(state(viewModel).sourceDraft!!.problem != null)   // the row has no repository yet

        // A new repository for that row
        val row = draft.repositories.single().key
        viewModel.onAction(TreeAction.NewRepository(row))
        viewModel.onAction(TreeAction.ChangeRepository(state(viewModel).repositoryDraft!!.copy(name = "State archive ")))
        viewModel.onAction(TreeAction.SaveRepository)
        advanceUntilIdle()
        assertEquals(listOf(RepositoryEdit(name = "State archive ")), gateway.savedRepositories)
        assertEquals(null, state(viewModel).repositoryDraft)
        assertEquals(listOf("State archive", "Town archive"), state(viewModel).repositories!!.map { it.name })
        assertEquals(2, state(viewModel).sourceDraft!!.repositories.single().repository.repository)

        // Saved: the new citation cites it
        viewModel.onAction(TreeAction.SaveSource)
        advanceUntilIdle()
        assertEquals(listOf(SourceEdit(title = "Census 1851", repositories = listOf(SourceRepository(repository = 2)))), gateway.savedSources)
        assertEquals(null, state(viewModel).sourceDraft)
        assertEquals(9, state(viewModel).citationDraft!!.source)
        assertEquals("Census 1851", state(viewModel).citationDraft!!.sourceTitle)
        assertEquals(listOf("Church book", "Census 1851"), state(viewModel).sources!!.map { it.title })

        // Copied, and pasted in another new citation
        viewModel.onAction(TreeAction.ChangeCitation(state(viewModel).citationDraft!!.copy(page = "p. 3", role = "WITN")))
        viewModel.onAction(TreeAction.CopyCitation)
        viewModel.onAction(TreeAction.CancelCitation)
        viewModel.onAction(TreeAction.AddCitation)
        viewModel.onAction(TreeAction.PasteCitation)
        val pasted = state(viewModel).citationDraft!!
        assertEquals(listOf(9, "Census 1851", "p. 3", "WITN"), listOf(pasted.source, pasted.sourceTitle, pasted.page, pasted.role))
    }

    @Test
    fun aCitedSourceCannotBeDeleted() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.EditSource(1))
        advanceUntilIdle()
        val draft = state(viewModel).sourceDraft!!
        assertFalse(draft.canDelete)
        assertFalse(draft.isChanged)
        viewModel.onAction(TreeAction.DeleteSource)
        assertFalse(state(viewModel).sourceDraft!!.confirmingDelete)
        // Nor a repository a source names
        viewModel.onAction(TreeAction.EditRepository(1))
        assertFalse(state(viewModel).repositoryDraft!!.canDelete)
    }

    @Test
    fun imagesDroppedOnTheMediaTabAreAddedOneByOne() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore(), pickFile = { null })
        advanceUntilIdle()
        val read = mutableListOf<String>()
        fun dropped(name: String, size: Long = 3) = DroppedFile(name, size) {
            read += name
            ByteArray(3)
        }

        viewModel.onAction(
            TreeAction.AddDroppedMedia(
                listOf(
                    dropped("opa_1920.jpg"),
                    dropped("notes.txt"),                                  // not an image: skipped
                    dropped("huge.png", ServiceSettings.maxMediaBytes + 1), // too large: skipped
                    dropped("wedding.png"),
                ),
            ),
        )
        advanceUntilIdle()
        assertEquals(
            listOf(Triple(1, "opa_1920.jpg", "opa 1920"), Triple(1, "wedding.png", proposedMediaTitle("wedding.png"))),
            gateway.addedMedia,
        )
        // Only the accepted files were read
        assertEquals(listOf("opa_1920.jpg", "wedding.png"), read)
        assertEquals(null, state(viewModel).mediaDraft)
    }

    private fun noteItem(viewModel: TreeViewModel, id: Int): NoteItem = allNotes(state(viewModel).person!!).first { it.note.id == id }

    @Test
    fun uploadRetitleAndRemoveAnImage() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        var chosen: PickedFile? = null
        val viewModel = TreeViewModel(gateway, MessageStore(), pickFile = { chosen })
        advanceUntilIdle()

        // Cancelled: nothing opens
        viewModel.onAction(TreeAction.AddMedia)
        advanceUntilIdle()
        assertEquals(null, state(viewModel).mediaDraft)

        chosen = PickedFile("opa_1920.jpg", ByteArray(3))
        viewModel.onAction(TreeAction.AddMedia)
        advanceUntilIdle()
        val draft = state(viewModel).mediaDraft!!
        assertEquals("opa 1920", draft.title)
        assertEquals(3, draft.byteCount)
        viewModel.onAction(TreeAction.ChangeMedia(draft.copy(title = "Opa in 1920 ")))
        viewModel.onAction(TreeAction.SaveMedia)
        advanceUntilIdle()
        assertEquals(listOf(Triple(1, "opa_1920.jpg", "Opa in 1920")), gateway.addedMedia)
        assertEquals(null, state(viewModel).mediaDraft)
        assertEquals(2, state(viewModel).person!!.media.size)

        viewModel.onAction(TreeAction.EditMedia(50))
        val wedding = state(viewModel).mediaDraft!!
        assertEquals("wedding.jpg", wedding.name)
        viewModel.onAction(TreeAction.ChangeMedia(wedding.copy(title = "Our wedding")))
        viewModel.onAction(TreeAction.SaveMedia)
        advanceUntilIdle()
        assertEquals(listOf(ChangeMediaRequest(1, 50, "Our wedding")), gateway.changedMedia)

        viewModel.onAction(TreeAction.EditMedia(50))
        viewModel.onAction(TreeAction.DeleteMedia)
        assertTrue(gateway.deletedMedia.isEmpty())
        viewModel.onAction(TreeAction.DeleteMedia)
        advanceUntilIdle()
        assertEquals(listOf(DeleteMediaRequest(1, 50)), gateway.deletedMedia)
        assertEquals(listOf(51), state(viewModel).person!!.media.map { it.id })
    }

    @Test
    fun renameAndRemoveAnImageInItsViewer() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        gateway.media = listOf(PersonMedia(50, title = "Wedding", people = listOf(MediaPerson(1))), PersonMedia(51, title = "Opa"))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.ShowImage(50))

        viewModel.onAction(TreeAction.SaveImage(MediaDraft(1, 50, "wedding.jpg", title = "  Our wedding ")))
        advanceUntilIdle()
        assertEquals(listOf(ChangeMediaRequest(1, 50, "Our wedding")), gateway.changedMedia)
        assertEquals(50, state(viewModel).imageView!!.media)          // the viewer stays open
        assertEquals("Our wedding", state(viewModel).person!!.media.first { it.id == 50 }.title)

        viewModel.onAction(TreeAction.RemoveImage)
        advanceUntilIdle()
        assertEquals(listOf(DeleteMediaRequest(1, 50)), gateway.deletedMedia)
        assertEquals(null, state(viewModel).imageView)                // and closes when the image is gone
        assertEquals(listOf(51), state(viewModel).person!!.media.map { it.id })
    }

    @Test
    fun addAFather() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val messages = MessageStore()
        val viewModel = TreeViewModel(gateway, messages)
        advanceUntilIdle()
        assertEquals(1, state(viewModel).relations!!.individual.id)
        assertTrue(state(viewModel).relations!!.canAddFather)

        // A child of Robert: in his first family, with his surname
        viewModel.onAction(TreeAction.AddRelative(RelativeKind.CHILD))
        assertEquals(1, state(viewModel).relativeDraft!!.family)
        assertEquals("Williams", state(viewModel).relativeDraft!!.surname)
        viewModel.onAction(TreeAction.CancelRelative)

        // A spouse of Robert: in his family 2, which has no wife yet (Joe is its child)
        viewModel.onAction(TreeAction.AddRelative(RelativeKind.PARTNER))
        assertEquals(2, state(viewModel).relativeDraft!!.family)
        assertEquals("F", state(viewModel).relativeDraft!!.sex)
        assertEquals(listOf("Joe"), state(viewModel).relations!!.childrenOfFamily[2])
        viewModel.onAction(TreeAction.CancelRelative)

        viewModel.onAction(TreeAction.AddRelative(RelativeKind.FATHER))
        val draft = state(viewModel).relativeDraft!!
        assertEquals("Williams", draft.surname)
        viewModel.onAction(TreeAction.ChangeRelative(draft.copy(given = "John ")))
        viewModel.onAction(TreeAction.SaveRelative)
        advanceUntilIdle()
        assertEquals(listOf(AddRelativeRequest(1, RelativeKind.FATHER, given = "John", surname = "Williams", sex = "M")), gateway.addedRelatives)
        assertEquals(null, state(viewModel).relativeDraft)

        // Robert stays selected, now below his father; the father is in his relations
        assertEquals(1, state(viewModel).selectedRow!!.individualId)
        val relations = state(viewModel).relations!!
        assertEquals(listOf(4), relations.parents.map { it.id })
        assertFalse(relations.canAddFather)
        assertTrue(relations.canAddMother)
        assertTrue(state(viewModel).rows.any { it.individualId == 4 })
    }

    @Test
    fun linkAndUnlink() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.Reveal(3))
        advanceUntilIdle()
        assertEquals(mapOf(1 to listOf("Robert Eugene Williams", "Mary Ann Wilson"), 2 to listOf("Robert Eugene Williams")), state(viewModel).relations!!.childFamilies)

        // Robert as father: found by the search (not Joe himself), then his families to choose from
        viewModel.onAction(TreeAction.LinkRelative(RelativeKind.FATHER))
        viewModel.onAction(TreeAction.SearchLink("williams"))
        assertEquals(listOf(1), state(viewModel).linkDraft!!.results!!.map { it.id })
        viewModel.onAction(TreeAction.ChooseLink(state(viewModel).linkDraft!!.results!!.first()))
        val draft = state(viewModel).linkDraft!!
        assertEquals(listOf(null, 1, 2), draft.familyOptions)
        assertEquals(mapOf(1 to "Mary Ann Wilson"), draft.partnerOfFamily)
        viewModel.onAction(TreeAction.SaveLink)
        advanceUntilIdle()
        assertEquals(listOf(LinkRelativeRequest(3, RelativeKind.FATHER, 1)), gateway.linked)
        assertEquals(null, state(viewModel).linkDraft)
        assertTrue(3 in state(viewModel).relations!!.childFamilies)

        // Out of the adoptive family, after a confirmation: the family goes from the tree
        viewModel.onAction(TreeAction.Unlink(2))
        assertEquals(2, state(viewModel).unlinkConfirmation!!.family)
        viewModel.onAction(TreeAction.ConfirmUnlink)
        advanceUntilIdle()
        assertEquals(listOf(UnlinkRequest(3, 2)), gateway.unlinked)
        assertEquals(null, state(viewModel).unlinkConfirmation)
        assertFalse(2 in state(viewModel).relations!!.childFamilies)
        assertEquals(3, state(viewModel).selectedRow!!.individualId)
    }

    @Test
    fun deleteAfterAPreview() = runTest(dispatcher) {
        val gateway = FakeTreeGateway(Result.success(Genealogy(sampleTree)))
        val viewModel = TreeViewModel(gateway, MessageStore())
        advanceUntilIdle()
        viewModel.onAction(TreeAction.Reveal(3))
        advanceUntilIdle()
        assertEquals(3, state(viewModel).relations!!.individual.id)

        viewModel.onAction(TreeAction.DeleteIndividual)
        advanceUntilIdle()
        val confirmation = state(viewModel).deleteConfirmation!!
        assertEquals("Joe Williams (1861–)", confirmation.name)
        assertEquals(listOf(UiText.Plain("Robert Eugene Williams")), confirmation.removedFamilies)
        assertEquals(listOf(UiText.Plain("Robert Eugene Williams, Mary Ann Wilson")), confirmation.keptFamilies)
        assertEquals(listOf(DeleteIndividualRequest(3, preview = true)), gateway.deleteRequests)

        viewModel.onAction(TreeAction.ConfirmDeleteIndividual)
        advanceUntilIdle()
        assertEquals(DeleteIndividualRequest(3), gateway.deleteRequests.last())
        assertEquals(null, state(viewModel).deleteConfirmation)
        // His father is selected; Joe is gone from the tree
        assertEquals(1, state(viewModel).relations!!.individual.id)
        assertTrue(state(viewModel).relations!!.children.isEmpty())
        assertTrue(state(viewModel).rows.none { it.individualId == 3 })
    }
}
