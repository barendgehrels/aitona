package org.barend.aitona.charts

import org.barend.aitona.person.USE_ANCESTORS
import org.barend.aitona.person.USE_FAMILY
import org.barend.aitona.person.USE_FAN
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import org.barend.aitona.person.displayName
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.charts_collapse
import org.barend.aitona.resources.charts_fan
import org.barend.aitona.resources.charts_family
import org.barend.aitona.resources.charts_family_hint
import org.barend.aitona.resources.charts_family_title
import org.barend.aitona.resources.charts_generations
import org.barend.aitona.resources.charts_fan_hint
import org.barend.aitona.resources.charts_fan_title
import org.barend.aitona.resources.charts_pedigree
import org.barend.aitona.resources.charts_pedigree_hint
import org.barend.aitona.resources.charts_pedigree_legend
import org.barend.aitona.resources.charts_pedigree_title
import org.barend.aitona.resources.charts_legend
import org.barend.aitona.resources.charts_no_one
import org.barend.aitona.resources.charts_zoom_fit
import org.barend.aitona.tree.Genealogy
import org.barend.aitona.tree.TreeAction
import org.barend.aitona.tree.TreePortrait
import org.barend.aitona.tree.TreeViewModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The charts, as tabs; the names are stored (StorageEntries.CHART): rename with care */
enum class ChartTab(val label: StringResource) { Fan(Res.string.charts_fan), Pedigree(Res.string.charts_pedigree), Family(Res.string.charts_family) }

/**
 * The charts of the individual selected in the tree, in tabs: the fan of their descendants, the
 * fan of their ancestors, and the family chart of their descendants with partners and portraits. The tree's view model is shared, so a tap in a chart selects
 * someone in the tree too.
 */
