package org.barend.aitona.person

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.barend.aitona.foundation.AppIcons
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_delete
import org.jetbrains.compose.resources.stringResource

/** The one Delete button of the editors and the person header: rounded, with a trash icon, in the error color */
@Composable
internal fun DeleteButton(onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) {
        Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(Res.string.button_delete), Modifier.padding(start = 4.dp))
    }
}
