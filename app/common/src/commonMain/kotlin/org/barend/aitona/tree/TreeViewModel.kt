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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.LocalStorage
import org.barend.aitona.foundation.StorageEntries
import org.barend.aitona.charts.ChartTab
import org.barend.aitona.charts.FAMILY_GENERATIONS
import org.barend.aitona.foundation.isEditConflict
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.foundation.UrlRequests
import org.barend.aitona.foundation.onRequest
import org.barend.aitona.foundation.log
import org.barend.aitona.person.MEDIA_DISPLAY
import org.barend.aitona.person.displayName
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.barend.aitona.person.DeleteEventRequest
import org.barend.aitona.person.OwnEventType
import org.barend.aitona.person.needsType
import org.barend.aitona.person.EventDraft
import org.barend.aitona.person.EventRequest
import org.barend.aitona.person.DeleteNoteRequest
import org.barend.aitona.person.ChangeMediaRequest
import org.barend.aitona.person.DeleteMediaRequest
import org.barend.aitona.person.ImageView
import org.barend.aitona.person.MediaArrowRequest
import org.barend.aitona.person.MediaPortraitRequest
import org.barend.aitona.person.Crop
import org.barend.aitona.person.firstPortraitCrop
import org.barend.aitona.person.portraitOf
import org.barend.aitona.person.cropPortrait
import org.barend.aitona.person.scaledDown
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.barend.aitona.person.MediaDraft
import org.barend.aitona.person.canHaveDisplay
import org.barend.aitona.person.contentTypeOf
import org.barend.aitona.person.proposedMediaTitle
import org.barend.aitona.person.MediaPersonRequest
import org.barend.aitona.person.PersonMedia
import org.barend.aitona.person.RelativeDraft
import org.barend.aitona.person.RelativeKind
import org.barend.aitona.person.AddRelativeResponse
import org.barend.aitona.person.DeleteIndividualRequest
import org.barend.aitona.person.DeleteIndividualResponse
import org.barend.aitona.foundation.DroppedFile
import org.barend.aitona.foundation.PickedFile
import org.barend.aitona.resources.message_media_added
import org.barend.aitona.resources.message_media_skipped
import org.barend.aitona.foundation.pickFile as platformPickFile
import org.barend.aitona.person.NoteDraft
import org.barend.aitona.person.NoteTarget
import org.barend.aitona.person.NoteItem
import org.barend.aitona.person.CitationDraft
import org.barend.aitona.person.CitationItem
import org.barend.aitona.person.CitationRequest
import org.barend.aitona.person.DeleteCitationRequest
import org.barend.aitona.person.MoveCitationRequest
import org.barend.aitona.person.SourceSummary
import org.barend.aitona.person.MoveNoteRequest
import org.barend.aitona.person.NoteRequest
import org.barend.aitona.person.NamesDraft
import org.barend.aitona.person.LinkDraft
import org.barend.aitona.person.SourceDraft
import org.barend.aitona.person.RepositoryDraft
import org.barend.aitona.person.RepositorySummary
import org.barend.aitona.person.CitationEdit
import org.barend.aitona.person.sourceTitle
import org.barend.aitona.resources.message_citation_copied
import org.barend.aitona.resources.message_source_deleted
import org.barend.aitona.resources.message_repository_deleted
import org.barend.aitona.person.UnlinkConfirmation
import org.barend.aitona.person.UnlinkRequest
import org.barend.aitona.person.SortChildrenRequest
import org.barend.aitona.person.FamiliesResponse
import org.barend.aitona.resources.message_linked
import org.barend.aitona.resources.message_unlinked
import org.barend.aitona.resources.message_children_sorted
import org.barend.aitona.resources.unlink_confirm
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
    /** The display copies of images loaded so far, by sha256: the most recent ones (the viewer, the portrait) */
    val images: Map<String, ImageBitmap> = emptyMap(),
    /** The thumbnails of the media grid, by sha256: those of the individual shown, and the most recent others */
    val thumbnails: Map<String, ImageBitmap> = emptyMap(),
    /** The files (sha256) whose display copy could not be loaded: shown without a preview, not as loading forever */
    val failedMedia: Set<String> = emptySet(),
    /** The portraits for the charts, small and cropped: the most recent ones */
    val portraits: Map<TreePortrait, ImageBitmap> = emptyMap(),
    /** The names of the selected individual while they are edited (the Studio); null otherwise */
    val namesDraft: NamesDraft? = null,
    val isSavingNames: Boolean = false,
    /** The event being edited or added (the Studio); null otherwise */
    val eventDraft: EventDraft? = null,
    val isSavingEvent: Boolean = false,
    /** The note being edited or added (the Studio); null otherwise */
    val noteDraft: NoteDraft? = null,
    val isSavingNote: Boolean = false,
    /** The citation being edited or added (the Studio); null otherwise */
    val citationDraft: CitationDraft? = null,
    val isSavingCitation: Boolean = false,
    /** The sources to cite, loaded when a citation is added; null until then */
    val sources: List<SourceSummary>? = null,
    /** The source being edited or added, over the citation editor (the Studio); null otherwise */
    val sourceDraft: SourceDraft? = null,
    val isSavingSource: Boolean = false,
    /** The event types of one's own for the kind picker, loaded when an event is edited; null until then */
    val eventTypes: List<OwnEventType>? = null,
    /** The repositories to choose from, loaded when a source is edited; null until then */
    val repositories: List<RepositorySummary>? = null,
    /** The repository being edited or added, over the source editor (the Studio); null otherwise */
    val repositoryDraft: RepositoryDraft? = null,
    val isSavingRepository: Boolean = false,
    /** A citation copied, to paste in a new one */
    val copiedCitation: CopiedCitation? = null,
    /** The media file being uploaded or edited (the Studio); null otherwise */
    val mediaDraft: MediaDraft? = null,
    val isSavingMedia: Boolean = false,
    /** The image shown large, with its arrows; null otherwise */
    val imageView: ImageView? = null,
    /** The new relative being entered (the Studio); null otherwise */
    val relativeDraft: RelativeDraft? = null,
    val isSavingRelative: Boolean = false,
    /** Someone in the tree being chosen as a relative (the Studio); null otherwise */
    val linkDraft: LinkDraft? = null,
    /** Taking the selected individual out of a family, to confirm (the Studio); null otherwise */
    val unlinkConfirmation: UnlinkConfirmation? = null,
    /** Linking, unlinking or sorting children */
    val isSavingLink: Boolean = false,
    /** What goes when the selected individual is deleted, to confirm (the Studio); null otherwise */
    val deleteConfirmation: DeleteConfirmation? = null,
    val isDeleting: Boolean = false,
    /** The loaded tree, for the charts; null while loading */
    val genealogy: Genealogy? = null,
    /** The chart shown in the charts */
    val chart: ChartTab = ChartTab.Fan,
    /** The generations shown in the family chart */
    val familyGenerations: Int = FAMILY_GENERATIONS,
) {
    val selectedRow: OutlineRow? get() = rows.firstOrNull { it.key == selectedKey }

    /** Without any editor, dialog or confirmation open */
    fun withEditorsClosed(): TreeUiState = copy(
        namesDraft = null, isSavingNames = false, eventDraft = null, isSavingEvent = false,
        noteDraft = null, isSavingNote = false, citationDraft = null, isSavingCitation = false, sources = null,
        sourceDraft = null, isSavingSource = false, repositories = null, repositoryDraft = null, isSavingRepository = false,
        mediaDraft = null, isSavingMedia = false, imageView = null, relativeDraft = null, isSavingRelative = false,
        linkDraft = null, unlinkConfirmation = null, isSavingLink = false,
        deleteConfirmation = null, isDeleting = false,
    )
}