@Composable
fun ChartsScreen(viewModel: TreeViewModel, modifier: Modifier = Modifier) {
    val uiState by viewModel.treeUiState.collectAsState()
    val genealogy = uiState.genealogy
    val rootId = uiState.selectedRow?.individualId ?: genealogy?.roots?.firstOrNull()
    val tab = uiState.chart
    Column(modifier.fillMaxSize()) {
        SecondaryTabRow(selectedTabIndex = tab.ordinal) {
            for (each in ChartTab.entries) {
                Tab(selected = each == tab, onClick = { viewModel.onAction(TreeAction.ShowChart(each)) }, text = { Text(stringResource(each.label)) })
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val onSelect: (Int) -> Unit = { viewModel.onAction(TreeAction.Reveal(it)) }
            when {
                genealogy == null -> if (uiState.isLoading) CircularProgressIndicator() else Text(stringResource(Res.string.charts_no_one))
                rootId == null -> Text(stringResource(Res.string.charts_no_one), Modifier.padding(24.dp))
                tab == ChartTab.Fan -> FanTab(genealogy, rootId, onSelect)
                tab == ChartTab.Pedigree -> PedigreeTab(genealogy, rootId, onSelect)
                else -> FamilyTab(genealogy, rootId, uiState.portraits, { viewModel.onAction(TreeAction.LoadPortrait(it)) }, onSelect)
            }
        }
    }
}

@Composable
private fun FanTab(genealogy: Genealogy, rootId: Int, onSelect: (Int) -> Unit) {
    val width = rememberTextWidth()
    val layout = remember(genealogy, rootId, width) { fanLayout(genealogy.shownIn(USE_FAN, rootId), rootId, width) } ?: return
    ZoomableChart(
        title = stringResource(Res.string.charts_fan_title, nameOf(genealogy, rootId)),
        hint = stringResource(Res.string.charts_legend) + " · " + stringResource(Res.string.charts_fan_hint),
        rootId = rootId,
    ) { zoom, pan, onTransform, modifier ->
        FanChart(
            layout, zoom, pan, onTransform,
            onTap = { id ->
                // The middle: up to a parent, so one can walk up the tree
                val target = id ?: genealogy.parents(rootId).firstOrNull()
                if (target != null) onSelect(target)
            },
            modifier = modifier,
        )
    }
}

@Composable
private fun PedigreeTab(genealogy: Genealogy, rootId: Int, onSelect: (Int) -> Unit) {
    val width = rememberTextWidth()
    val layout = remember(genealogy, rootId, width) { pedigreeChartLayout(genealogy.shownIn(USE_ANCESTORS, rootId), rootId, width) } ?: return
    val notes = layout.notes.map { note ->
        stringResource(Res.string.charts_collapse, note.mark, note.names.joinToString(", "), note.count)
    }
    ZoomableChart(
        title = stringResource(Res.string.charts_pedigree_title, nameOf(genealogy, rootId)),
        hint = stringResource(Res.string.charts_pedigree_legend) + " · " + stringResource(Res.string.charts_pedigree_hint),
        notes = notes,
        rootId = rootId,
    ) { zoom, pan, onTransform, modifier ->
        PedigreeChart(
            layout, zoom, pan, onTransform,
            onTap = { id ->
                // The middle: down to a child, so one can walk down the tree
                val target = id ?: genealogy.children(rootId).firstOrNull()?.id
                if (target != null) onSelect(target)
            },
            modifier = modifier,
        )
    }
}

@Composable
private fun FamilyTab(
    genealogy: Genealogy,
    rootId: Int,
    portraits: Map<TreePortrait, ImageBitmap>,
    onLoadPortrait: (TreePortrait) -> Unit,
    onSelect: (Int) -> Unit,
) {
    val width = rememberTextWidth()
    var generations by rememberSaveable { mutableIntStateOf(FAMILY_GENERATIONS) }
    val layout = remember(genealogy, rootId, width, generations) { familyLayout(genealogy.shownIn(USE_FAMILY, rootId), rootId, width, generations) } ?: return
    ZoomableChart(
        title = stringResource(Res.string.charts_family_title, nameOf(genealogy, rootId)),
        hint = stringResource(Res.string.charts_legend),
        // Omitted redundant hint (for now): + " · " + stringResource(Res.string.charts_family_hint),
        rootId = rootId,
        maxZoom = FAMILY_MAX_ZOOM,
        extra = { GenerationsChoice(generations) { generations = it } },
    ) { zoom, pan, onTransform, modifier ->
        FamilyChart(
            layout, portraits, onLoadPortrait, zoom, pan, onTransform,
            onTap = { id ->
                // The top: up to a parent, so one can walk up the tree
                val target = if (id == rootId) genealogy.parents(rootId).firstOrNull() else id
                if (target != null) onSelect(target)
            },
            modifier = modifier,
        )
    }
}

/** A large family chart fits the room at zoom 1, so it needs more zoom to read */
private const val FAMILY_MAX_ZOOM = 40f

/** "5 generations ▾", with the choice */
@Composable
private fun GenerationsChoice(generations: Int, onChoose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text(stringResource(Res.string.charts_generations, generations) + " ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (n in FAMILY_GENERATION_CHOICE) {
                DropdownMenuItem(text = { Text(stringResource(Res.string.charts_generations, n)) }, onClick = {
                    open = false
                    onChoose(n)
                })
            }
        }
    }
}

private fun nameOf(genealogy: Genealogy, id: Int) = genealogy[id]?.name?.takeIf { it.isNotBlank() }?.let(::displayName) ?: "?"

/** A chart with a title, a hint, notes, and zoom buttons; zoom and pan start over for every [rootId] */
@Composable
private fun ZoomableChart(
    title: String,
    hint: String,
    rootId: Int,
    notes: List<String> = emptyList(),
    maxZoom: Float = 8f,
    extra: @Composable () -> Unit = {},
    chart: @Composable (zoom: Float, pan: Offset, onTransform: (Float, Offset) -> Unit, modifier: Modifier) -> Unit,
) {
    var zoom by remember(rootId) { mutableFloatStateOf(1f) }
    var pan by remember(rootId) { mutableStateOf(Offset.Zero) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (note in notes) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            extra()
            TextButton(onClick = { zoom = (zoom / 1.25f).coerceAtLeast(0.5f) }) { Text("−") }
            TextButton(onClick = { zoom = (zoom * 1.25f).coerceAtMost(maxZoom) }) { Text("+") }
            TextButton(onClick = {
                zoom = 1f
                pan = Offset.Zero
            }) { Text(stringResource(Res.string.charts_zoom_fit)) }
        }
        chart(
            zoom, pan,
            { zoomChange, panChange ->
                zoom = (zoom * zoomChange).coerceIn(0.5f, maxZoom)
                pan += panChange
            },
            Modifier.fillMaxWidth().weight(1f),
        )
    }
}
