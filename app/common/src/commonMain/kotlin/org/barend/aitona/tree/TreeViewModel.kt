package org.barend.aitona.tree

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.message_not_read
import org.barend.aitona.resources.message_relative_added
import org.barend.aitona.resources.message_new_relative_added
import org.barend.aitona.resources.message_deleted
import org.barend.aitona.resources.delete_nobody_else
import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.uiText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.foundation.onRequest
import org.barend.aitona.foundation.log
import org.barend.aitona.person.MEDIA_DISPLAY
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.barend.aitona.person.DeleteEventRequest
import org.barend.aitona.person.EventDraft
import org.barend.aitona.person.EventRequest
import org.barend.aitona.person.DeleteNoteRequest
import org.barend.aitona.person.ChangeMediaRequest
import org.barend.aitona.person.DeleteMediaRequest
import org.barend.aitona.person.ImageView
import org.barend.aitona.person.MediaArrowRequest
import org.barend.aitona.person.MediaDraft
import org.barend.aitona.person.MediaPersonRequest
import org.barend.aitona.person.PersonMedia
import org.barend.aitona.person.RelativeDraft
import org.barend.aitona.person.RelativeKind
import org.barend.aitona.person.AddRelativeResponse
import org.barend.aitona.person.DeleteIndividualRequest
import org.barend.aitona.person.DeleteIndividualResponse
import org.barend.aitona.foundation.PickedFile
import org.barend.aitona.foundation.pickFile as platformPickFile
import org.barend.aitona.person.NoteDraft
import org.barend.aitona.person.NoteRequest
import org.barend.aitona.person.NamesDraft
import org.barend.aitona.person.PersonResponse

data class TreeUiState(
    val rows: List<OutlineRow> = emptyList(),
    val selectedKey: String? = null,
    val mode: TreeMode = TreeMode.Descendants,
    val nodeText: NodeText = NodeText.LIFETIME,
    val isLoading: Boolean = false,
    /** The name of the individual whose ancestors are shown, in pedigree mode */
    val pedigreeOf: String? = null,
    /** The relations of the selected individual, from the tree: shown at once */
    val relations: Relations? = null,
    /** The details of the selected individual, from the service: null while loading */
    val person: PersonResponse? = null,
    val isPersonLoading: Boolean = false,
    /** The results of the last search, null when there is no search */
    val searchResults: List<RelationLink>? = null,
    /** The display copies of images loaded so far, by sha256: the most recent ones */
    val images: Map<String, ImageBitmap> = emptyMap(),
    /** The names of the selected individual while they are edited (the Studio); null otherwise */
    val namesDraft: NamesDraft? = null,
    val isSavingNames: Boolean = false,
    /** The event being edited or added (the Studio); null otherwise */
    val eventDraft: EventDraft? = null,
    val isSavingEvent: Boolean = false,
    /** The note being edited or added (the Studio); null otherwise */
    val noteDraft: NoteDraft? = null,
    val isSavingNote: Boolean = false,
    /** The media file being uploaded or edited (the Studio); null otherwise */
    val mediaDraft: MediaDraft? = null,
    val isSavingMedia: Boolean = false,
    /** The image shown large, with its arrows; null otherwise */
    val imageView: ImageView? = null,
    /** The new relative being entered (the Studio); null otherwise */
    val relativeDraft: RelativeDraft? = null,
    val isSavingRelative: Boolean = false,
    /** What goes when the selected individual is deleted, to confirm (the Studio); null otherwise */
    val deleteConfirmation: DeleteConfirmation? = null,
    val isDeleting: Boolean = false,
    /** While the GEDCOM file is made and saved */
) {
    val selectedRow: OutlineRow? get() = rows.firstOrNull { it.key == selectedKey }
}

/** The preview of deleting an individual, with the other members of the families ("Alice Brown, Peter Smith") */
data class DeleteConfirmation(
    val name: String,
    val preview: DeleteIndividualResponse,
    val removedFamilies: List<UiText>,
    val keptFamilies: List<UiText>,
)

