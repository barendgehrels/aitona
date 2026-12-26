package org.barend.aitona.tree

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_search
import org.barend.aitona.resources.button_close
import org.barend.aitona.resources.search_placeholder
import org.barend.aitona.resources.search_nothing_found
import org.barend.aitona.resources.search_first_found
import org.barend.aitona.resources.search_found
import org.barend.aitona.resources.tree_descendants
import org.barend.aitona.resources.tree_ancestors_of_selected
import org.barend.aitona.resources.node_name
import org.barend.aitona.resources.node_lifetime
import org.barend.aitona.resources.node_age
import org.barend.aitona.resources.node_birth
import org.barend.aitona.resources.node_death
import org.barend.aitona.resources.node_descendants
import org.barend.aitona.resources.node_id
import org.barend.aitona.resources.tree_spouses
import org.barend.aitona.resources.tree_left_out
import org.barend.aitona.resources.adopted
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SingleChoiceSegmentedButtonRowScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.size
import org.barend.aitona.foundation.AppIcons
import org.barend.aitona.foundation.Hint
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp

private val INDENT = 20.dp

/** The tree: a toolbar, and the visible rows in a lazy list (only the rows on screen are drawn). */
@Composable
fun TreeContent(uiState: TreeUiState, onAction: (TreeAction) -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxSize()) {
        SearchBar(onAction)
        uiState.searchResults?.let { SearchResults(it, uiState.selectedRow?.individualId, onAction) }
        TreeToolbar(uiState, onAction)
        Box(Modifier.fillMaxSize()) {
            TreeRows(uiState, onAction)
            if (uiState.isLoading) CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
}

/** A search field and button, as on top of the tree in the Delphi version; Enter searches too */
@Composable
private fun SearchBar(onAction: (TreeAction) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val search = { onAction(TreeAction.Search(query)) }
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(Res.string.search_placeholder)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            modifier = Modifier.weight(1f).onPreviewKeyEvent { event ->
                val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                if (enter && event.type == KeyEventType.KeyDown) search()
                enter
            },
        )
        val label = stringResource(Res.string.button_search)
        Hint(label) {
            FilledIconButton(onClick = search) { Icon(AppIcons.Search, contentDescription = label) }
        }
    }
}

private val RESULTS_HEIGHT = 220.dp

/** The results of a search; a click selects one in the tree */
@Composable
private fun SearchResults(results: List<RelationLink>, selectedId: Int?, onAction: (TreeAction) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val count = when {
                results.isEmpty() -> stringResource(Res.string.search_nothing_found)
                results.size >= MAX_SEARCH_RESULTS -> pluralStringResource(Res.plurals.search_first_found, results.size, results.size)
                else -> pluralStringResource(Res.plurals.search_found, results.size, results.size)
            }
            Text(count, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { onAction(TreeAction.ClearSearch) }) { Text(stringResource(Res.string.button_close)) }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = RESULTS_HEIGHT)) {
            items(results, key = { it.id }) { result ->
                val background = if (result.id == selectedId) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                Row(
                    Modifier.fillMaxWidth().background(background)
                        .clickable { onAction(TreeAction.Reveal(result.id)) }
                        .padding(vertical = 3.dp, horizontal = 4.dp),
                ) {
                    Text(sexSign(result.sex), color = sexColor(result.sex), modifier = Modifier.width(INDENT))
                    Text(result.text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun TreeToolbar(uiState: TreeUiState, onAction: (TreeAction) -> Unit) {
    // One row: the mode, and what a node shows; scrolls when the tree is narrow
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val isPedigree = uiState.mode is TreeMode.Pedigree
        SingleChoiceSegmentedButtonRow {
            IconSegment(
                label = stringResource(Res.string.tree_descendants), icon = AppIcons.Descendants,
                selected = !isPedigree, index = 0, count = 2,
                onClick = { onAction(TreeAction.ShowDescendants) },
            )
            IconSegment(
                label = stringResource(Res.string.tree_ancestors_of_selected), icon = AppIcons.Ancestors,
                selected = isPedigree, index = 1, count = 2,
                enabled = uiState.selectedRow?.individualId != null,
                onClick = { onAction(TreeAction.ShowPedigree) },
            )
        }
        SingleChoiceSegmentedButtonRow {
            for ((index, nodeText) in NodeText.entries.withIndex()) {
                IconSegment(
                    label = stringResource(nodeText.label), icon = nodeText.icon,
                    selected = uiState.nodeText == nodeText, index = index, count = NodeText.entries.size,
                    onClick = { onAction(TreeAction.SetNodeText(nodeText)) },
                )
            }
        }
    }
}

/** The width of a segment: an icon with a little room, narrower than Material's minimum */
private val SEGMENT_WIDTH = 36.dp

/** One segment with an icon only; its label as hint and for screen readers */
@Composable
private fun SingleChoiceSegmentedButtonRowScope.IconSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    SegmentedButton(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = SegmentedButtonDefaults.itemShape(index, count),
        modifier = Modifier.width(SEGMENT_WIDTH),
        contentPadding = PaddingValues(0.dp),
        icon = {},      // no check mark: the color shows the choice
    ) {
        Hint(label) { Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp)) }
    }
}

