package org.barend.aitona.info

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.PageColumn
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.aitona_icon
import org.barend.aitona.resources.info_empty
import org.barend.aitona.resources.info_how_ages
import org.barend.aitona.resources.info_how_dates
import org.barend.aitona.resources.info_how_gedcom
import org.barend.aitona.resources.info_how_media
import org.barend.aitona.resources.info_how_name
import org.barend.aitona.resources.info_how_names
import org.barend.aitona.resources.info_how_text
import org.barend.aitona.resources.info_how_viewer
import org.barend.aitona.resources.info_how_title
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The family's information (from R2, in the app's language), and how the app works */
@Composable
fun InfoScreen(
    gateway: InfoGateway,
    messages: MessageStore,
    modifier: Modifier = Modifier,
    /** One view model per key, such as per user */
    key: String? = null,
    /** The Reload of the settings */
    refresh: RefreshSignal? = null,
    language: String = LocalLocale.current.language,
    viewModel: InfoViewModel = viewModel(key = key) { InfoViewModel(gateway, messages, language, refresh = refresh) },
) {
    val uiState by viewModel.infoUiState.collectAsState()
    LaunchedEffect(viewModel, language) { viewModel.onLanguage(language) }
    InfoContent(uiState, modifier)
}

@Composable
fun InfoContent(uiState: InfoUiState, modifier: Modifier = Modifier) {
    PageColumn(modifier) {

        if (uiState.isLoading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        if (uiState.isLoaded && uiState.blocks.isEmpty()) {
            Text(
                stringResource(Res.string.info_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for (block in uiState.blocks) {
            when (block) {
                is InfoBlock.Title -> Text(block.text, style = MaterialTheme.typography.titleLarge)
                is InfoBlock.Subtitle -> Text(block.text, style = MaterialTheme.typography.titleMedium)
                is InfoBlock.Paragraph -> Text(block.text, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Spacer(modifier = Modifier.size(8.dp))
        Image(painterResource(Res.drawable.aitona_icon), contentDescription = null,
            modifier = Modifier.size(200.dp))
        Spacer(modifier = Modifier.size(8.dp))

        Text(stringResource(Res.string.info_how_title), style = MaterialTheme.typography.titleLarge)
        for (paragraph in listOf(
            Res.string.info_how_name,
            Res.string.info_how_text,
            Res.string.info_how_gedcom,
            Res.string.info_how_dates,
            Res.string.info_how_ages,
            Res.string.info_how_names,
            Res.string.info_how_media,
            Res.string.info_how_viewer,
        )) {
            Text(stringResource(paragraph), style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(modifier = Modifier.size(8.dp))
        Text("© Barend Gehrels, 2002 (Delphi) & 2026 (Kotlin)", style = MaterialTheme.typography.titleMedium)
    }
}
