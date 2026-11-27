package org.barend.aitona.tree

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.tree_back
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.person.EventEditor
import org.barend.aitona.person.NamesEditor
import org.barend.aitona.person.NoPersonSelected
import org.barend.aitona.person.MediaEditor
import org.barend.aitona.person.RelativeEditor
import org.barend.aitona.person.DeleteIndividualDialog
import org.barend.aitona.person.RelativeKind
import org.barend.aitona.person.NoteEditor
import org.barend.aitona.person.PersonEvents
import org.barend.aitona.person.PersonHeader
import org.barend.aitona.person.ImageViewer
import org.barend.aitona.person.PersonNotesAndMedia
import org.barend.aitona.person.RelationSection
import org.barend.aitona.person.relationSections

/** What the Studio can change, for a user with EDIT: the actions of the details */
private class Editing(onAction: (TreeAction) -> Unit, canUploadMedia: Boolean) {
    val onEditNames: () -> Unit = { onAction(TreeAction.EditNames) }
    val onAddRelative: (RelativeKind) -> Unit = { onAction(TreeAction.AddRelative(it)) }
    val onDelete: () -> Unit = { onAction(TreeAction.DeleteIndividual) }
    val onEditEvent: (Int) -> Unit = { onAction(TreeAction.EditEvent(it)) }
    val onAddEvent: () -> Unit = { onAction(TreeAction.AddEvent) }
    val onEditNote: (Int) -> Unit = { onAction(TreeAction.EditNote(it)) }
    val onAddNote: () -> Unit = { onAction(TreeAction.AddNote) }
    val onEditMedia: (Int) -> Unit = { onAction(TreeAction.EditMedia(it)) }
    val onAddMedia: (() -> Unit)? = if (canUploadMedia) ({ onAction(TreeAction.AddMedia) }) else null
}

/** From this width: the tree, the details and the relations side by side */
private val WIDE = 840.dp
private val TREE_WIDTH = 380.dp
private val MIN_TREE_WIDTH = 240.dp
private val MIN_CENTER_WIDTH = 320.dp
private val RELATIONS_WIDTH = 280.dp

private val DpSaver = Saver<Dp, Float>(save = { it.value }, restore = { it.dp })

/** The line between the tree and the details: drag it to make the tree wider or narrower */
@Composable
private fun Splitter(onDrag: (Dp) -> Unit) {
    val density = LocalDensity.current
    Box(
        Modifier
            .fillMaxHeight()
            .width(8.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta -> onDrag(with(density) { delta.toDp() }) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        VerticalDivider()
    }
}

@Composable
fun TreeScreen(
    gateway: TreeGateway,
    messages: MessageStore,
    modifier: Modifier = Modifier,
    uriHandler: UriHandler = LocalUriHandler.current,
    /** One view model per key, such as per user: another user gets the tree loaded anew */
    key: String? = null,
    /** The Studio, for a user with EDIT: the details can be changed */
    canEdit: Boolean = false,
    /** Also with UPLOAD_MEDIA: files can be added */
    canUploadMedia: Boolean = false,
    /** The Reload of the settings */
    refresh: RefreshSignal? = null,
    viewModel: TreeViewModel = viewModel(key = key) {
        TreeViewModel(gateway, messages, openUrl = { uriHandler.openUri(it) }, refresh = refresh)
    },
) {
    val uiState by viewModel.treeUiState.collectAsState()
    TreeScreenContent(uiState, onAction = viewModel::onAction, modifier = modifier, canEdit = canEdit, canUploadMedia = canUploadMedia)
}

@Composable
fun TreeScreenContent(
    uiState: TreeUiState,
    onAction: (TreeAction) -> Unit,
    modifier: Modifier = Modifier,
    canEdit: Boolean = false,
    canUploadMedia: Boolean = false,
) {
    val editing = if (canEdit) remember(onAction, canUploadMedia) { Editing(onAction, canUploadMedia) } else null
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth >= WIDE) WideLayout(uiState, onAction, maxWidth, editing)
        else NarrowLayout(uiState, onAction, editing)
    }
    val relations = uiState.relations
    val eventDraft = uiState.eventDraft
    if (eventDraft != null && relations != null) {
        EventEditor(
            eventDraft, relations, uiState.isSavingEvent,
            onChange = { onAction(TreeAction.ChangeEvent(it)) },
            onSave = { onAction(TreeAction.SaveEvent) },
            onDelete = { onAction(TreeAction.DeleteEvent) },
            onCancel = { onAction(TreeAction.CancelEvent) },
        )
    }
    val noteDraft = uiState.noteDraft
    if (noteDraft != null && relations != null) {
        NoteEditor(
            noteDraft, relations, uiState.isSavingNote,
            onChange = { onAction(TreeAction.ChangeNote(it)) },
            onSave = { onAction(TreeAction.SaveNote) },
            onDelete = { onAction(TreeAction.DeleteNote) },
            onCancel = { onAction(TreeAction.CancelNote) },
        )
    }
    uiState.deleteConfirmation?.let { confirmation ->
        DeleteIndividualDialog(
            confirmation, uiState.isDeleting,
            onConfirm = { onAction(TreeAction.ConfirmDeleteIndividual) },
            onCancel = { onAction(TreeAction.CancelDeleteIndividual) },
        )
    }
    val relativeDraft = uiState.relativeDraft
    if (relativeDraft != null && relations != null) {
        RelativeEditor(
            relativeDraft, relations, uiState.isSavingRelative,
            onChange = { onAction(TreeAction.ChangeRelative(it)) },
            onSave = { onAction(TreeAction.SaveRelative) },
            onCancel = { onAction(TreeAction.CancelRelative) },
        )
    }
    uiState.mediaDraft?.let { draft ->
        MediaEditor(
            draft, uiState.isSavingMedia,
            onChange = { onAction(TreeAction.ChangeMedia(it)) },
            onSave = { onAction(TreeAction.SaveMedia) },
            onDelete = { onAction(TreeAction.DeleteMedia) },
            onCancel = { onAction(TreeAction.CancelMedia) },
        )
    }
    uiState.namesDraft?.let { draft ->
        NamesEditor(
            draft, uiState.isSavingNames,
            onChange = { onAction(TreeAction.ChangeNames(it)) },
            onSave = { onAction(TreeAction.SaveNames) },
            onCancel = { onAction(TreeAction.CancelNames) },
        )
    }
    uiState.imageView?.let { view ->
        val item = uiState.person?.media?.firstOrNull { it.id == view.media } ?: return@let
        ImageViewer(view, item, item.sha256?.let { uiState.images[it] }, onAction, canEdit)
    }
}