private val NodeText.label: StringResource
    get() = when (this) {
        NodeText.NAME -> Res.string.node_name
        NodeText.LIFETIME -> Res.string.node_lifetime
        NodeText.AGE -> Res.string.node_age
        NodeText.BIRTH -> Res.string.node_birth
        NodeText.DEATH -> Res.string.node_death
        NodeText.DESCENDANTS -> Res.string.node_descendants
        NodeText.ID -> Res.string.node_id
    }

private val NodeText.icon: ImageVector
    get() = when (this) {
        NodeText.NAME -> AppIcons.Person
        NodeText.LIFETIME -> AppIcons.Lifetime
        NodeText.AGE -> AppIcons.Age
        NodeText.BIRTH -> AppIcons.Birth
        NodeText.DEATH -> AppIcons.Death
        NodeText.DESCENDANTS -> AppIcons.People
        NodeText.ID -> AppIcons.Id
    }

@Composable
private fun TreeRows(uiState: TreeUiState, onAction: (TreeAction) -> Unit) {
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val selectedIndex = uiState.rows.indexOfFirst { it.key == uiState.selectedKey }

    // Keep the selection in view when it moves by keyboard
    LaunchedEffect(selectedIndex) {
        if (selectedIndex < 0) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) return@LaunchedEffect
        val first = visible.first().index
        val last = visible.last().index
        if (selectedIndex <= first) listState.scrollToItem(selectedIndex)
        else if (selectedIndex >= last) listState.scrollToItem((selectedIndex - (last - first) + 1).coerceAtLeast(0))
    }
    LaunchedEffect(uiState.rows.isNotEmpty()) {
        // requestFocus throws while the node is not attached yet: then the focus waits for the next time
        if (uiState.rows.isNotEmpty()) {
            try {
                focusRequester.requestFocus()
            } catch (_: IllegalStateException) {
            }
        }
    }

    // Deep trees are wider than the pane: the rows scroll sideways together, with a slider below
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val horizontal = rememberScrollState()
        val density = LocalDensity.current
        val maxDepth = uiState.rows.maxOfOrNull { it.depth } ?: 0
        val contentWidth = maxOf(maxWidth, INDENT * (maxDepth + 2) + TEXT_ROOM)
        val selectedDepth = uiState.selectedRow?.depth ?: 0

        // Keep the start of the selected row in view when it goes deeper or less deep
        LaunchedEffect(selectedDepth, maxWidth) {
            with(density) {
                val start = (INDENT * selectedDepth).roundToPx()
                val visibleText = (maxWidth - TEXT_ROOM / 2).roundToPx().coerceAtLeast(INDENT.roundToPx())
                val margin = (INDENT * 2).roundToPx()
                when {
                    start < horizontal.value -> horizontal.animateScrollTo((start - margin).coerceAtLeast(0))
                    start > horizontal.value + visibleText -> horizontal.animateScrollTo(start - margin)
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .horizontalScroll(horizontal)
                .width(contentWidth)
                .fillMaxHeight()
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val action = when (event.key) {
                        Key.DirectionUp -> TreeAction.Up
                        Key.DirectionDown -> TreeAction.Down
                        Key.DirectionRight, Key.Plus, Key.NumPadAdd -> TreeAction.Right
                        Key.DirectionLeft, Key.Minus, Key.NumPadSubtract -> TreeAction.Left
                        Key.Enter, Key.NumPadEnter -> uiState.selectedKey?.let { TreeAction.Toggle(it) }
                        else -> null
                    }
                    action?.let(onAction)
                    action != null
                }
                .focusable(),
            contentPadding = PaddingValues(bottom = SLIDER_HEIGHT + 8.dp),
        ) {
            itemsIndexed(uiState.rows, key = { _, row -> row.key }) { index, row ->
                TreeRow(row, selected = index == selectedIndex, onAction = onAction)
            }
        }
        HorizontalSlider(horizontal, Modifier.align(Alignment.BottomStart))
    }
}

