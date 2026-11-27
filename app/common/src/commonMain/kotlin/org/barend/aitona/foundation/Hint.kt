package org.barend.aitona.foundation

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable

/**
 * The name of an icon-only button as a hint: on hovering with a mouse, on a long press on a
 * touch screen. Without a label in sight, the icon alone does not say what it does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Hint(label: String, position: TooltipAnchorPosition = TooltipAnchorPosition.Above, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(position),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}
