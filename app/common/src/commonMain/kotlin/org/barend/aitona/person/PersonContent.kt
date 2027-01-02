package org.barend.aitona.person

import org.barend.aitona.resources.person_no_citations
import org.barend.aitona.resources.person_add_citation
import org.barend.aitona.resources.person_sources_tab
import org.barend.aitona.resources.move_down
import org.barend.aitona.resources.move_up
import androidx.compose.material3.IconButton
import org.barend.aitona.foundation.DroppedFile
import org.barend.aitona.foundation.ServiceSettings
import org.barend.aitona.foundation.fileDrop
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_edit
import org.barend.aitona.resources.button_open
import org.barend.aitona.resources.name_label
import org.barend.aitona.resources.relative_menu
import org.barend.aitona.resources.link_menu
import org.barend.aitona.resources.unlink_from_parents
import org.barend.aitona.resources.unlink_from_family
import org.barend.aitona.resources.sort_children
import androidx.compose.material3.HorizontalDivider
import org.barend.aitona.resources.person_edit_names
import org.barend.aitona.resources.person_events
import org.barend.aitona.resources.marked_wrong
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import org.barend.aitona.resources.person_add_event
import org.barend.aitona.resources.person_no_events
import org.barend.aitona.resources.person_media_tab
import org.barend.aitona.resources.person_notes_tab
import org.barend.aitona.resources.person_add_note
import org.barend.aitona.resources.person_no_notes
import org.barend.aitona.resources.event_with
import org.barend.aitona.resources.person_note_family
import org.barend.aitona.resources.person_add_media
import org.barend.aitona.resources.person_no_media
import org.barend.aitona.resources.person_none_known
import org.barend.aitona.resources.adopted
import org.barend.aitona.resources.person_parents
import org.barend.aitona.resources.person_spouses
import org.barend.aitona.resources.person_children
import org.barend.aitona.resources.person_select
import org.barend.aitona.resources.media_no_preview
import org.barend.aitona.resources.media_not_uploaded
import org.barend.aitona.resources.media_file
import org.barend.aitona.foundation.text
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.StringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Spacer
import org.barend.aitona.foundation.AppIcons
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.barend.aitona.tree.TreeAction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import org.barend.aitona.tree.RelationLink
import org.barend.aitona.tree.Relations
import org.barend.aitona.foundation.displayedDate

// The parts of the details of the selected individual, after the Delphi version: names and ids
// on top, the events in the center, notes and media below, and the relations on the right.
// The screen arranges them: side by side on a wide screen, below each other on a phone.

/**
 * Names and ids. Until the details are there: the name from the tree. With [onEditNames] (the
 * Studio, a user with EDIT) a button to edit the names, once the details are there; with
 * [onAddRelative] a menu to add a new father, mother, spouse, child, or brother or sister; with
 * [onDelete] a button to delete the individual (after a confirmation); with [onLinkAction] a menu
 * to link someone in the tree as a relative, to unlink the individual from a family, and to sort
 * the children of a family by birth.
 */
@Composable
fun PersonHeader(
    relations: Relations,
    person: PersonResponse?,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
    onEditNames: (() -> Unit)? = null,
    onAddRelative: ((RelativeKind) -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    images: Map<String, ImageBitmap> = emptyMap(),
    onAction: ((TreeAction) -> Unit)? = null,
    onLinkAction: ((TreeAction) -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val portrait = person?.let(::portraitOf)
        if (portrait != null && onAction != null) {
            val bitmap = images[portrait.sha256]
            LaunchedEffect(portrait.sha256, bitmap == null) { if (bitmap == null) onAction(TreeAction.LoadImage(portrait.sha256)) }
            Box(
                Modifier.width(PORTRAIT_WIDTH).height(PORTRAIT_HEIGHT).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) PortraitImage(bitmap, portrait.crop, Modifier.fillMaxSize())
            }
        }
        PersonHeaderText(relations, person, isLoading, onEditNames, onAddRelative, onDelete, onLinkAction, Modifier.weight(1f))
    }
}

private val PORTRAIT_WIDTH = 60.dp
private val PORTRAIT_HEIGHT = 80.dp