/** Room for the text of the deepest row, beyond its indentation */
private val TEXT_ROOM = 320.dp
private val SLIDER_HEIGHT = 8.dp

/**
 * A slider for [scroll], on every platform (the desktop's scrollbars are not in common code):
 * drag the thumb, or tap the track to move there. Not shown when there is nothing to scroll.
 */
@Composable
private fun HorizontalSlider(scroll: ScrollState, modifier: Modifier = Modifier) {
    // Nothing to scroll, or not measured yet (the maximum is Int.MAX_VALUE until the first layout)
    if (scroll.maxValue <= 0 || scroll.maxValue == Int.MAX_VALUE) return
    val scope = rememberCoroutineScope()
    BoxWithConstraints(
        modifier.fillMaxWidth().height(SLIDER_HEIGHT + 4.dp).padding(vertical = 2.dp, horizontal = 4.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(4.dp)),
    ) {
        val track = constraints.maxWidth.toFloat()
        if (!track.isFinite() || track <= 0f) return@BoxWithConstraints
        val maxValue = scroll.maxValue.toFloat()
        // The viewport is about as wide as the track
        val thumb = (track * track / (track + maxValue)).coerceIn(track / 10, track * 0.9f)
        val toScroll = maxValue / (track - thumb)
        Box(
            Modifier.fillMaxSize().pointerInput(scroll.maxValue, track) {
                detectTapGestures { tap ->
                    scope.launch { scroll.animateScrollTo(((tap.x - thumb / 2) * toScroll).toInt()) }
                }
            },
        )
        Box(
            Modifier
                // Read in the layout phase: scrolling moves the thumb without a recomposition
                .offset { IntOffset(thumbOffset(track - thumb, scroll.value, scroll.maxValue), 0) }
                .width(with(LocalDensity.current) { thumb.toDp() })
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta -> scope.launch { scroll.scrollBy(delta * toScroll) } },
                ),
        )
    }
}

/**
 * Where the thumb starts, for [value] of [maxValue], with [room] to move in. Read in the layout
 * phase, also while the window resizes, so anything not finite (no room, nothing to scroll) is 0.
 */
internal fun thumbOffset(room: Float, value: Int, maxValue: Int): Int {
    if (maxValue <= 0 || !room.isFinite() || room <= 0f) return 0
    val offset = room * (value.toFloat() / maxValue).coerceIn(0f, 1f)
    return if (offset.isFinite()) offset.roundToInt() else 0
}

@Composable
private fun TreeRow(row: OutlineRow, selected: Boolean, onAction: (TreeAction) -> Unit) {
    val background = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Row(
        Modifier
            .fillMaxWidth()
            .background(background)
            .clickable { onAction(TreeAction.Select(row.key)) }
            .padding(start = INDENT * row.depth + 4.dp, top = 2.dp, bottom = 2.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(INDENT).let { if (row.expandable) it.clickable { onAction(TreeAction.Toggle(row.key)) } else it },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                when {
                    !row.expandable -> ""
                    row.expanded -> "▾"
                    else -> "▸"
                },
            )
        }
        Text(
            sexSign(row.sex),
            color = sexColor(row.sex),
            modifier = Modifier.width(INDENT),
        )
        Text(
            when {
                row.isLeftOutGroup -> stringResource(Res.string.tree_left_out, row.text)
                row.individualId == null -> stringResource(Res.string.tree_spouses, row.text)
                row.adopted -> stringResource(Res.string.adopted, row.text)
                else -> row.text
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = if (row.individualId == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun sexSign(sex: String?): String = when (sex) {
    "M" -> "♂"
    "F" -> "♀"
    null -> ""
    else -> "·"
}

private fun sexColor(sex: String?): Color = when (sex) {
    "M" -> Color(0xFF3A6EA5)
    "F" -> Color(0xFFB0457A)
    else -> Color.Gray
}
