package org.barend.aitona.foundation

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.flag_de
import org.barend.aitona.resources.flag_fr
import org.barend.aitona.resources.flag_gb
import org.barend.aitona.resources.flag_it
import org.barend.aitona.resources.flag_nl
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

// A flag stands for a language (of a document, of a user's emails): the country it is mostly
// from. A language without a flag here is shown by its code ("ES"). The flags (drawable/flag_*.xml)
// are those of flag-icons (https://github.com/lipis/flag-icons, MIT, (c) Panayiotis Lipiridis),
// as vector drawables.

/** The flag of [language] ("nl"), or null when there is none */
fun languageFlag(language: String): DrawableResource? = when (language.lowercase()) {
    "en" -> Res.drawable.flag_gb
    "nl" -> Res.drawable.flag_nl
    "de" -> Res.drawable.flag_de
    "fr" -> Res.drawable.flag_fr
    "it" -> Res.drawable.flag_it
    else -> null
}

/** The flag of [language], small, next to a text; its code when there is no flag */
@Composable
fun LanguageFlag(language: String, modifier: Modifier = Modifier) {
    val flag = languageFlag(language)
    if (flag != null) {
        Image(painterResource(flag), contentDescription = language, modifier = modifier.size(width = 20.dp, height = 15.dp))
    } else {
        Text(language.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
    }
}