/** As in the Delphi version: the tree left, the details in the center, the relations right */
@Composable
private fun WideLayout(uiState: TreeUiState, onAction: (TreeAction) -> Unit, screenWidth: Dp, editing: Editing?) {
    var treeWidth by rememberSaveable(stateSaver = DpSaver) { mutableStateOf(TREE_WIDTH) }
    val maxTreeWidth = (screenWidth - MIN_CENTER_WIDTH - RELATIONS_WIDTH).coerceAtLeast(MIN_TREE_WIDTH)
    val width = treeWidth.coerceIn(MIN_TREE_WIDTH, maxTreeWidth)
    Row(Modifier.fillMaxSize()) {
        TreeContent(uiState, onAction, Modifier.width(width))
        Splitter(onDrag = { delta -> treeWidth = (width + delta).coerceIn(MIN_TREE_WIDTH, maxTreeWidth) })
        val relations = uiState.relations
        if (relations == null) {
            NoPersonSelected(Modifier.weight(1f))
            return@Row
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            PersonHeader(relations, uiState.person, uiState.isPersonLoading, onEditNames = editing?.onEditNames, onAddRelative = editing?.onAddRelative, onDelete = editing?.onDelete)
            HorizontalDivider()
            PersonEvents(
                relations, uiState.person, Modifier.weight(0.55f).verticalScroll(rememberScrollState()),
                onEditEvent = editing?.onEditEvent, onAddEvent = editing?.onAddEvent,
            )
            HorizontalDivider()
            PersonNotesAndMedia(
                relations, uiState.person, uiState.images, onAction,
                modifier = Modifier.weight(0.45f),
                contentModifier = Modifier.verticalScroll(rememberScrollState()),
                onEditNote = editing?.onEditNote, onAddNote = editing?.onAddNote,
                onEditMedia = editing?.onEditMedia, onAddMedia = editing?.onAddMedia,
            )
        }
        VerticalDivider()
        Column(Modifier.width(RELATIONS_WIDTH).fillMaxHeight()) {
            for ((index, section) in relationSections(relations).withIndex()) {
                if (index > 0) HorizontalDivider()
                RelationSection(
                    section.first, section.second, onSelect = { onAction(TreeAction.Reveal(it)) },
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                )
            }
        }
    }
}

/** On a phone: the tree; a tap on a person shows their details, with a way back */
@Composable
private fun NarrowLayout(uiState: TreeUiState, onAction: (TreeAction) -> Unit, editing: Editing?) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val relations = uiState.relations
    if (!showDetails || relations == null) {
        TreeContent(
            uiState,
            onAction = { action ->
                onAction(action)
                // A tap on a row or a search result; not the keyboard
                if (action is TreeAction.Select || action is TreeAction.Reveal) showDetails = true
            },
            modifier = Modifier.fillMaxSize(),
        )
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TextButton(onClick = { showDetails = false }) { Text(stringResource(Res.string.tree_back)) }
        PersonHeader(relations, uiState.person, uiState.isPersonLoading, onEditNames = editing?.onEditNames, onAddRelative = editing?.onAddRelative, onDelete = editing?.onDelete)
        HorizontalDivider()
        PersonEvents(relations, uiState.person, onEditEvent = editing?.onEditEvent, onAddEvent = editing?.onAddEvent)
        PersonNotesAndMedia(
            relations, uiState.person, uiState.images, onAction,
            onEditNote = editing?.onEditNote, onAddNote = editing?.onAddNote,
            onEditMedia = editing?.onEditMedia, onAddMedia = editing?.onAddMedia,
        )
        for (section in relationSections(relations)) {
            HorizontalDivider()
            RelationSection(section.first, section.second, onSelect = { onAction(TreeAction.Reveal(it)) })
        }
    }
}