@Composable
private fun PersonHeaderText(
    relations: Relations,
    person: PersonResponse?,
    isLoading: Boolean,
    onEditNames: (() -> Unit)?,
    onAddRelative: ((RelativeKind) -> Unit)?,
    onDelete: (() -> Unit)?,
    onLinkAction: ((TreeAction) -> Unit)?,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // Wrong names: marked in the Studio, left out in the Viewer (unless there is no other)
        val names = person?.names.orEmpty().let { all -> if (onEditNames != null) all else all.filter { !it.wrong }.ifEmpty { all } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                names.firstOrNull()?.let(::fullName) ?: relations.individual.text,
                style = MaterialTheme.typography.headlineSmall.wrongIf(names.firstOrNull()?.wrong == true),
                modifier = Modifier.weight(1f),
            )
            if (onEditNames != null && person != null) {
                IconButton(onClick = onEditNames) { Icon(AppIcons.Edit, contentDescription = stringResource(Res.string.person_edit_names)) }
            }
            if (onAddRelative != null && person != null) AddRelativeMenu(relations, onAddRelative)
            if (onLinkAction != null && person != null) LinkMenu(relations, onLinkAction)
            if (onDelete != null && person != null) {
                DeleteButton(onDelete)
            }
        }
        names.firstOrNull()?.type?.takeIf { it.isNotBlank() }?.let {
            Text(nameTypeLabel(it).text(), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
        names.firstOrNull()?.let { NameNotes(it) }
        for (name in names.drop(1)) {
            val type = name.type?.takeIf { it.isNotBlank() }?.let { " (${nameTypeLabel(it).text()})" }.orEmpty()
            val wrong = if (name.wrong) " · " + stringResource(Res.string.marked_wrong) else ""
            Text(
                stringResource(Res.string.name_label, nameLabel(name).text(), fullName(name)) + type + wrong,
                style = MaterialTheme.typography.bodyMedium.wrongIf(name.wrong),
            )
            NameNotes(name)
        }
        when {
            person != null -> Text(idLine(person), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            isLoading -> CircularProgressIndicator(Modifier.padding(top = 4.dp).width(20.dp), strokeWidth = 2.dp)
        }
    }
}

/** The notes of a name, in gray, as those of an event */
@Composable
private fun NameNotes(name: PersonName) {
    for (note in name.notes) {
        note.text?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.Gray) }
    }
}

/** "Add relative ▾": the kinds that can be added (no second father or mother) */
@Composable
private fun AddRelativeMenu(relations: Relations, onAddRelative: (RelativeKind) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(Res.string.relative_menu), Modifier.padding(start = 4.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val kinds = RelativeKind.entries.filter {
                (it != RelativeKind.FATHER || relations.canAddFather) && (it != RelativeKind.MOTHER || relations.canAddMother)
            }
            for (kind in kinds) {
                DropdownMenuItem(
                    text = { Text(stringResource(relativeLabel(kind))) },
                    onClick = {
                        open = false
                        onAddRelative(kind)
                    },
                )
            }
        }
    }
}

/**
 * "Link ▾": someone in the tree as a relative; the individual out of one of their families; the
 * children of a family by birth
 */
@Composable
private fun LinkMenu(relations: Relations, onAction: (TreeAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    fun act(action: TreeAction) {
        open = false
        onAction(action)
    }
    Box {
        TextButton(onClick = { open = true }) { Text(stringResource(Res.string.link_menu)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (kind in RelativeKind.entries) {
                DropdownMenuItem(text = { Text(stringResource(relativeLabel(kind))) }, onClick = { act(TreeAction.LinkRelative(kind)) })
            }
            if (relations.childFamilies.isNotEmpty() || relations.families.isNotEmpty()) HorizontalDivider()
            for ((family, parents) in relations.childFamilies) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.unlink_from_parents, parents.joinToString(", ").ifEmpty { "-" })) },
                    onClick = { act(TreeAction.Unlink(family)) },
                )
            }
            for (family in relations.families) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.unlink_from_family, ownerText(family, relations))) },
                    onClick = { act(TreeAction.Unlink(family)) },
                )
            }
            val sortable = relations.families.filter { relations.childrenOfFamily[it].orEmpty().size > 1 }
            if (sortable.isNotEmpty()) HorizontalDivider()
            for (family in sortable) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.sort_children, ownerText(family, relations))) },
                    onClick = { act(TreeAction.SortChildren(family)) },
                )
            }
        }
    }
}

/**
 * The events, by date: own ones, and those of the families (such as the marriage, with the
 * partner). With [onEditEvent] and [onAddEvent] (the Studio, a user with EDIT): a click on an
 * event edits it, and a button adds one.
 */
