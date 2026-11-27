package org.barend.aitona.info

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.barend.aitona.foundation.PageColumn
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.info_background_text
import org.barend.aitona.resources.info_background_title
import org.barend.aitona.resources.info_how_text
import org.barend.aitona.resources.info_how_title
import org.barend.aitona.resources.nav_info
import org.jetbrains.compose.resources.stringResource

/** How the app works, and the background of the family tree; to be filled out */
@Composable
fun InfoScreen(modifier: Modifier = Modifier) {
    PageColumn(modifier) {
        Text(stringResource(Res.string.nav_info), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(Res.string.info_how_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(Res.string.info_how_text), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(Res.string.info_background_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(Res.string.info_background_text), style = MaterialTheme.typography.bodyMedium)
    }
}