sealed interface TreeAction {
    data class Select(val key: String) : TreeAction
    data class Toggle(val key: String) : TreeAction
    /** The keyboard: up, down, right (expand, or the first child), left (collapse, or the parent) */
    data object Up : TreeAction
    data object Down : TreeAction
    data object Right : TreeAction
    data object Left : TreeAction
    data class SetNodeText(val nodeText: NodeText) : TreeAction
    /** The ancestors of the selected individual */
    data object ShowPedigree : TreeAction
    data object ShowDescendants : TreeAction
    /** Select an individual (a relation of the selected one), expanding the tree to show them */
    data class Reveal(val individualId: Int) : TreeAction
    data class Search(val query: String) : TreeAction
    data object ClearSearch : TreeAction
    /** Load the display copy of an image (by sha256), when it comes into view */
    data class LoadImage(val sha256: String) : TreeAction
    /** Open a media file outside the app, in the browser */
    data class OpenMedia(val sha256: String) : TreeAction
    /** Edit the names of the selected individual: the editor opens with its loaded details */
    data object EditNames : TreeAction
    data class ChangeNames(val draft: NamesDraft) : TreeAction
    data object SaveNames : TreeAction
    data object CancelNames : TreeAction
    /** Edit an event of the selected individual (or of one of their families) */
    data class EditEvent(val id: Int) : TreeAction
    data object AddEvent : TreeAction
    data class ChangeEvent(val draft: EventDraft) : TreeAction
    data object SaveEvent : TreeAction
    /** The first time: ask to confirm; the second time: delete */
    data object DeleteEvent : TreeAction
    data object CancelEvent : TreeAction
    /** Edit a note of the selected individual (or of one of their families), by its id */
    data class EditNote(val id: Int) : TreeAction
    data object AddNote : TreeAction
    data class ChangeNote(val draft: NoteDraft) : TreeAction
    data object SaveNote : TreeAction
    /** The first time: ask to confirm; the second time: delete */
    data object DeleteNote : TreeAction
    data object CancelNote : TreeAction
    /** Choose a file to upload for the selected individual; the editor opens with it */
    data object AddMedia : TreeAction
    /** Edit a media file of the selected individual, by its multimedia object */
    data class EditMedia(val id: Int) : TreeAction
    data class ChangeMedia(val draft: MediaDraft) : TreeAction
    data object SaveMedia : TreeAction
    /** The first time: ask to confirm; the second time: remove */
    data object DeleteMedia : TreeAction
    data object CancelMedia : TreeAction
    /** Show an image of the selected individual large, with the arrows to the people on it */
    data class ShowImage(val media: Int) : TreeAction
    data object CloseImage : TreeAction
    /** The Studio: a click on the image places the arrow of [person] */
    data class PlaceArrowOf(val person: Int) : TreeAction
    /** The arrow to [person] on the image shown, at [x], [y] (relative, 0..1); removed when null */
    data class SetArrow(val person: Int, val x: Double?, val y: Double?) : TreeAction
    /** Search for someone to add to the image shown */
    data class SearchImagePerson(val query: String) : TreeAction
    /** [person] is on the image shown too: it is linked to them; or no longer */
    data class AddImagePerson(val person: Int) : TreeAction
    data class RemoveImagePerson(val person: Int) : TreeAction
    /** Add a new individual as a relative of the selected one: the editor opens */
    data class AddRelative(val kind: RelativeKind) : TreeAction
    data class ChangeRelative(val draft: RelativeDraft) : TreeAction
    data object SaveRelative : TreeAction
    data object CancelRelative : TreeAction
    /** Delete the selected individual: first what would go, to confirm */
    data object DeleteIndividual : TreeAction
    data object ConfirmDeleteIndividual : TreeAction
    data object CancelDeleteIndividual : TreeAction
    /** The whole tree as a GEDCOM file, saved where the user chooses */
}

/** An individual as a link: to show and to select */
data class RelationLink(val id: Int, val text: String, val sex: String?, val adopted: Boolean = false)

/** The selected individual and their nearest relations, after the right column of the Delphi version */
data class Relations(
    val individual: RelationLink,
    val parents: List<RelationLink>,
    val spouses: List<RelationLink>,
    val children: List<RelationLink>,
    /** The partner per family, to name with a family event or note */
    val partnerOfFamily: Map<Int, RelationLink>,
    /** The families in which the individual is husband or wife, those without a partner too */
    val families: List<Int> = emptyList(),
    /** No father (mother) in the family in which the individual is a natural child, or no such family */
    val canAddFather: Boolean = true,
    /** The first names of the children per family of the individual, to tell families without partner apart */
    val childrenOfFamily: Map<Int, List<String>> = emptyMap(),
    val canAddMother: Boolean = true,
)

/** How long the selection must stay before its details are loaded: browsing with the arrow keys loads nothing */
const val PERSON_LOAD_DELAY_MS = 200L

/** How many display copies stay in memory (about 1-4 MB each, decoded) */
const val MAX_CACHED_IMAGES = 40

