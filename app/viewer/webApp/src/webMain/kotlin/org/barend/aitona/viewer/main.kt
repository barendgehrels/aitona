package org.barend.aitona.viewer

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import org.barend.aitona.foundation.Configuration
import web.dom.document

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    document.title = Configuration.pageTitle("Viewer")
    ComposeViewport {
        App()
    }
}