/** A copied citation, with the title of its source */
data class CopiedCitation(val edit: CitationEdit, val sourceTitle: String)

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
    data class ShowChart(val chart: ChartTab) : TreeAction
    data class SetFamilyGenerations(val generations: Int) : TreeAction
    /** The ancestors of the selected individual */
    data object ShowPedigree : TreeAction
    data object ShowDescendants : TreeAction
    /** Select an individual (a relation of the selected one), expanding the tree to show them */
    data class Reveal(val individualId: Int) : TreeAction
    data class Search(val query: String) : TreeAction
    data object ClearSearch : TreeAction
    /** Load the display copy of an image (by sha256), when it comes into view */
    data class LoadImage(val sha256: String) : TreeAction

    /** The small copy of an image for the media grid */
    data class LoadThumbnail(val sha256: String) : TreeAction
    /** Load a portrait for the charts, when it comes into view */
    data class LoadPortrait(val portrait: TreePortrait) : TreeAction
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
    data class EditNote(val item: NoteItem) : TreeAction
    data class MoveNote(val item: NoteItem, val up: Boolean) : TreeAction
    data object AddNote : TreeAction
    /** A new note for one name, event or image, from its editor */
    data class AddNoteTo(val target: NoteTarget) : TreeAction
    data class ChangeNote(val draft: NoteDraft) : TreeAction
    data object SaveNote : TreeAction
    /** The first time: ask to confirm; the second time: delete */
    data object DeleteNote : TreeAction
    data object CancelNote : TreeAction
    /** Edit a citation of the selected individual (or of one of their names, events or notes) */
    data class EditCitation(val item: CitationItem) : TreeAction
    data class MoveCitation(val item: CitationItem, val up: Boolean) : TreeAction
    data object AddCitation : TreeAction
    data class ChangeCitation(val draft: CitationDraft) : TreeAction
    data object SaveCitation : TreeAction
    /** The first time: ask to confirm; the second time: delete */
    data object DeleteCitation : TreeAction
    data object CancelCitation : TreeAction
    /** Copy the citation of the editor; paste it in a new one */
    data object CopyCitation : TreeAction
    data object PasteCitation : TreeAction
    /** A new source, or the source of the citation editor: the source editor opens over it */
    data object NewSource : TreeAction
    data class EditSource(val id: Int) : TreeAction
    data class ChangeSource(val draft: SourceDraft) : TreeAction
    data object SaveSource : TreeAction
    /** The first time: ask to confirm; the second time: delete */
    data object DeleteSource : TreeAction
    data object CancelSource : TreeAction
    /** A new repository, or one to change; [forRow]: the row of the source editor that gets it */
    data class NewRepository(val forRow: Int? = null) : TreeAction
    data class EditRepository(val id: Int, val forRow: Int? = null) : TreeAction
    data class ChangeRepository(val draft: RepositoryDraft) : TreeAction
    data object SaveRepository : TreeAction
    data object DeleteRepository : TreeAction
    data object CancelRepository : TreeAction
    /** Choose a file to upload for the selected individual; the editor opens with it */
    data object AddMedia : TreeAction
    /** Images dropped on the media tab of the selected individual: each is added at once */
    data class AddDroppedMedia(val files: List<DroppedFile>) : TreeAction
    /** Edit a media file of the selected individual, by its multimedia object */
    data class EditMedia(val id: Int) : TreeAction
    /** In the image viewer: another title for the image shown, or remove it */
    data class SaveImage(val draft: MediaDraft) : TreeAction
    data object RemoveImage : TreeAction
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
    /** The Studio: choose the crop of the individual's portrait on the image shown (a new one, or the present one) */
    data object StartPortrait : TreeAction
    data class ChangeCrop(val crop: Crop) : TreeAction
    /** The image shown is the individual's portrait, with the crop chosen */
    data object SavePortrait : TreeAction
    data object CancelPortrait : TreeAction
    /** The image shown is no longer the individual's portrait */
    data object RemovePortrait : TreeAction
    /** Add a new individual as a relative of the selected one: the editor opens */
    data class AddRelative(val kind: RelativeKind) : TreeAction
    data class ChangeRelative(val draft: RelativeDraft) : TreeAction
    data object SaveRelative : TreeAction
    data object CancelRelative : TreeAction
    /** Link someone in the tree as a relative of the selected one: the search opens */
    data class LinkRelative(val kind: RelativeKind) : TreeAction
    data class SearchLink(val query: String) : TreeAction
    data class ChooseLink(val other: RelationLink) : TreeAction
    data class ChooseLinkFamily(val family: Int?) : TreeAction
    data object SaveLink : TreeAction
    data object CancelLink : TreeAction
    /** Take the selected individual out of a family, after a confirmation */
    data class Unlink(val family: Int) : TreeAction
    data object ConfirmUnlink : TreeAction
    data object CancelUnlink : TreeAction
    /** The children of one of the selected individual's families, by birth date */
    data class SortChildren(val family: Int) : TreeAction
    /** Delete the selected individual: first what would go, to confirm */
    data object DeleteIndividual : TreeAction
    data object ConfirmDeleteIndividual : TreeAction
    data object CancelDeleteIndividual : TreeAction
    /** The whole tree as a GEDCOM file, saved where the user chooses */
}

/** An individual as a link: to show and to select */
data class RelationLink(
    val id: Int,
    val text: String,
    val sex: String?,
    val adopted: Boolean = false,
    /** The birth date as GEDCOM writes it, to check the ages of family events; null when not known */
    val birth: String? = null,
)

/** Whether a sort date (see gedcomDateToSortDate) says when something happened: not "0000" or "Z001" */
internal fun hasSortDate(sortDate: String?): Boolean =
    sortDate != null && (sortDateYear(sortDate) != null || sortDate.startsWith(" bc"))

/** Sorted by the sort date of each item; the items without one follow, in their own order */
internal fun <T> List<T>.byDate(sortDateOf: (T) -> String?): List<T> {
    val (dated, undated) = partition { hasSortDate(sortDateOf(it)) }
    return dated.sortedBy { sortDateOf(it) } + undated
}

