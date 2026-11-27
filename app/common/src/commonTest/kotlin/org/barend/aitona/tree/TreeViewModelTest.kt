package org.barend.aitona.tree

import org.barend.aitona.foundation.UiText
import org.barend.aitona.resources.Res
import org.barend.aitona.foundation.uiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.barend.aitona.foundation.ApiException
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.person.DeleteEventRequest
import org.barend.aitona.person.DeleteNoteRequest
import org.barend.aitona.person.ChangeMediaRequest
import org.barend.aitona.person.DeleteMediaRequest
import org.barend.aitona.person.MediaArrowRequest
import org.barend.aitona.person.MediaPerson
import org.barend.aitona.person.MediaPersonRequest
import org.barend.aitona.person.PersonMedia
import org.barend.aitona.person.AddRelativeRequest
import org.barend.aitona.person.AddRelativeResponse
import org.barend.aitona.person.RelativeKind
import org.barend.aitona.person.DeleteIndividualRequest
import org.barend.aitona.person.DeleteIndividualResponse
import org.barend.aitona.foundation.PickedFile
import org.barend.aitona.person.NoteEdit
import org.barend.aitona.person.NoteRequest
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

    var media = listOf(PersonMedia(50, title = "Wedding", file = "photos/wedding.jpg"))
    val addedMedia = mutableListOf<Triple<Int, String, String>>()
    val changedMedia = mutableListOf<ChangeMediaRequest>()
    val deletedMedia = mutableListOf<DeleteMediaRequest>()

    override suspend fun addMedia(individual: Int, name: String, title: String, bytes: ByteArray): Result<PersonResponse> {
        addedMedia += Triple(individual, name, title)
        media = media + PersonMedia(51, title = title, file = "aitona/x/$name")
        return Result.success(PersonResponse(individual, media = media))
    }

    override suspend fun changeMedia(request: ChangeMediaRequest): Result<PersonResponse> {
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

    override suspend fun exportGedcom(): Result<ExportedFile> = Result.success(ExportedFile("aitona-2026-12-06.ged", "0 HEAD\n0 TRLR\n"))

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
    fun openMediaOpensTheOriginal() = runTest(dispatcher) {
        val opened = mutableListOf<String>()
        val viewModel = TreeViewModel(FakeTreeGateway(Result.success(Genealogy(sampleTree))), MessageStore(), openUrl = { opened += it })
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
        viewModel.onAction(TreeAction.EditNote(30))
        assertEquals(1, state(viewModel).noteDraft!!.citations)
        viewModel.onAction(TreeAction.SaveNote)
        assertEquals(1, gateway.savedNotes.size)
        assertEquals(null, state(viewModel).noteDraft)

        viewModel.onAction(TreeAction.EditNote(30))
        viewModel.onAction(TreeAction.DeleteNote)
        assertTrue(state(viewModel).noteDraft!!.confirmingDelete)
        assertTrue(gateway.deletedNotes.isEmpty())
        viewModel.onAction(TreeAction.DeleteNote)
        advanceUntilIdle()
        assertEquals(listOf(DeleteNoteRequest(1, 30)), gateway.deletedNotes)
        assertEquals(listOf("Emigrated\nin 1850"), state(viewModel).person!!.notes.map { it.text })
    }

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
