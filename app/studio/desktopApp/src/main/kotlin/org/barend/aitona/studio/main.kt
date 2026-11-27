package org.barend.aitona.studio

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import org.barend.aitona.foundation.MinimalArgumentParser
import java.util.Locale

// -language nl: the app in Dutch (de, fr, it; en), whatever the system's language
fun main(args: Array<String>) {
    MinimalArgumentParser(args.toList()).getString("language")?.let {
        Locale.setDefault(Locale.forLanguageTag(it))
    }
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Aitona Studio",
        ) {
            App()
        }
    }
}