/** The husband and wife of a family, as the GEDCOM file has them (for a couple of one sex, both in the same role) */
data class FamilyPartners(val husband: RelationLink?, val wife: RelationLink?)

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
    /** The husband and wife per family of the individual: their sex and birth date label and check the ages of an event */
    val familyPartners: Map<Int, FamilyPartners> = emptyMap(),
    /** No father (mother) in the family in which the individual is a natural child, or no such family */
    val canAddFather: Boolean = true,
    /** The first names of the children per family of the individual, to tell families without partner apart */
    val childrenOfFamily: Map<Int, List<String>> = emptyMap(),
    val canAddMother: Boolean = true,
    /** The families in which the individual is a child (natural ones first), with the names of their parents */
    val childFamilies: Map<Int, List<String>> = emptyMap(),
)

/** The most people a search for a link shows */
const val MAX_LINK_RESULTS = 50

/** How long the selection must stay before its details are loaded: browsing with the arrow keys loads nothing */
const val PERSON_LOAD_DELAY_MS = 200L

/** How long a selection must stay before it is kept for the next start */
const val KEEP_SELECTION_DELAY_MS = 1000L

/** How many display copies stay in memory (about 1-4 MB each, decoded) */
const val MAX_CACHED_IMAGES = 10

/** The thumbnails kept besides those of the individual shown, which stay whatever their number */
const val MAX_CACHED_THUMBNAILS = 60

/** How many portraits of the charts stay in memory (75 KB each) */
const val MAX_CACHED_PORTRAITS = 400

/** How many portraits load at the same time */
private const val PARALLEL_PORTRAITS = 6