@Composable
fun PersonEvents(
    relations: Relations,
    person: PersonResponse?,
    modifier: Modifier = Modifier,
    onEditEvent: ((Int) -> Unit)? = null,
    onAddEvent: (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(Res.string.person_events))
            Spacer(Modifier.weight(1f))
            if (onAddEvent != null && person != null) {
                TextButton(onClick = onAddEvent) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(Res.string.person_add_event), Modifier.padding(start = 4.dp))
                }
            }
        }
        // Wrong events: marked in the Studio, left out in the Viewer
        val events = person?.events.orEmpty().let { all -> if (onEditEvent != null) all else all.filter { !it.wrong } }
        if (person != null && events.isEmpty()) Empty(stringResource(Res.string.person_no_events))
        for (event in events) {
            val partner = event.family?.let { relations.partnerOfFamily[it]?.text }
            val partners = event.family?.let { relations.familyPartners[it] }
            Row(if (onEditEvent != null) Modifier.fillMaxWidth().clickable { onEditEvent(event.id) } else Modifier) {
                Column(Modifier.width(140.dp)) {
                    Text(eventTitle(event).text(), style = MaterialTheme.typography.titleSmall.wrongIf(event.wrong))
                    if (event.wrong) Text(stringResource(Res.string.marked_wrong), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Column {
                    val whenAndWhere = eventWhenAndWhere(event)
                    if (whenAndWhere.isNotEmpty()) Text(whenAndWhere, style = MaterialTheme.typography.bodyMedium)
                    for (line in eventDetails(event, partner, partners)) {
                        Text(line.text(), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                    }
                }
            }
        }
    }
}

/** Struck through when [wrong] */
private fun TextStyle.wrongIf(wrong: Boolean): TextStyle = if (wrong) copy(textDecoration = TextDecoration.LineThrough) else this

private const val MEDIA_TAB = 0
private const val NOTES_TAB = 1
private const val SOURCES_TAB = 2

/**
 * Media and notes, in tabs (media first); [contentModifier] for the content below the tabs (to
 * scroll it). The notes: the individual's, their families', and those of their names and events.
 * With [onEditNote], [onMoveNote] and [onAddNote] (the Studio, a user with EDIT): a click on a note
 * edits it, arrows move it among its owner's notes, and a button adds one; likewise [onEditMedia]
 * and [onAddMedia] (adding also needs
 * UPLOAD_MEDIA) for the media.
 */
@Composable
fun PersonNotesAndMedia(
    relations: Relations,
    person: PersonResponse?,
    /** The thumbnails of the media grid, by sha256 */
    thumbnails: Map<String, ImageBitmap>,
    onAction: (TreeAction) -> Unit,
    /** The files whose display copy could not be loaded */
    failedMedia: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    onEditNote: ((NoteItem) -> Unit)? = null,
    onMoveNote: ((NoteItem, Boolean) -> Unit)? = null,
    onAddNote: (() -> Unit)? = null,
    onEditMedia: ((Int) -> Unit)? = null,
    onAddMedia: (() -> Unit)? = null,
    /** Files dropped on the media tab (adding needs UPLOAD_MEDIA too) */
    onDropMedia: ((List<DroppedFile>) -> Unit)? = null,
    onEditCitation: ((CitationItem) -> Unit)? = null,
    onMoveCitation: ((CitationItem, Boolean) -> Unit)? = null,
    onAddCitation: (() -> Unit)? = null,
) {
    var tab by rememberSaveable { mutableIntStateOf(MEDIA_TAB) }
    val config by ServiceSettings.config.collectAsState()
    val notes = person?.let(::allNotes).orEmpty()
    val media = person?.media.orEmpty().sortedForGallery()
    val citations = person?.let(::allCitations).orEmpty()
    // The notes and the sources can be left out (HAS_NOTES, HAS_SOURCES): then their tab is not shown
    val tabs = listOfNotNull(MEDIA_TAB, NOTES_TAB.takeIf { config.hasNotes }, SOURCES_TAB.takeIf { config.hasSources })
    val shownTab = if (tab in tabs) tab else MEDIA_TAB
    Column(modifier.fillMaxWidth()) {
        PrimaryTabRow(selectedTabIndex = tabs.indexOf(shownTab)) {
            Tab(selected = shownTab == MEDIA_TAB, onClick = { tab = MEDIA_TAB }, text = { Text(stringResource(Res.string.person_media_tab, media.size)) })
            if (config.hasNotes) {
                Tab(selected = shownTab == NOTES_TAB, onClick = { tab = NOTES_TAB }, text = { Text(stringResource(Res.string.person_notes_tab, notes.size)) })
            }
            if (config.hasSources) {
                Tab(selected = shownTab == SOURCES_TAB, onClick = { tab = SOURCES_TAB }, text = { Text(stringResource(Res.string.person_sources_tab, citations.size)) })
            }
        }
        val dropModifier = if (onDropMedia != null && shownTab == MEDIA_TAB) Modifier.fileDrop(onDropMedia) else Modifier
        Column(contentModifier.then(dropModifier).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (shownTab == SOURCES_TAB) {
                if (onAddCitation != null && person != null) {
                    TextButton(onClick = onAddCitation) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(Res.string.person_add_citation), Modifier.padding(start = 4.dp))
                    }
                }
                if (person != null && citations.isEmpty()) Empty(stringResource(Res.string.person_no_citations))
                for ((index, item) in citations.withIndex()) {
                    val citation = item.citation
                    val clickable = if (onEditCitation != null) Modifier.weight(1f).clickable { onEditCitation(item) } else Modifier.weight(1f)
                    Row(verticalAlignment = Alignment.Top) {
                        Column(clickable, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (item.target != CitationTarget()) {
                                Text(citationTargetText(item.target, relations, person), style = MaterialTheme.typography.labelMedium)
                            }
                            Text(citationText(citation), style = MaterialTheme.typography.bodyMedium)
                            citation.quality?.takeIf { it.isNotBlank() }?.let {
                                Text(qualityText(it), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                            }
                            citation.text?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                            }
                        }
                        if (onMoveCitation != null) {
                            IconButton(onClick = { onMoveCitation(item, true) }, enabled = canMoveCitation(citations, index, up = true)) {
                                Icon(AppIcons.Up, contentDescription = stringResource(Res.string.move_up))
                            }
                            IconButton(onClick = { onMoveCitation(item, false) }, enabled = canMoveCitation(citations, index, up = false)) {
                                Icon(AppIcons.Down, contentDescription = stringResource(Res.string.move_down))
                            }
                        }
                    }
                }
            } else if (shownTab == NOTES_TAB) {
                if (onAddNote != null && person != null) {
                    TextButton(onClick = onAddNote) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(Res.string.person_add_note), Modifier.padding(start = 4.dp))
                    }
                }
                if (person != null && notes.isEmpty()) Empty(stringResource(Res.string.person_no_notes))
                for ((index, item) in notes.withIndex()) {
                    val note = item.note
                    val clickable = if (onEditNote != null && note.id != null) Modifier.weight(1f).clickable { onEditNote(item) } else Modifier.weight(1f)
                    Row(verticalAlignment = Alignment.Top) {
                        Column(clickable, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val target = item.target
                            val about = listOfNotNull(
                                note.type?.takeIf { it.isNotBlank() },
                                target.family?.let { f -> relations.partnerOfFamily[f]?.let { stringResource(Res.string.event_with, it.text) } ?: stringResource(Res.string.person_note_family) },
                                if (target.name != null || target.event != null) noteTargetText(target, relations, person) else null,
                            )
                            if (about.isNotEmpty()) Text(about.joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                            Text(note.text.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                        }
                        if (onMoveNote != null) {
                            IconButton(onClick = { onMoveNote(item, true) }, enabled = canMove(notes, index, up = true)) {
                                Icon(AppIcons.Up, contentDescription = stringResource(Res.string.move_up))
                            }
                            IconButton(onClick = { onMoveNote(item, false) }, enabled = canMove(notes, index, up = false)) {
                                Icon(AppIcons.Down, contentDescription = stringResource(Res.string.move_down))
                            }
                        }
                    }
                }
            } else {
                if (onAddMedia != null && person != null) {
                    TextButton(onClick = onAddMedia) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(Res.string.person_add_media), Modifier.padding(start = 4.dp))
                    }
                }
                if (person != null && media.isEmpty()) Empty(stringResource(Res.string.person_no_media))
                MediaGrid(media, thumbnails, failedMedia, onAction, onEditMedia)
            }
        }
    }
}

