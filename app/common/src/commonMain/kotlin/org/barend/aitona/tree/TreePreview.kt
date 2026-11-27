package org.barend.aitona.tree

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

private fun row(key: String, depth: Int, id: Int?, text: String, sex: String?, expandable: Boolean, expanded: Boolean) =
    OutlineRow(key, depth, id, text, sex, adopted = false, expandable = expandable, expanded = expanded)

@Preview
@Composable
fun TreePreview() = MaterialTheme {
    TreeContent(
        uiState = TreeUiState(
            rows = listOf(
                row("d/1", 0, 1, "Veit Bach (–1619)", "M", expandable = true, expanded = true),
                row("d/1/2", 1, 2, "Johannes Hans Bach (1580–1626)", "M", expandable = true, expanded = true),
                row("d/1/2/3", 2, 3, "Johannes Bach (1604–1673)", "M", expandable = true, expanded = false),
                row("d/1/2/4", 2, 4, "Christoph Bach (1613–1661)", "M", expandable = true, expanded = false),
                row("s", 0, null, "2", null, expandable = true, expanded = false),
            ),
            selectedKey = "d/1/2",
            mode = TreeMode.Descendants,
            nodeText = NodeText.LIFETIME,
            isLoading = false,
            pedigreeOf = null,
        ),
        onAction = {},
        modifier = Modifier,
    )
}