class TreeViewModel(
    private val gateway: TreeGateway,
    private val messages: MessageStore,
    /** Lets the user choose a file; null when cancelled */
    private val pickFile: suspend () -> PickedFile? = ::platformPickFile,
    /** The Reload of the settings */
    refresh: RefreshSignal? = null,
    /** Where the user was (the individual, the node text, the chart), kept to continue there; null in tests */
    private val storage: LocalStorage? = null,
) : ViewModel() {
    val treeUiState: StateFlow<TreeUiState>
        field = MutableStateFlow(TreeUiState())

    /** The originals to open outside the app (the screen opens them) */
    val urlRequests = UrlRequests()

    private var genealogy: Genealogy? = null
        set(value) {
            field = value
            treeUiState.update { it.copy(genealogy = value) }
        }

    /** The expanded rows per mode; the descendants keep theirs while a pedigree is shown */
    private var descendantsExpanded: Set<String> = emptySet()
    private var descendantsSelected: String? = null
    private var pedigreeExpanded: Set<String> = emptySet()

    private var loadJob: Job? = null

    /** Counts the trees loaded: the details of the selected individual are loaded anew with each */
    private val treeLoads = MutableStateFlow(0)

    /** The chosen file while its editor is open: not in the state, which is compared often */
    private var pickedFile: PickedFile? = null

    init {
        if (storage == null) {
            reload()
        } else {
            viewModelScope.launch {
                val nodeText = storage.get(StorageEntries.NODE_TEXT)
                val chart = storage.get(StorageEntries.CHART)
                val generations = storage.get(StorageEntries.GENERATIONS)
                treeUiState.update { it.copy(nodeText = nodeText ?: it.nodeText, chart = chart ?: it.chart, familyGenerations = generations ?: it.familyGenerations) }
                reload(keep = storage.get(StorageEntries.INDIVIDUAL))
                keepSelection(storage)
            }
        }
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
        is TreeAction.SetNodeText -> {
            refresh(nodeText = action.nodeText)
            store { set(StorageEntries.NODE_TEXT, action.nodeText) }
        }
        is TreeAction.ShowChart -> {
            treeUiState.update { it.copy(chart = action.chart) }
            store { set(StorageEntries.CHART, action.chart) }
        }
        is TreeAction.SetFamilyGenerations -> {
            treeUiState.update { it.copy(familyGenerations = action.generations) }
            store { set(StorageEntries.GENERATIONS, action.generations) }
        }
        TreeAction.ShowPedigree -> showPedigree()
        TreeAction.ShowDescendants -> showDescendants()
        is TreeAction.Reveal -> reveal(action.individualId)
        is TreeAction.Search -> runSearch(action.query)
        TreeAction.ClearSearch -> treeUiState.update { it.copy(searchResults = null) }
        is TreeAction.LoadImage -> loadImage(action.sha256)
        is TreeAction.LoadThumbnail -> loadThumbnail(action.sha256)
        is TreeAction.LoadPortrait -> loadPortrait(action.portrait)
        is TreeAction.OpenMedia -> openMedia(action.sha256)
        TreeAction.EditNames -> treeUiState.update { state -> state.copy(namesDraft = state.person?.let { NamesDraft.of(it) }) }
        is TreeAction.ChangeNames -> treeUiState.update { it.copy(namesDraft = action.draft) }
        TreeAction.SaveNames -> saveNames()
        TreeAction.CancelNames -> treeUiState.update { it.copy(namesDraft = null) }
        is TreeAction.EditEvent -> {
            treeUiState.update { state ->
                val event = state.person?.events?.firstOrNull { it.id == action.id }
                state.copy(eventDraft = event?.let { EventDraft.of(state.person.id, it) })
            }
            loadEventTypes()
        }
        TreeAction.AddEvent -> {
            treeUiState.update { state -> state.copy(eventDraft = state.person?.let { EventDraft.new(it.id) }) }
            loadEventTypes()
        }
        is TreeAction.ChangeEvent -> treeUiState.update { it.copy(eventDraft = action.draft) }
        TreeAction.SaveEvent -> saveEvent()
        TreeAction.DeleteEvent -> deleteEvent()
        TreeAction.CancelEvent -> treeUiState.update { it.copy(eventDraft = null) }
        is TreeAction.EditNote -> treeUiState.update { state ->
            state.copy(noteDraft = state.person?.let { NoteDraft.of(it.id, action.item) })
        }
        is TreeAction.MoveNote -> moveNote(action.item, action.up)
        is TreeAction.AddNoteTo -> treeUiState.update { state -> state.copy(noteDraft = state.person?.let { NoteDraft.new(it.id, action.target) }) }
        TreeAction.AddNote -> treeUiState.update { state -> state.copy(noteDraft = state.person?.let { NoteDraft.new(it.id) }) }
        is TreeAction.ChangeNote -> treeUiState.update { it.copy(noteDraft = action.draft) }
        TreeAction.SaveNote -> saveNote()
        TreeAction.DeleteNote -> deleteNote()
        TreeAction.CancelNote -> treeUiState.update { it.copy(noteDraft = null) }
        is TreeAction.EditCitation -> treeUiState.update { state ->
            state.copy(citationDraft = state.person?.let { CitationDraft.of(it.id, action.item) })
        }
        is TreeAction.MoveCitation -> moveCitation(action.item, action.up)
        TreeAction.AddCitation -> addCitation()
        is TreeAction.ChangeCitation -> treeUiState.update { it.copy(citationDraft = action.draft) }
        TreeAction.SaveCitation -> saveCitation()
        TreeAction.DeleteCitation -> deleteCitation()
        TreeAction.CancelCitation -> treeUiState.update { it.copy(citationDraft = null) }
        TreeAction.CopyCitation -> copyCitation()
        TreeAction.PasteCitation -> treeUiState.update { state ->
            val copied = state.copiedCitation
            state.copy(citationDraft = state.citationDraft?.takeIf { it.isNew && copied != null }?.pasted(copied!!.edit, copied.sourceTitle) ?: state.citationDraft)
        }
        TreeAction.NewSource -> {
            treeUiState.update { it.copy(sourceDraft = SourceDraft()) }
            loadRepositories()
        }
        is TreeAction.EditSource -> editSource(action.id)
        is TreeAction.ChangeSource -> treeUiState.update { it.copy(sourceDraft = action.draft) }
        TreeAction.SaveSource -> saveSource()
        TreeAction.DeleteSource -> deleteSource()
        TreeAction.CancelSource -> treeUiState.update { it.copy(sourceDraft = null) }
        is TreeAction.NewRepository -> treeUiState.update { it.copy(repositoryDraft = RepositoryDraft(forRow = action.forRow)) }
        is TreeAction.EditRepository -> treeUiState.update { state ->
            val summary = state.repositories?.firstOrNull { it.id == action.id }
            state.copy(repositoryDraft = summary?.let { RepositoryDraft.of(it).copy(forRow = action.forRow) })
        }
        is TreeAction.ChangeRepository -> treeUiState.update { it.copy(repositoryDraft = action.draft) }
        TreeAction.SaveRepository -> saveRepository()
        TreeAction.DeleteRepository -> deleteRepository()
        TreeAction.CancelRepository -> treeUiState.update { it.copy(repositoryDraft = null) }
        TreeAction.AddMedia -> addMedia()
        is TreeAction.AddDroppedMedia -> addDroppedMedia(action.files)
        is TreeAction.AddRelative -> treeUiState.update { state -> state.copy(relativeDraft = newRelative(action.kind)) }
        is TreeAction.ChangeRelative -> treeUiState.update { it.copy(relativeDraft = action.draft) }
        TreeAction.SaveRelative -> saveRelative()
        TreeAction.CancelRelative -> treeUiState.update { it.copy(relativeDraft = null) }
        is TreeAction.LinkRelative -> treeUiState.update { state -> state.copy(linkDraft = newLink(action.kind)) }
        is TreeAction.SearchLink -> searchLink(action.query)
        is TreeAction.ChooseLink -> chooseLink(action.other)
        is TreeAction.ChooseLinkFamily -> treeUiState.update { it.copy(linkDraft = it.linkDraft?.copy(family = action.family)) }
        TreeAction.SaveLink -> saveLink()
        TreeAction.CancelLink -> treeUiState.update { it.copy(linkDraft = null) }
        is TreeAction.Unlink -> confirmUnlink(action.family)
        TreeAction.ConfirmUnlink -> unlink()
        TreeAction.CancelUnlink -> treeUiState.update { it.copy(unlinkConfirmation = null) }
        is TreeAction.SortChildren -> sortChildren(action.family)
        TreeAction.DeleteIndividual -> previewDelete()
        TreeAction.ConfirmDeleteIndividual -> deleteIndividual()
        TreeAction.CancelDeleteIndividual -> treeUiState.update { it.copy(deleteConfirmation = null) }
        is TreeAction.EditMedia -> treeUiState.update { state ->
            val media = state.person?.media?.firstOrNull { it.id == action.id }
            state.copy(mediaDraft = media?.let { MediaDraft.of(state.person.id, it) })
        }
        is TreeAction.SaveImage -> if (action.draft.isDateValid) {
            changeImage { view ->
                gateway.changeMedia(ChangeMediaRequest(view.individual, view.media, action.draft.title.trim(), action.draft.dateOrNull))
            }
        } else Unit
        TreeAction.RemoveImage -> changeImage { view -> gateway.deleteMedia(DeleteMediaRequest(view.individual, view.media)) }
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
        TreeAction.StartPortrait -> startPortrait()
        is TreeAction.ChangeCrop -> treeUiState.update { state ->
            state.copy(imageView = state.imageView?.takeIf { it.cropping != null }?.copy(cropping = action.crop) ?: state.imageView)
        }
        TreeAction.SavePortrait -> treeUiState.value.imageView?.cropping?.let { crop ->
            changeImage { view -> gateway.setPortrait(MediaPortraitRequest(view.individual, view.media, crop = crop)) }
        }
        TreeAction.CancelPortrait -> treeUiState.update { it.copy(imageView = it.imageView?.copy(cropping = null)) }
        TreeAction.RemovePortrait -> changeImage { view ->
            gateway.setPortrait(MediaPortraitRequest(view.individual, view.media, portrait = false))
        }
    }

    private fun showImage(media: Int) = treeUiState.update { state ->
        val person = state.person ?: return@update state
        val item = person.media.firstOrNull { it.id == media } ?: return@update state
        val placing = person.id.takeIf { id -> item.people.any { it.id == id } }
        state.copy(imageView = ImageView(person.id, media, names = peopleNames(item), placing = placing))
    }

    /**
     * Starts choosing the crop of the portrait: the present one, or a new one around the
     * individual's arrow (by the size of the display copy, which has the shape of the original)
     */
    private fun startPortrait() = treeUiState.update { state ->
        val view = state.imageView ?: return@update state
        val item = state.person?.media?.firstOrNull { it.id == view.media } ?: return@update state
        val bitmap = item.sha256?.let { state.images[it] }
        val width = bitmap?.width ?: item.width ?: return@update state
        val height = bitmap?.height ?: item.height ?: return@update state
        val arrow = item.people.firstOrNull { it.id == view.individual && it.hasArrow }?.let { it.x!! to it.y!! }
        val crop = item.crop.takeIf { item.portrait } ?: firstPortraitCrop(width, height, arrow)
        state.copy(imageView = view.copy(cropping = crop, placing = null))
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
                            current.copy(names = peopleNames(it), placing = placing, searchResults = null, isSaving = false, cropping = null)
                        }
                        state.copy(imageView = next)
                    }
                    personSaved(person)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(imageView = it.imageView?.copy(isSaving = false)) }
                    editFailed(error)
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
                    editFailed(error)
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
        if (needsType(draft.code)) {
            val type = OwnEventType(draft.code, draft.type.trim())
            treeUiState.update { state ->
                state.copy(eventTypes = state.eventTypes?.let { types -> if (type in types) types else (types + type).sortedBy { it.type.lowercase() } })
            }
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
                    editFailed(error)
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
        val target = draft.target
        changeNote { gateway.deleteNote(DeleteNoteRequest(draft.individual, id, target.family, target.name, target.event, target.media)) }
    }

    /** One place up or down among the notes of the same owner; saved at once */
    private fun moveNote(item: NoteItem, up: Boolean) {
        val person = treeUiState.value.person ?: return
        val id = item.note.id ?: return
        if (treeUiState.value.isSavingNote) return
        val target = item.target
        changeNote { gateway.moveNote(MoveNoteRequest(person.id, id, up, target.family, target.name, target.event, target.media)) }
    }

    /** A new citation: the editor opens at once; the sources load (again) meanwhile */
    private fun addCitation() {
        val person = treeUiState.value.person ?: return
        treeUiState.update { it.copy(citationDraft = CitationDraft.new(person.id)) }
        viewModelScope.launch {
            gateway.sources().fold(
                onSuccess = { response -> treeUiState.update { it.copy(sources = response.sources) } },
                onFailure = { error ->
                    treeUiState.update { it.copy(citationDraft = null) }
                    messages.show(error)
                },
            )
        }
    }

    private fun saveCitation() {
        val draft = treeUiState.value.citationDraft ?: return
        if (treeUiState.value.isSavingCitation) return
        draft.problem?.let {
            messages.show(it, isError = true)
            return
        }
        if (!draft.isChanged) {
            treeUiState.update { it.copy(citationDraft = null) }
            return
        }
        changeCitation { gateway.saveCitation(CitationRequest(draft.individual, draft.edit)) }
    }

    private fun deleteCitation() {
        val draft = treeUiState.value.citationDraft ?: return
        val id = draft.id ?: return
        if (treeUiState.value.isSavingCitation) return
        if (!draft.confirmingDelete) {
            treeUiState.update { it.copy(citationDraft = draft.copy(confirmingDelete = true)) }
            return
        }
        val target = draft.target
        changeCitation { gateway.deleteCitation(DeleteCitationRequest(draft.individual, id, target.name, target.event, target.note)) }
    }

    /** One place up or down among the citations of the same owner; saved at once */
    private fun moveCitation(item: CitationItem, up: Boolean) {
        val person = treeUiState.value.person ?: return
        if (treeUiState.value.isSavingCitation) return
        val target = item.target
        changeCitation { gateway.moveCitation(MoveCitationRequest(person.id, item.citation.id, up, target.name, target.event, target.note)) }
    }

    /** Saves, deletes or moves a citation; the editor closes when that worked */
    private fun changeCitation(call: suspend () -> Result<PersonResponse>) {
        treeUiState.update { it.copy(isSavingCitation = true) }
        viewModelScope.launch {
            call().fold(
                onSuccess = { person ->
                    treeUiState.update { it.copy(citationDraft = null, isSavingCitation = false) }
                    personSaved(person)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingCitation = false) }
                    editFailed(error)
                },
            )
        }
    }

    private fun copyCitation() {
        val draft = treeUiState.value.citationDraft ?: return
        if (draft.source <= 0) return
        treeUiState.update { it.copy(copiedCitation = CopiedCitation(draft.edit, draft.sourceTitle)) }
        messages.show(Res.string.message_citation_copied)
    }

    /** The types of one's own, once: a saved EVEN or FACT adds its type to them */
    private fun loadEventTypes() {
        if (treeUiState.value.eventTypes != null) return
        viewModelScope.launch {
            gateway.eventTypes().fold(
                onSuccess = { response -> treeUiState.update { it.copy(eventTypes = response.types) } },
                onFailure = { error -> messages.show(error) },
            )
        }
    }

    private fun loadRepositories() {
        viewModelScope.launch {
            gateway.repositories().fold(
                onSuccess = { response -> treeUiState.update { it.copy(repositories = response.repositories) } },
                onFailure = { error -> messages.show(error) },
            )
        }
    }

    private fun editSource(id: Int) {
        if (treeUiState.value.isSavingSource) return
        treeUiState.update { it.copy(isSavingSource = true) }
        viewModelScope.launch {
            gateway.source(id).fold(
                onSuccess = { details -> treeUiState.update { it.copy(sourceDraft = SourceDraft.of(details), isSavingSource = false) } },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingSource = false) }
                    messages.show(error)
                },
            )
        }
        loadRepositories()
    }

    /**
     * Saves the source; then the sources anew, and a new citation cites it. When it was changed,
     * the individual's details anew too: they show its title.
     */
    private fun saveSource() {
        val draft = treeUiState.value.sourceDraft ?: return
        if (treeUiState.value.isSavingSource) return
        draft.problem?.let {
            messages.show(it, isError = true)
            return
        }
        if (!draft.isChanged) {
            treeUiState.update { it.copy(sourceDraft = null) }
            return
        }
        treeUiState.update { it.copy(isSavingSource = true) }
        viewModelScope.launch {
            gateway.saveSource(draft.edit).fold(
                onSuccess = { details ->
                    val title = sourceTitle(SourceSummary(details.id, details.title, details.author, details.abbreviation))
                    treeUiState.update { state ->
                        val citation = state.citationDraft?.let { c ->
                            if (c.isNew && (draft.isNew || c.source == details.id)) c.copy(source = details.id, sourceTitle = title) else c
                        }
                        state.copy(sourceDraft = null, isSavingSource = false, citationDraft = citation)
                    }
                    gateway.sources().onSuccess { response -> treeUiState.update { it.copy(sources = response.sources) } }
                    if (!draft.isNew) reloadPerson()
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingSource = false) }
                    messages.show(error)
                },
            )
        }
    }

    private fun deleteSource() {
        val draft = treeUiState.value.sourceDraft ?: return
        val id = draft.id ?: return
        if (treeUiState.value.isSavingSource || !draft.canDelete) return
        if (!draft.confirmingDelete) {
            treeUiState.update { it.copy(sourceDraft = draft.copy(confirmingDelete = true)) }
            return
        }
        treeUiState.update { it.copy(isSavingSource = true) }
        viewModelScope.launch {
            gateway.deleteSource(id).fold(
                onSuccess = { response ->
                    treeUiState.update { state ->
                        val citation = state.citationDraft?.let { if (it.source == id) it.copy(source = 0, sourceTitle = "") else it }
                        state.copy(sourceDraft = null, isSavingSource = false, sources = response.sources, citationDraft = citation)
                    }
                    messages.show(Res.string.message_source_deleted)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingSource = false) }
                    messages.show(error)
                },
            )
        }
    }

    /** Saves the repository; the row of the source editor it was made for gets it */
    private fun saveRepository() {
        val draft = treeUiState.value.repositoryDraft ?: return
        if (treeUiState.value.isSavingRepository) return
        draft.problem?.let {
            messages.show(it, isError = true)
            return
        }
        if (!draft.isChanged) {
            treeUiState.update { it.copy(repositoryDraft = null) }
            return
        }
        treeUiState.update { it.copy(isSavingRepository = true) }
        viewModelScope.launch {
            gateway.saveRepository(draft.edit).fold(
                onSuccess = { saved ->
                    treeUiState.update { state ->
                        val repositories = (state.repositories.orEmpty().filter { it.id != saved.id } + saved)
                            .sortedWith(compareBy({ it.name.orEmpty().lowercase() }, { it.id }))
                        val row = draft.forRow
                        val source = if (row != null) state.sourceDraft?.changeRepository(row) { it.copy(repository = saved.id) } else state.sourceDraft
                        state.copy(repositoryDraft = null, isSavingRepository = false, repositories = repositories, sourceDraft = source)
                    }
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingRepository = false) }
                    messages.show(error)
                },
            )
        }
    }

    private fun deleteRepository() {
        val draft = treeUiState.value.repositoryDraft ?: return
        val id = draft.id ?: return
        if (treeUiState.value.isSavingRepository || !draft.canDelete) return
        if (!draft.confirmingDelete) {
            treeUiState.update { it.copy(repositoryDraft = draft.copy(confirmingDelete = true)) }
            return
        }
        treeUiState.update { it.copy(isSavingRepository = true) }
        viewModelScope.launch {
            gateway.deleteRepository(id).fold(
                onSuccess = { response ->
                    treeUiState.update { state ->
                        // A new row of the source editor may have chosen it
                        val source = state.sourceDraft?.let { s ->
                            s.repositories.filter { it.repository.repository == id }.fold(s) { d, row -> d.changeRepository(row.key) { it.copy(repository = 0) } }
                        }
                        state.copy(repositoryDraft = null, isSavingRepository = false, repositories = response.repositories, sourceDraft = source)
                    }
                    messages.show(Res.string.message_repository_deleted)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingRepository = false) }
                    messages.show(error)
                },
            )
        }
    }

    /** The details of the selected individual anew (after a change elsewhere that they show) */
    private fun reloadPerson() {
        val id = treeUiState.value.person?.id ?: return
        viewModelScope.launch { gateway.person(id).onSuccess { personSaved(it) } }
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
                    editFailed(error)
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
                    editFailed(error)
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
        val name = response.added.name?.takeIf { it.isNotBlank() }?.let(::displayName)
        if (name != null) messages.show(Res.string.message_relative_added, name)
        else messages.show(Res.string.message_new_relative_added)
    }

    /** The name of [id] as the tree shows it, without the lifetime */
    private fun nameOf(id: Int): String = genealogy?.get(id)?.name?.takeIf { it.isNotBlank() }?.let(::displayName) ?: UNKNOWN_NAME

    /** The partner of [id] in each of [families] that has one, by name */
    private fun partnersByFamily(id: Int, families: List<Int>): Map<Int, String> {
        val loaded = genealogy ?: return emptyMap()
        return families.mapNotNull { f -> loaded.partnerIn(f, id)?.let { f to nameOf(it) } }.toMap()
    }

    /** Linking someone as [kind]: for a child or a partner the family as with a new relative, the others once someone is chosen */
    private fun newLink(kind: RelativeKind): LinkDraft? {
        val loaded = genealogy ?: return null
        val id = treeUiState.value.relations?.individual?.id ?: return null
        val families = loaded.partnerFamilyIds(id)
        val options: List<Int?> = when (kind) {
            RelativeKind.CHILD -> families + null
            RelativeKind.PARTNER -> families.filter { loaded.partnerIn(it, id) == null } + null
            else -> emptyList()
        }
        return LinkDraft(
            id, nameOf(id), kind, familyOptions = options, partnerOfFamily = partnersByFamily(id, families),
            family = options.firstOrNull(),
        )
    }

    /** Found as the search of the tree finds them; not the individual themselves */
    private fun searchLink(query: String) {
        val loaded = genealogy ?: return
        val draft = treeUiState.value.linkDraft ?: return
        val results = if (query.isBlank()) null else search(loaded, query)
            .filter { it != draft.individual }
            .take(MAX_LINK_RESULTS)
            .mapNotNull { id -> loaded[id]?.let { RelationLink(id, nodeText(it, NodeText.LIFETIME), it.sex) } }
        treeUiState.update { it.copy(linkDraft = it.linkDraft?.copy(query = query, results = results)) }
    }

    /** For a father or mother: their families come to choose from, in which the individual can become a child */
    private fun chooseLink(other: RelationLink) {
        val loaded = genealogy ?: return
        treeUiState.update { state ->
            val draft = state.linkDraft ?: return@update state
            val chosen = if (draft.kind == RelativeKind.FATHER || draft.kind == RelativeKind.MOTHER) {
                val families = loaded.partnerFamilyIds(other.id)
                draft.copy(other = other, familyOptions = listOf<Int?>(null) + families, partnerOfFamily = partnersByFamily(other.id, families), family = null)
            } else {
                draft.copy(other = other)
            }
            state.copy(linkDraft = chosen)
        }
    }

    private fun saveLink() {
        val draft = treeUiState.value.linkDraft ?: return
        val request = draft.request ?: return
        if (treeUiState.value.isSavingLink) return
        changeFamilies(onDone = { it.copy(linkDraft = null) }) {
            gateway.linkRelative(request).onSuccess { messages.show(Res.string.message_linked, nameOf(request.other)) }
        }
    }

    private fun confirmUnlink(family: Int) {
        val relations = treeUiState.value.relations ?: return
        val loaded = genealogy ?: return
        val f = loaded.family(family) ?: return
        val others = (listOfNotNull(f.husband, f.wife) + f.children.map { it.id }).filter { it != relations.individual.id }
        val names = others.map(::nameOf).ifEmpty { listOf("-") }
        val text = uiText(Res.string.unlink_confirm, nameOf(relations.individual.id), names.take(3).joinToString(", ") + if (names.size > 3) ", …" else "")
        treeUiState.update { it.copy(unlinkConfirmation = UnlinkConfirmation(relations.individual.id, family, text)) }
    }

    private fun unlink() {
        val confirmation = treeUiState.value.unlinkConfirmation ?: return
        if (treeUiState.value.isSavingLink) return
        changeFamilies(onDone = { it.copy(unlinkConfirmation = null) }) {
            gateway.unlink(UnlinkRequest(confirmation.individual, confirmation.family)).onSuccess { messages.show(Res.string.message_unlinked) }
        }
    }

    private fun sortChildren(family: Int) {
        val id = treeUiState.value.relations?.individual?.id ?: return
        if (treeUiState.value.isSavingLink) return
        changeFamilies {
            gateway.sortChildren(SortChildrenRequest(id, family)).onSuccess { messages.show(Res.string.message_children_sorted) }
        }
    }

    /**
     * Links, unlinks or sorts; then the tree has the new families. The selected individual stays
     * selected, at their new place when it changed.
     */
    private fun changeFamilies(onDone: (TreeUiState) -> TreeUiState = { it }, call: suspend () -> Result<FamiliesResponse>) {
        treeUiState.update { it.copy(isSavingLink = true) }
        viewModelScope.launch {
            call().fold(
                onSuccess = { response ->
                    treeUiState.update { onDone(it).copy(isSavingLink = false) }
                    genealogy = genealogy?.withFamilies(response.families, response.removedFamilies)
                    personSaved(response.person)
                    val id = response.person.id
                    if (treeUiState.value.selectedRow?.individualId != id) reveal(id)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingLink = false) }
                    editFailed(error)
                },
            )
        }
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
                        val names = others.map { loaded[it]?.name?.takeIf { n -> n.isNotBlank() }?.let(::displayName) ?: UNKNOWN_NAME }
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
                    editFailed(error)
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
                    editFailed(error)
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

    /**
     * Images dropped on the media tab: each is added at once, its name the title (the editor is for
     * the details). Files that are not images, or too large, are skipped and counted.
     */
    private fun addDroppedMedia(files: List<DroppedFile>) {
        val individual = treeUiState.value.person?.id ?: return
        val accepted = files.filter { canHaveDisplay(contentTypeOf(it.name)) && MediaDraft.new(individual, it.name, it.byteCount).problem == null }
        val skipped = files.size - accepted.size
        if (accepted.isEmpty()) {
            if (skipped > 0) messages.show(Res.string.message_media_skipped, skipped)
            return
        }
        viewModelScope.launch {
            var added = 0
            for (file in accepted) {
                val bytes = runCatching { file.readBytes() }.getOrNull()
                if (bytes == null) {
                    messages.show(Res.string.message_not_read, file.name, isError = true)
                    continue
                }
                gateway.addMedia(individual, file.name, proposedMediaTitle(file.name), null, bytes).fold(
                    onSuccess = { person ->
                        added++
                        personSaved(person)
                    },
                    onFailure = { error -> editFailed(error) },
                )
            }
            if (added > 0) messages.show(Res.string.message_media_added, added)
            if (skipped > 0) messages.show(Res.string.message_media_skipped, skipped)
        }
    }

    private fun saveMedia() {
        val draft = treeUiState.value.mediaDraft ?: return
        if (treeUiState.value.isSavingMedia) return
        draft.problem?.let {
            messages.show(it, isError = true)
            return
        }
        if (!draft.isDateValid) return
        val id = draft.id
        when {
            id == null -> {
                val file = pickedFile ?: return
                changeMedia { gateway.addMedia(draft.individual, file.name, draft.title.trim(), draft.dateOrNull, file.bytes) }
            }
            draft.isChanged -> changeMedia {
                gateway.changeMedia(ChangeMediaRequest(draft.individual, id, draft.title, draft.dateOrNull))
            }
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
                    treeUiState.update { it.copy(mediaDraft = null, isSavingMedia = false, failedMedia = emptySet()) }
                    personSaved(person)
                },
                onFailure = { error ->
                    treeUiState.update { it.copy(isSavingMedia = false) }
                    editFailed(error)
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
        val main = person.names.firstOrNull { !it.wrong } ?: person.names.firstOrNull()
        val changed = genealogy
            ?.renamed(
                person.id, main?.name, main?.surname, person.useIn,
                person.names.filter { it.useIn != null && !it.wrong }.map { TreeName(it.name, it.surname, it.useIn) },
            )
            ?.withLifetime(person.id, lifetimeEvent(person, "BIRT"), lifetimeEvent(person, "DEAT"))
            ?.withPortrait(person.id, portraitOf(person))
            ?.withSex(person.id, person.sex)
            ?.withFamilyEventsOf(person)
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

    /** As the tree index has it: the individual's own first event with [code] (by id), not a wrong one */
    private fun lifetimeEvent(person: PersonResponse, code: String): TreeEvent? =
        person.events.filter { it.code == code && it.family == null && !it.wrong }.minByOrNull { it.id }
            ?.let { TreeEvent(it.date, it.sortDate, it.place) }

    private val loadingImages = mutableSetOf<String>()

    private val loadingPortraits = mutableSetOf<TreePortrait>()
    private val portraitLoads = Semaphore(PARALLEL_PORTRAITS)

    /** A portrait: from the display copy (loaded, or loaded now), cropped and made small */
    private fun loadPortrait(portrait: TreePortrait) {
        if (portrait in treeUiState.value.portraits || !loadingPortraits.add(portrait)) return
        viewModelScope.launch {
            portraitLoads.withPermit {
                val loaded = treeUiState.value.images[portrait.sha256]
                val bitmap = if (loaded != null) Result.success(loaded) else gateway.media(portrait.sha256, MEDIA_DISPLAY)
                    .mapCatching { bytes -> withContext(Dispatchers.Default) { bytes.decodeToImageBitmap() } }
                bitmap.mapCatching { withContext(Dispatchers.Default) { cropPortrait(it, portrait.crop) } }.fold(
                    onSuccess = { small ->
                        treeUiState.update { state ->
                            state.copy(portraits = state.portraits.withRecent(portrait, small, MAX_CACHED_PORTRAITS))
                        }
                    },
                    onFailure = { error -> log("Portrait ${portrait.sha256} not loaded: ${error.message}") },
                )
            }
            loadingPortraits.remove(portrait)
        }
    }

    private fun loadImage(sha256: String) {
        if (sha256 in treeUiState.value.images || !loadingImages.add(sha256)) return
        viewModelScope.launch {
            gateway.media(sha256, MEDIA_DISPLAY)
                .mapCatching { bytes -> withContext(Dispatchers.Default) { bytes.decodeToImageBitmap() } }
                .fold(
                    onSuccess = { bitmap ->
                        treeUiState.update { state ->
                            state.copy(images = state.images.withRecent(sha256, bitmap, MAX_CACHED_IMAGES, keep = state.shownImages()))
                        }
                    },
                    onFailure = { error ->
                        log("Image $sha256 not loaded: ${error.message}")
                        treeUiState.update { it.copy(failedMedia = it.failedMedia + sha256) }
                    },
                )
            loadingImages.remove(sha256)
        }
    }

    private val loadingThumbnails = mutableSetOf<String>()

    /** A thumbnail: from the display copy (loaded, or loaded now, and not kept), made small */
    private fun loadThumbnail(sha256: String) {
        if (sha256 in treeUiState.value.thumbnails || !loadingThumbnails.add(sha256)) return
        viewModelScope.launch {
            val loaded = treeUiState.value.images[sha256]
            val bitmap = if (loaded != null) Result.success(loaded) else gateway.media(sha256, MEDIA_DISPLAY)
                .mapCatching { bytes -> withContext(Dispatchers.Default) { bytes.decodeToImageBitmap() } }
            bitmap.mapCatching { withContext(Dispatchers.Default) { scaledDown(it) } }.fold(
                onSuccess = { small ->
                    treeUiState.update { state ->
                        val shown = state.person?.media.orEmpty().mapNotNull { it.sha256 }.toSet()
                        state.copy(thumbnails = state.thumbnails.withRecent(sha256, small, MAX_CACHED_THUMBNAILS, keep = shown))
                    }
                },
                onFailure = { error ->
                    log("Thumbnail $sha256 not loaded: ${error.message}")
                    treeUiState.update { it.copy(failedMedia = it.failedMedia + sha256) }
                },
            )
            loadingThumbnails.remove(sha256)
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
                onSuccess = { url -> urlRequests.open(url) },
                onFailure = { error -> messages.show(error) },
            )
        }
    }

    /**
     * The tree anew, with every editor closed: what they show may have changed. [keep]: the
     * individual to select again (after an edit conflict); else the first row. Not after an
     * import, which may give the ids to others.
     */
    private fun reload(keep: Int? = null) {
        loadJob?.cancel()   // a newer request overtakes an older one
        treeUiState.update { it.copy(isLoading = true) }
        loadJob = viewModelScope.launch {
            gateway.tree().fold(
                onSuccess = { loaded ->
                    genealogy = loaded
                    descendantsExpanded = emptySet()
                    descendantsSelected = null
                    pedigreeExpanded = emptySet()
                    pickedFile = null
                    val rows = outlineRows(loaded, TreeMode.Descendants, emptySet(), treeUiState.value.nodeText)
                    treeUiState.update {
                        it.withEditorsClosed().copy(
                            rows = rows, selectedKey = rows.firstOrNull()?.key, mode = TreeMode.Descendants,
                            isLoading = false, pedigreeOf = null, searchResults = null,
                        )
                    }
                    // The details too, also when the first row has the same id as before
                    treeLoads.update { it + 1 }
                    if (keep != null && loaded[keep] != null) reveal(keep)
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
        val pedigreeOf = (mode as? TreeMode.Pedigree)?.let { loaded[it.individualId]?.name?.let(::displayName) }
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

    private fun store(write: suspend LocalStorage.() -> Unit) {
        val storage = storage ?: return
        viewModelScope.launch { storage.write() }
    }

    /** Keeps the selected individual, after a pause: browsing with the arrow keys writes once */
    private fun keepSelection(storage: LocalStorage) {
        viewModelScope.launch {
            treeUiState.map { it.selectedRow?.individualId }.distinctUntilChanged().collectLatest { id ->
                if (id == null) return@collectLatest
                delay(KEEP_SELECTION_DELAY_MS)
                storage.set(StorageEntries.INDIVIDUAL, id)
            }
        }
    }

    /**
     * A save or delete failed: the message, and when the data changed meanwhile (another user, an
     * import) the tree and the details anew, with the same individual selected
     */
    private fun editFailed(error: Throwable) {
        messages.show(error)
        if (isEditConflict(error)) reload(keep = treeUiState.value.relations?.individual?.id)
    }

    /** On every change of the selected individual, and every loaded tree: the relations at once, the details after a pause */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun loadDetailsOfSelection() {
        viewModelScope.launch {
            val selectedId = treeUiState.map { it.selectedRow?.individualId }.distinctUntilChanged()
            combine(selectedId, treeLoads) { id, _ -> id }.collectLatest { id ->
                val loaded = genealogy
                val relations = if (id != null && loaded != null) relations(loaded, id) else null
                treeUiState.update { it.copy(relations = relations, person = null, isPersonLoading = relations != null) }
                if (relations == null) return@collectLatest
                delay(PERSON_LOAD_DELAY_MS)
                gateway.person(relations.individual.id).fold(
                    // Failed loads are tried again: the file may have been repaired since
                    onSuccess = { person -> treeUiState.update { it.copy(person = person, isPersonLoading = false, failedMedia = emptySet()) } },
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
            RelationLink(other, nodeText(it, NodeText.LIFETIME), it.sex, adopted, it.birth?.date)
        }
        val families = genealogy.partnerFamilyIds(id)
        return Relations(
            individual = RelationLink(id, nodeText(individual, NodeText.LIFETIME), individual.sex, birth = individual.birth?.date),
            parents = genealogy.parents(id).mapNotNull { link(it) },
            // Partners by the marriage in their family, children by their birth; those without a date last
            spouses = families.mapNotNull { f ->
                genealogy.partnerIn(f, id)?.let { partner -> partner to genealogy.family(f)?.marriages?.firstOrNull()?.sortDate }
            }.byDate { it.second }.map { it.first }.distinct().mapNotNull { link(it) },
            children = genealogy.children(id).byDate { genealogy[it.id]?.birth?.sortDate }.mapNotNull { link(it.id, it.adopted) },
            partnerOfFamily = families.mapNotNull { f -> genealogy.partnerIn(f, id)?.let { p -> link(p)?.let { f to it } } }.toMap(),
            families = families,
            familyPartners = families.mapNotNull { f ->
                genealogy.family(f)?.let { family -> f to FamilyPartners(family.husband?.let(::link), family.wife?.let(::link)) }
            }.toMap(),
            canAddFather = genealogy.birthFamily(id)?.husband == null,
            childrenOfFamily = families.associateWith { f ->
                genealogy.childrenOf(f).mapNotNull { genealogy[it]?.name?.substringBefore(' ')?.takeIf { n -> n.isNotBlank() }?.let(::displayName) }
            },
            canAddMother = genealogy.birthFamily(id)?.wife == null,
            childFamilies = genealogy.childFamilyIds(id).associateWith { f ->
                genealogy.family(f)?.let { listOfNotNull(it.husband, it.wife) }.orEmpty()
                    .mapNotNull { genealogy[it]?.name?.takeIf { n -> n.isNotBlank() }?.let(::displayName) }
            },
        )
    }
}

/**
 * This map with [value] at [key], as the most recent, and without the oldest beyond [max] (a map
 * keeps the order in which keys were added); the keys of [keep] stay whatever their age.
 */
fun <K, V> Map<K, V>.withRecent(key: K, value: V, max: Int, keep: Set<K> = emptySet()): Map<K, V> {
    val all = (this - key) + (key to value)
    val others = all.keys.filter { it !in keep }
    val dropped = others.take((others.size - max).coerceAtLeast(0)).toSet()
    return all.filterKeys { it !in dropped }
}

/** The display copies on screen: the image in the viewer, and the portrait of the individual shown */
private fun TreeUiState.shownImages(): Set<String> {
    val viewed = imageView?.let { view -> person?.media?.firstOrNull { it.id == view.media }?.sha256 }
    val portrait = person?.let(::portraitOf)?.sha256
    return setOfNotNull(viewed, portrait)
}