/** One group of relations ("Parents"), each a link that selects them */
@Composable
fun RelationSection(title: StringResource, links: List<RelationLink>, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        SectionTitle(stringResource(title))
        if (links.isEmpty()) Empty(stringResource(Res.string.person_none_known))
        for (link in links) {
            Text(
                if (link.adopted) stringResource(Res.string.adopted, link.text) else link.text,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().clickable { onSelect(link.id) }.padding(vertical = 4.dp),
            )
        }
    }
}

/** The relations as the right column shows them: parents, spouses, children */
fun relationSections(relations: Relations): List<Pair<StringResource, List<RelationLink>>> = listOf(
    Res.string.person_parents to relations.parents,
    Res.string.person_spouses to relations.spouses,
    Res.string.person_children to relations.children,
)

/** When nothing (or a group row) is selected */
@Composable
fun NoPersonSelected(modifier: Modifier = Modifier) {
    Box(modifier.padding(24.dp)) { Empty(stringResource(Res.string.person_select)) }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun Empty(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, color = Color.Gray)
}

private val THUMBNAIL_WIDTH = 180.dp
private val THUMBNAIL_HEIGHT = 140.dp

/** The media as cards: an image as a thumbnail (a click shows it larger, with its arrows), a document as a link */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaGrid(
    media: List<PersonMedia>,
    thumbnails: Map<String, ImageBitmap>,
    failedMedia: Set<String>,
    onAction: (TreeAction) -> Unit,
    onEditMedia: ((Int) -> Unit)?,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (item in media) {
            Column(Modifier.width(THUMBNAIL_WIDTH)) {
                val sha256 = item.sha256
                Box(
                    Modifier.fillMaxWidth().height(THUMBNAIL_HEIGHT)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                        .let { if (sha256 != null && item.display) it.clickable { onAction(TreeAction.ShowImage(item.id)) } else it },
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        sha256 == null -> Empty(stringResource(Res.string.media_not_uploaded))
                        sha256 in failedMedia -> Empty(stringResource(Res.string.media_no_preview))
                        item.display -> {
                            val bitmap = thumbnails[sha256]
                            // Again when it was dropped from the cache while still shown
                            LaunchedEffect(sha256, bitmap == null) { if (bitmap == null) onAction(TreeAction.LoadThumbnail(sha256)) }
                            if (bitmap != null) {
                                Image(bitmap, item.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
                            } else {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        }
                        else -> Text(documentLabel(item) ?: stringResource(Res.string.media_file), style = MaterialTheme.typography.titleMedium, color = Color.Gray)
                    }
                }
                Text(mediaTitle(item), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                item.date?.let { Text(displayedDate(it), style = MaterialTheme.typography.bodySmall, color = Color.Gray) }
                for (note in item.notes) {
                    note.text?.takeIf { it.isNotBlank() }?.let { Text(shortenNote(it), style = MaterialTheme.typography.bodySmall, color = Color.Gray) }
                }
                // An image with a preview is opened, edited and given notes in its viewer
                val inViewer = sha256 != null && item.display
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (sha256 != null && !inViewer) {
                        Text(
                            stringResource(Res.string.button_open),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clickable { onAction(TreeAction.OpenMedia(sha256)) }.padding(vertical = 2.dp),
                        )
                    }
                    if (onEditMedia != null && !inViewer) {
                        Text(
                            stringResource(Res.string.button_edit),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clickable { onEditMedia(item.id) }.padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The longest note text shown in the media grid; a longer text is cut here and gets "..." */
private const val MAX_GRID_NOTE_LENGTH = 80

/** A note for the media grid: at most [MAX_GRID_NOTE_LENGTH] characters, then "..." when it is longer */
internal fun shortenNote(text: String): String =
    if (text.length > MAX_GRID_NOTE_LENGTH) text.take(MAX_GRID_NOTE_LENGTH) + "..." else text

internal fun mediaTitle(item: PersonMedia): String =
    item.title?.takeIf { it.isNotBlank() } ?: item.file?.substringAfterLast('/')?.substringAfterLast('\\') ?: "?"

/** "PDF", "DOCX": what a document is, by its extension */
private fun documentLabel(item: PersonMedia): String? =
    item.file?.substringAfterLast('.', "")?.uppercase()?.takeIf { it.isNotEmpty() && it.length <= 5 }
