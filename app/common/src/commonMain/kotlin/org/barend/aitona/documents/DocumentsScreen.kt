package org.barend.aitona.documents

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.foundation.AppIcons
import org.barend.aitona.foundation.LanguageFlag
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.OpenRequestedUrls
import org.barend.aitona.foundation.PageColumn
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.documents_empty
import org.barend.aitona.resources.nav_documents
import org.jetbrains.compose.resources.stringResource
import org.barend.aitona.foundation.displayedDate

/** Newsletters and other documents, from R2: tap one to open it outside the app */
@Composable
fun DocumentsScreen(
    gateway: DocumentsGateway,
    messages: MessageStore,
    modifier: Modifier = Modifier,
    /** One view model per key, such as per user */
    key: String? = null,
    /** The Reload of the settings */
    refresh: RefreshSignal? = null,
    language: String = LocalLocale.current.language,
    viewModel: DocumentsViewModel = viewModel(key = key) { DocumentsViewModel(gateway, messages, language, refresh = refresh) },
) {
    val uiState by viewModel.documentsUiState.collectAsState()
    LaunchedEffect(viewModel, language) { viewModel.onAction(DocumentsAction.Language(language)) }
    OpenRequestedUrls(viewModel.urlRequests, messages)
    DocumentsContent(uiState, viewModel::onAction, modifier)
}

@Composable
fun DocumentsContent(uiState: DocumentsUiState, onAction: (DocumentsAction) -> Unit, modifier: Modifier = Modifier) {
    PageColumn(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.nav_documents),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            if (uiState.isLoading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        if (uiState.trail.isNotEmpty()) Trail(uiState.trail, onAction)
        uiState.trail.lastOrNull()?.description?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
        if (uiState.isLoaded && uiState.folders.isEmpty() && uiState.documents.isEmpty()) {
            Text(
                stringResource(Res.string.documents_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column {
            for ((index, folder) in uiState.folders.withIndex()) {
                if (index > 0) HorizontalDivider()
                FolderRow(folder, onOpen = { onAction(DocumentsAction.OpenFolder(folder.folder)) })
            }
            for ((index, document) in uiState.documents.withIndex()) {
                if (index > 0 || uiState.folders.isNotEmpty()) HorizontalDivider()
                val path = documentPath(uiState.path, document)
                DocumentRow(document, isOpening = uiState.opening == path, onOpen = { onAction(DocumentsAction.Open(document.file)) })
            }
        }
    }
}

/** The way back: the top and each folder on the way, the current one not as a button */
@Composable
private fun Trail(trail: List<DocumentFolder>, onAction: (DocumentsAction) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onAction(DocumentsAction.Back(0)) }) { Text(stringResource(Res.string.nav_documents)) }
        for ((index, folder) in trail.withIndex()) {
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (index == trail.lastIndex) {
                Text(folder.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 12.dp))
            } else {
                TextButton(onClick = { onAction(DocumentsAction.Back(index + 1)) }) { Text(folder.title) }
            }
        }
    }
}

@Composable
private fun FolderRow(folder: DocumentFolder, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(folder.title, style = MaterialTheme.typography.titleSmall)
            folder.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DocumentRow(document: DocumentEntry, isOpening: Boolean, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !isOpening, onClick = onOpen).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isOpening) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            val isImage = documentContentType(document.file).startsWith("image/")
            Icon(if (isImage) AppIcons.Image else AppIcons.Documents, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(document.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
                document.language?.takeIf { it.isNotBlank() }?.let { LanguageFlag(it) }
            }
            document.date?.let {
                Text(displayedDate(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            document.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