class TreeViewModel(
    private val gateway: TreeGateway,
    private val messages: MessageStore,
    /** Opens a URL outside the app; from the screen (LocalUriHandler) */
    private val openUrl: (String) -> Unit = {},
    /** Lets the user choose a file; null when cancelled */
    private val pickFile: suspend () -> PickedFile? = ::platformPickFile,
    /** The Reload of the settings */
    refresh: RefreshSignal? = null,
) : ViewModel() {
    val treeUiState: StateFlow<TreeUiState>
        field = MutableStateFlow(TreeUiState())

    private var genealogy: Genealogy? = null

    /** The expanded rows per mode; the descendants keep theirs while a pedigree is shown */
    private var descendantsExpanded: Set<String> = emptySet()
    private var descendantsSelected: String? = null
    private var pedigreeExpanded: Set<String> = emptySet()

    private var loadJob: Job? = null

    init {
        reload()
        loadDetailsOfSelection()
        refresh.onRequest(viewModelScope) { reload() }
    }

    fun onAction(action: TreeAction) = when (action) {
        is TreeAction.Select -> select(action.key)
        is TreeAction.Toggle -> toggle(action.key)
        TreeAction.Up -> moveSelection(-1)
        TreeAction.Down -> moveSelection(+1)
        TreeAction.Right -> right()
        TreeAction.Left -> left()
        is TreeAction.SetNodeText -> refresh(nodeText = action.nodeText)
        TreeAction.ShowPedigree -> showPedigree()
        TreeAction.ShowDescendants -> showDescendants()
        is TreeAction.Reveal -> reveal(action.individualId)
        is TreeAction.Search -> runSearch(action.query)
        TreeAction.ClearSearch -> treeUiState.update { it.copy(searchResults = null) }
        is TreeAction.LoadImage -> loadImage(action.sha256)
        is TreeAction.OpenMedia -> openMedia(action.sha256)
        TreeAction.EditNames -> treeUiState.update { state -> state.copy(namesDraft = state.person?.let { NamesDraft.of(it) }) }
        is TreeAction.ChangeNames -> treeUiState.update { it.copy(namesDraft = action.draft) }
        TreeAction.SaveNames -> saveNames()
        TreeAction.CancelNames -> treeUiState.update { it.copy(namesDraft = null) }
        is TreeAction.EditEvent -> treeUiState.update { state ->
            val event = state.person?.events?.firstOrNull { it.id == action.id }
            state.copy(eventDraft = event?.let { EventDraft.of(state.person.id, it) })
        }
        TreeAction.AddEvent -> treeUiState.update { state -> state.copy(eventDraft = state.person?.let { EventDraft.new(it.id) }) }
        is TreeAction.ChangeEvent -> treeUiState.update { it.copy(eventDraft = action.draft) }
        TreeAction.SaveEvent -> saveEvent()
        TreeAction.DeleteEvent -> deleteEvent()
        TreeAction.CancelEvent -> treeUiState.update { it.copy(eventDraft = null) }
        is TreeAction.EditNote -> treeUiState.update { state ->
            val note = state.person?.notes?.firstOrNull { it.id == action.id }
            state.copy(noteDraft = note?.let { NoteDraft.of(state.person.id, it) })
        }
        TreeAction.AddNote -> treeUiState.update { state -> state.copy(noteDraft = state.person?.let { NoteDraft.new(it.id) }) }
        is TreeAction.ChangeNote -> treeUiState.update { it.copy(noteDraft = action.draft) }
        TreeAction.SaveNote -> saveNote()
        TreeAction.DeleteNote -> deleteNote()
        TreeAction.CancelNote -> treeUiState.update { it.copy(noteDraft = null) }
        TreeAction.AddMedia -> addMedia()
        is TreeAction.AddRelative -> treeUiState.update { state -> state.copy(relativeDraft = newRelative(action.kind)) }
        is TreeAction.ChangeRelative -> treeUiState.update { it.copy(relativeDraft = action.draft) }
        TreeAction.SaveRelative -> saveRelative()
        TreeAction.CancelRelative -> treeUiState.update { it.copy(relativeDraft = null) }
        TreeAction.DeleteIndividual -> previewDelete()
        TreeAction.ConfirmDeleteIndividual -> deleteIndividual()
        TreeAction.CancelDeleteIndividual -> treeUiState.update { it.copy(deleteConfirmation = null) }
        is TreeAction.EditMedia -> treeUiState.update { state ->
            val media = state.person?.media?.firstOrNull { it.id == action.id }
            state.copy(mediaDraft = media?.let { MediaDraft.of(state.person.id, it) })
        }
        is TreeAction.ChangeMedia -> treeUiState.update { it.copy(mediaDraft = action.draft) }
        TreeAction.SaveMedia -> saveMedia()
        TreeAction.DeleteMedia -> deleteMedia()
        TreeAction.CancelMedia -> {
            pickedFile = null
            treeUiState.update { it.copy(mediaDraft = null) }
        }
        is TreeAction.ShowImage -> showImage(action.media)
        TreeAction.CloseImage -> treeUiState.update { it.copy(imageView = null) }
        is TreeAction.PlaceArrowOf -> treeUiState.update { state ->
            state.copy(imageView = state.imageView?.copy(placing = action.person))
        }
        is TreeAction.SetArrow -> changeImage { view ->
            gateway.setArrow(MediaArrowRequest(view.individual, view.media, action.person, action.x, action.y))
        }
        is TreeAction.SearchImagePerson -> searchImagePerson(action.query)
        is TreeAction.AddImagePerson -> changeImage(placeNext = action.person) { view ->
            gateway.linkMediaPerson(MediaPersonRequest(view.individual, view.media, action.person))
        }
        is TreeAction.RemoveImagePerson -> changeImage { view ->
            gateway.linkMediaPerson(MediaPersonRequest(view.individual, view.media, action.person, remove = true))
        }
    }

    private fun showImage(media: Int) = treeUiState.update { state ->
        val person = state.person ?: return@update state
        val item = person.media.firstOrNull { it.id == media } ?: return@update state
        val placing = person.id.takeIf { id -> item.people.any { it.id == id } }
        state.copy(imageView = ImageView(person.id, media, names = peopleNames(item), placing = placing))
    }

    /** The names of the people on an image, as the tree shows them */
    private fun peopleNames(item: PersonMedia): Map<Int, String> {
        val loaded = genealogy
        return item.people.associate { person ->
            person.id to (loaded?.get(person.id)?.let { nodeText(it, NodeText.LIFETIME) } ?: "#${person.id}")
        }
    }

    /** People to add to the image: found as the search of the tree finds them, but not who is on it already */
    private fun searchImagePerson(query: String) {
        val loaded = genealogy ?: return
        val view = treeUiState.value.imageView ?: return
        val results = if (query.isBlank()) null else search(loaded, query)
            .filter { it !in view.names }
            .mapNotNull { id -> loaded[id]?.let { RelationLink(id, nodeText(it, NodeText.LIFETIME), it.sex) } }
        treeUiState.update { it.copy(imageView = it.imageView?.copy(searchResults = results)) }
    }

    /**
     * Changes the arrows or the people of the image shown; then it shows the new state. A click
     * places the arrow of [placeNext], else of the one before, else of the individual (who must be
     * on the image). It closes when the image is no longer the individual's.
     */
    private fun changeImage(placeNext: Int? = null, call: suspend (ImageView) -> Result<PersonResponse>) {
        val view = treeUiState.value.imageView ?: return
        if (view.isSaving) return
        treeUiState.update { it.copy(imageView = view.copy(isSaving = true)) }
        viewModelScope.launch {
            call(view).fold(
                onSuccess = { person ->
                    treeUiState.update { state ->
                        val current = state.imageView ?: return@update state
                        val item = person.media.firstOrNull { it.id == current.media }
                        val next = item?.let {
                            val onImage = it.people.map { person -> person.id }
                            val placing = listOfNotNull(placeNext, current.placing, current.individual).firstOrNull { p -> p in onImage }
                            current.copy(names = peopleNames(it), placing = placing, searchResults = null, isSaving = false)
                        }
                        state.copy(imageView = next)
                    }
                    personSaved(person)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(imageView = it.imageView?.copy(isSaving = false)) }
                    messages.show(error)
                },
            )
        }
    }

    private fun saveNames() {
        val draft = treeUiState.value.namesDraft ?: return
        if (treeUiState.value.isSavingNames) return
        draft.problem?.let {
            messages.show(it, isError = true)
            return
        }
        if (!draft.isChanged) {
            treeUiState.update { it.copy(namesDraft = null) }
            return
        }
        treeUiState.update { it.copy(isSavingNames = true) }
        viewModelScope.launch {
            gateway.saveNames(draft.request()).fold(
                onSuccess = { person -> namesSaved(person) },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingNames = false) }
                    messages.show(error)
                },
            )
        }
    }

    private fun saveEvent() {
        val draft = treeUiState.value.eventDraft ?: return
        if (treeUiState.value.isSavingEvent) return
        draft.problem?.let {
            messages.show(it, isError = true)
            return
        }
        if (!draft.isChanged) {
            treeUiState.update { it.copy(eventDraft = null) }
            return
        }
        changeEvent { gateway.saveEvent(EventRequest(draft.individual, draft.edit)) }
    }

    private fun deleteEvent() {
        val draft = treeUiState.value.eventDraft ?: return
        val id = draft.id ?: return
        if (treeUiState.value.isSavingEvent) return
        if (!draft.confirmingDelete) {
            treeUiState.update { it.copy(eventDraft = draft.copy(confirmingDelete = true)) }
            return
        }
        changeEvent { gateway.deleteEvent(DeleteEventRequest(draft.individual, id)) }
    }

    /** Saves or deletes the event of the editor; it closes when that worked */
    private fun changeEvent(call: suspend () -> Result<PersonResponse>) {
        treeUiState.update { it.copy(isSavingEvent = true) }
        viewModelScope.launch {
            call().fold(
                onSuccess = { person ->
                    treeUiState.update { it.copy(eventDraft = null, isSavingEvent = false) }
                    personSaved(person)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingEvent = false) }
                    messages.show(error)
                },
            )
        }
    }

    private fun saveNote() {
        val draft = treeUiState.value.noteDraft ?: return
        if (treeUiState.value.isSavingNote) return
        draft.problem?.let {
            messages.show(it, isError = true)
            return
        }
        if (!draft.isChanged) {
            treeUiState.update { it.copy(noteDraft = null) }
            return
        }
        changeNote { gateway.saveNote(NoteRequest(draft.individual, draft.edit)) }
    }

    private fun deleteNote() {
        val draft = treeUiState.value.noteDraft ?: return
        val id = draft.id ?: return
        if (treeUiState.value.isSavingNote) return
        if (!draft.confirmingDelete) {
            treeUiState.update { it.copy(noteDraft = draft.copy(confirmingDelete = true)) }
            return
        }
        changeNote { gateway.deleteNote(DeleteNoteRequest(draft.individual, id)) }
    }

    /** Saves or deletes the note of the editor; it closes when that worked */
    private fun changeNote(call: suspend () -> Result<PersonResponse>) {
        treeUiState.update { it.copy(isSavingNote = true) }
        viewModelScope.launch {
            call().fold(
                onSuccess = { person ->
                    treeUiState.update { it.copy(noteDraft = null, isSavingNote = false) }
                    personSaved(person)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingNote = false) }
                    messages.show(error)
                },
            )
        }
    }

    /**
     * A new relative of the selected individual, with what can be guessed: the surname of a father,
     * sibling or child (the father's), the opposite sex for a spouse, the first family for a child,
     * and the first family without partner for a spouse
     */
    private fun newRelative(kind: RelativeKind): RelativeDraft? {
        val loaded = genealogy ?: return null
        val id = treeUiState.value.relations?.individual?.id ?: return null
        val individual = loaded[id] ?: return null
        val families = loaded.partnerFamilyIds(id)
        val family = when (kind) {
            RelativeKind.CHILD -> families.firstOrNull()
            // A family without partner first: the new partner becomes the other parent of its children
            RelativeKind.PARTNER -> families.firstOrNull { loaded.partnerIn(it, id) == null }
            else -> null
        }
        val surname = when (kind) {
            RelativeKind.FATHER, RelativeKind.SIBLING -> individual.surname
            RelativeKind.CHILD ->
                if (individual.sex == "M" || family == null) individual.surname
                else loaded.partnerIn(family, id)?.let { loaded[it] }?.takeIf { it.sex == "M" }?.surname ?: individual.surname
            RelativeKind.MOTHER, RelativeKind.PARTNER -> null
        }
        val sex = when {
            kind != RelativeKind.PARTNER -> "U"
            individual.sex == "M" -> "F"
            individual.sex == "F" -> "M"
            else -> "U"
        }
        return RelativeDraft(id, kind, family, surname = surname.orEmpty(), sex = sex)
    }

    private fun saveRelative() {
        val draft = treeUiState.value.relativeDraft ?: return
        if (treeUiState.value.isSavingRelative) return
        draft.problem?.let {
            messages.show(it, isError = true)
            return
        }
        treeUiState.update { it.copy(isSavingRelative = true) }
        viewModelScope.launch {
            gateway.addRelative(draft.request).fold(
                onSuccess = { response ->
                    treeUiState.update { it.copy(relativeDraft = null, isSavingRelative = false) }
                    relativeAdded(response)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingRelative = false) }
                    messages.show(error)
                },
            )
        }
    }

    /**
     * The new relative in the tree. The selected individual stays selected; when their place in the
     * tree changed (a new parent: no longer a root), at their new place.
     */
    private fun relativeAdded(response: AddRelativeResponse) {
        genealogy = genealogy?.withRelative(response.added, response.family)
        personSaved(response.person)
        val id = response.person.id
        if (treeUiState.value.selectedRow?.individualId != id) reveal(id)
        val name = response.added.name?.takeIf { it.isNotBlank() }
        if (name != null) messages.show(Res.string.message_relative_added, name)
        else messages.show(Res.string.message_new_relative_added)
    }

    private fun previewDelete() {
        val loaded = genealogy ?: return
        val id = treeUiState.value.relations?.individual?.id ?: return
        if (treeUiState.value.isDeleting) return
        treeUiState.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            gateway.deleteIndividual(DeleteIndividualRequest(id, preview = true)).fold(
                onSuccess = { preview ->
                    fun members(family: Int): UiText {
                        val f = loaded.family(family) ?: return UiText.Plain("?")
                        val others = (listOfNotNull(f.husband, f.wife) + f.children.map { it.id }).filter { it != id }
                        val names = others.map { loaded[it]?.name?.takeIf { n -> n.isNotBlank() } ?: UNKNOWN_NAME }
                        return if (names.isEmpty()) uiText(Res.string.delete_nobody_else)
                        else UiText.Plain(names.take(3).joinToString(", ") + if (names.size > 3) ", …" else "")
                    }
                    val confirmation = DeleteConfirmation(
                        name = loaded[id]?.let { nodeText(it, NodeText.LIFETIME) } ?: UNKNOWN_NAME,
                        preview = preview,
                        removedFamilies = preview.removedFamilies.map(::members),
                        keptFamilies = preview.keptFamilies.map { members(it.id) },
                    )
                    treeUiState.update { it.copy(deleteConfirmation = confirmation, isDeleting = false) }
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isDeleting = false) }
                    messages.show(error)
                },
            )
        }
    }

    private fun deleteIndividual() {
        val confirmation = treeUiState.value.deleteConfirmation ?: return
        if (treeUiState.value.isDeleting) return
        val id = confirmation.preview.individual
        // Afterwards: a parent, else a spouse, else a child is selected
        val next = treeUiState.value.relations?.let { r -> (r.parents + r.spouses + r.children).firstOrNull()?.id }
        treeUiState.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            gateway.deleteIndividual(DeleteIndividualRequest(id)).fold(
                onSuccess = { response ->
                    treeUiState.update { it.copy(deleteConfirmation = null, isDeleting = false) }
                    individualDeleted(response, next)
                    messages.show(Res.string.message_deleted, confirmation.name)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isDeleting = false) }
                    messages.show(error)
                },
            )
        }
    }

    private fun individualDeleted(response: DeleteIndividualResponse, next: Int?) {
        val loaded = genealogy ?: return
        genealogy = loaded.withoutIndividual(response.individual, response.removedFamilies, response.keptFamilies)
        refresh()
        if (next != null && genealogy?.get(next) != null) reveal(next)
    }

    /** The chosen file while its editor is open: not in the state, which is compared often */
    private var pickedFile: PickedFile? = null

    private fun addMedia() {
        val individual = treeUiState.value.person?.id ?: return
        viewModelScope.launch {
            val file = runCatching { pickFile() }.getOrElse { error ->
                messages.show(Res.string.message_not_read, error.message.orEmpty(), isError = true)
                null
            } ?: return@launch
            pickedFile = file
            treeUiState.update { it.copy(mediaDraft = MediaDraft.new(individual, file.name, file.bytes.size.toLong())) }
        }
    }

    private fun saveMedia() {
        val draft = treeUiState.value.mediaDraft ?: return
        if (treeUiState.value.isSavingMedia) return
        draft.problem?.let {
            messages.show(it, isError = true)
            return
        }
        val id = draft.id
        when {
            id == null -> {
                val file = pickedFile ?: return
                changeMedia { gateway.addMedia(draft.individual, file.name, draft.title.trim(), file.bytes) }
            }
            draft.isChanged -> changeMedia { gateway.changeMedia(ChangeMediaRequest(draft.individual, id, draft.title)) }
            else -> treeUiState.update { it.copy(mediaDraft = null) }
        }
    }

    private fun deleteMedia() {
        val draft = treeUiState.value.mediaDraft ?: return
        val id = draft.id ?: return
        if (treeUiState.value.isSavingMedia) return
        if (!draft.confirmingDelete) {
            treeUiState.update { it.copy(mediaDraft = draft.copy(confirmingDelete = true)) }
            return
        }
        changeMedia { gateway.deleteMedia(DeleteMediaRequest(draft.individual, id)) }
    }

    /** Uploads, changes or removes the media file of the editor; it closes when that worked */
    private fun changeMedia(call: suspend () -> Result<PersonResponse>) {
        treeUiState.update { it.copy(isSavingMedia = true) }
        viewModelScope.launch {
            call().fold(
                onSuccess = { person ->
                    pickedFile = null
                    treeUiState.update { it.copy(mediaDraft = null, isSavingMedia = false) }
                    personSaved(person)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingMedia = false) }
                    messages.show(error)
                },
            )
        }
    }

    /** The new names: the editor closes */
    private fun namesSaved(person: PersonResponse) {
        treeUiState.update { it.copy(namesDraft = null, isSavingNames = false) }
        personSaved(person)
    }

    /**
     * The new details of an individual after a change, and what the tree shows of them: the main
     * name, birth and death; in its rows and in the relations.
     */
    private fun personSaved(person: PersonResponse) {
        val main = person.names.firstOrNull()
        val changed = genealogy
            ?.renamed(person.id, main?.name, main?.surname)
            ?.withLifetime(person.id, lifetimeEvent(person, "BIRT"), lifetimeEvent(person, "DEAT"))
        genealogy = changed
        treeUiState.update { state ->
            val isSelected = state.relations?.individual?.id == person.id
            state.copy(
                person = if (isSelected) person else state.person,
                relations = if (isSelected && changed != null) relations(changed, person.id) else state.relations,
            )
        }
        refresh()
    }

    /** As the tree index has it: the individual's own first event with [code] (by id) */
    private fun lifetimeEvent(person: PersonResponse, code: String): TreeEvent? =
        person.events.filter { it.code == code && it.family == null }.minByOrNull { it.id }
            ?.let { TreeEvent(it.date, it.sortDate, it.place) }

    private val loadingImages = mutableSetOf<String>()

    private fun loadImage(sha256: String) {
        if (sha256 in treeUiState.value.images || !loadingImages.add(sha256)) return
        viewModelScope.launch {
            gateway.media(sha256, MEDIA_DISPLAY)
                .mapCatching { bytes -> withContext(Dispatchers.Default) { bytes.decodeToImageBitmap() } }
                .fold(
                    onSuccess = { bitmap ->
                        // The oldest go first: a map keeps the order in which they were added
                        treeUiState.update { state ->
                            val images = (state.images - sha256) + (sha256 to bitmap)
                            state.copy(images = images.entries.toList().takeLast(MAX_CACHED_IMAGES).associate { it.toPair() })
                        }
                    },
                    onFailure = { error -> log("Image $sha256 not loaded: ${error.message}") },
                )
            loadingImages.remove(sha256)
        }
    }

    /** The results as links; the first one selected, as in the Delphi version */
    private fun runSearch(query: String) {
        val loaded = genealogy ?: return
        if (query.isBlank()) {
            treeUiState.update { it.copy(searchResults = null) }
            return
        }
        val results = search(loaded, query).mapNotNull { id ->
            loaded[id]?.let { RelationLink(id, nodeText(it, NodeText.LIFETIME), it.sex) }
        }
        treeUiState.update { it.copy(searchResults = results) }
        results.firstOrNull()?.let { reveal(it.id) }
    }

    /** The original, by a short-lived link: the browser or viewer cannot send the token */
    private fun openMedia(sha256: String) {
        viewModelScope.launch {
            gateway.mediaLink(sha256).fold(
                onSuccess = { url -> runCatching { openUrl(url) }.onFailure { messages.show(it) } },
                onFailure = { error -> messages.show(error) },
            )
        }
    }

    private fun reload() {
        loadJob?.cancel()   // a newer request overtakes an older one
        treeUiState.update { it.copy(isLoading = true) }
        loadJob = viewModelScope.launch {
            gateway.tree().fold(
                onSuccess = { loaded ->
                    genealogy = loaded
                    descendantsExpanded = emptySet()
                    descendantsSelected = null
                    pedigreeExpanded = emptySet()
                    val rows = outlineRows(loaded, TreeMode.Descendants, emptySet(), treeUiState.value.nodeText)
                    treeUiState.update {
                        it.copy(
                            rows = rows, selectedKey = rows.firstOrNull()?.key, mode = TreeMode.Descendants,
                            isLoading = false, pedigreeOf = null, searchResults = null,
                        )
                    }
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isLoading = false) }
                    messages.show(error)
                },
            )
        }
    }

    private var expanded: Set<String>
        get() = if (treeUiState.value.mode == TreeMode.Descendants) descendantsExpanded else pedigreeExpanded
        set(value) {
            if (treeUiState.value.mode == TreeMode.Descendants) descendantsExpanded = value else pedigreeExpanded = value
        }

    /** New rows after a change of the expanded rows, the mode or the node text; one state update. */
    private fun refresh(
        mode: TreeMode = treeUiState.value.mode,
        nodeText: NodeText = treeUiState.value.nodeText,
        selectedKey: String? = treeUiState.value.selectedKey,
    ) {
        val loaded = genealogy ?: return
        val modeExpanded = if (mode == TreeMode.Descendants) descendantsExpanded else pedigreeExpanded
        val rows = outlineRows(loaded, mode, modeExpanded, nodeText)
        val selected = selectedKey?.takeIf { key -> rows.any { it.key == key } } ?: rows.firstOrNull()?.key
        val pedigreeOf = (mode as? TreeMode.Pedigree)?.let { loaded[it.individualId]?.name }
        treeUiState.update {
            it.copy(rows = rows, mode = mode, nodeText = nodeText, selectedKey = selected, pedigreeOf = pedigreeOf)
        }
    }

    private fun select(key: String) {
        if (treeUiState.value.rows.any { it.key == key }) treeUiState.update { it.copy(selectedKey = key) }
    }

    private fun toggle(key: String) {
        val row = treeUiState.value.rows.firstOrNull { it.key == key } ?: return
        if (!row.expandable) return
        expanded = if (row.expanded) expanded - key else expanded + key
        refresh(selectedKey = key)
    }

    private fun moveSelection(delta: Int) {
        val rows = treeUiState.value.rows
        if (rows.isEmpty()) return
        val index = rows.indexOfFirst { it.key == treeUiState.value.selectedKey }
        val next = (if (index < 0) 0 else index + delta).coerceIn(0, rows.lastIndex)
        treeUiState.update { it.copy(selectedKey = rows[next].key) }
    }

    private fun right() {
        val row = treeUiState.value.selectedRow ?: return
        when {
            row.expandable && !row.expanded -> toggle(row.key)
            row.expanded -> moveSelection(+1)   // the first child follows its parent
        }
    }

    private fun left() {
        val row = treeUiState.value.selectedRow ?: return
        if (row.expanded) toggle(row.key)
        else parentKey(row.key)?.let { select(it) }
    }

    private fun showPedigree() {
        val state = treeUiState.value
        val id = state.selectedRow?.individualId ?: return
        if (state.mode == TreeMode.Descendants) descendantsSelected = state.selectedKey
        val mode = TreeMode.Pedigree(id)
        val top = topKey(mode, id)
        pedigreeExpanded = setOf(top)
        refresh(mode = mode, selectedKey = top)
    }

    private fun showDescendants() {
        if (treeUiState.value.mode == TreeMode.Descendants) return
        refresh(mode = TreeMode.Descendants, selectedKey = descendantsSelected)
    }

    private fun reveal(individualId: Int) {
        val loaded = genealogy ?: return
        var mode = treeUiState.value.mode
        var key = keyOf(loaded, mode, individualId)
        if (key == null && mode != TreeMode.Descendants) {
            // Not an ancestor of the one whose pedigree is shown: to the descendants
            mode = TreeMode.Descendants
            key = keyOf(loaded, mode, individualId)
        }
        if (key == null) return
        if (mode == TreeMode.Descendants) descendantsExpanded += keysAbove(key)
        else pedigreeExpanded += keysAbove(key)
        refresh(mode = mode, selectedKey = key)
    }

    /** On every change of the selected individual: the relations at once, the details after a pause */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun loadDetailsOfSelection() {
        viewModelScope.launch {
            treeUiState.map { it.selectedRow?.individualId }.distinctUntilChanged().collectLatest { id ->
                val loaded = genealogy
                val relations = if (id != null && loaded != null) relations(loaded, id) else null
                treeUiState.update { it.copy(relations = relations, person = null, isPersonLoading = relations != null) }
                if (relations == null) return@collectLatest
                delay(PERSON_LOAD_DELAY_MS)
                gateway.person(relations.individual.id).fold(
                    onSuccess = { person -> treeUiState.update { it.copy(person = person, isPersonLoading = false) } },
                    onFailure = { error ->
                        treeUiState.update { it.copy(isPersonLoading = false) }
                        messages.show(error)
                    },
                )
            }
        }
    }

    private fun relations(genealogy: Genealogy, id: Int): Relations? {
        val individual = genealogy[id] ?: return null
        fun link(other: Int, adopted: Boolean = false) = genealogy[other]?.let {
            RelationLink(other, nodeText(it, NodeText.LIFETIME), it.sex, adopted)
        }
        val families = genealogy.partnerFamilyIds(id)
        return Relations(
            individual = RelationLink(id, nodeText(individual, NodeText.LIFETIME), individual.sex),
            parents = genealogy.parents(id).mapNotNull { link(it) },
            spouses = genealogy.partners(id).mapNotNull { link(it) },
            children = genealogy.children(id).mapNotNull { link(it.id, it.adopted) },
            partnerOfFamily = families.mapNotNull { f -> genealogy.partnerIn(f, id)?.let { p -> link(p)?.let { f to it } } }.toMap(),
            families = families,
            canAddFather = genealogy.birthFamily(id)?.husband == null,
            childrenOfFamily = families.associateWith { f ->
                genealogy.childrenOf(f).mapNotNull { genealogy[it]?.name?.substringBefore(' ')?.takeIf { n -> n.isNotBlank() } }
            },
            canAddMother = genealogy.birthFamily(id)?.wife == null,
        )
    }
}
