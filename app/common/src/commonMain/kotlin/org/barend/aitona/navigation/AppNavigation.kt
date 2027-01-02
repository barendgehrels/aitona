package org.barend.aitona.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import org.barend.aitona.foundation.AppIcons
import org.barend.aitona.foundation.Hint
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.nav_charts
import org.barend.aitona.resources.nav_documents
import org.barend.aitona.resources.nav_info
import org.barend.aitona.resources.nav_settings
import org.barend.aitona.resources.nav_tree
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The parts of the app, in the order of the bar and the rail; the settings log in */
enum class Destination(val label: StringResource, val icon: ImageVector, val needsLogin: Boolean) {
    Tree(Res.string.nav_tree, AppIcons.Tree, needsLogin = true),
    Charts(Res.string.nav_charts, AppIcons.Chart, needsLogin = true),
    Documents(Res.string.nav_documents, AppIcons.Documents, needsLogin = true),
    Info(Res.string.nav_info, AppIcons.Info, needsLogin = false),
    Settings(Res.string.nav_settings, AppIcons.Settings, needsLogin = false),
}

/** Taller than wide: a phone held upright, or a narrow window */
@Composable
fun isPortraitWindow(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    return size.height > size.width
}

/** The bar at the bottom, in portrait: icons only, as the rail */
@Composable
private fun AppNavigationBar(active: Destination, destinations: List<Destination>, isEnabled: (Destination) -> Boolean, onSelect: (Destination) -> Unit) {
    // No insets: the scaffold around the app already keeps clear of the system bars
    NavigationBar(windowInsets = WindowInsets(0)) {
        for (destination in destinations) {
            val label = stringResource(destination.label)
            // A direct child of the bar's row, which gives each item its share of the width:
            // the hint goes around the icon, not around the item
            NavigationBarItem(
                selected = destination == active,
                enabled = isEnabled(destination),
                onClick = { onSelect(destination) },
                icon = {
                    Hint(label, TooltipAnchorPosition.Above) {
                        Icon(destination.icon, contentDescription = label)
                    }
                },
                label = null,
            )
        }
    }
}

/** The rail at the start, in landscape, where height is scarce: icons only, as the bar */
@Composable
private fun AppNavigationRail(active: Destination, destinations: List<Destination>, isEnabled: (Destination) -> Boolean, onSelect: (Destination) -> Unit) {
    NavigationRail(windowInsets = WindowInsets(0)) {
        // Centered by spacers: a column filling the rail would make the rail as wide as the screen
        Spacer(Modifier.weight(1f))
        for (destination in destinations) {
            val label = stringResource(destination.label)
            Hint(label, TooltipAnchorPosition.End) {
                NavigationRailItem(
                    selected = destination == active,
                    enabled = isEnabled(destination),
                    onClick = { onSelect(destination) },
                    icon = { Icon(destination.icon, contentDescription = label) },
                    label = null,
                )
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

/**
 * [content] with the navigation: a bar at the bottom in portrait, a rail at the start in
 * landscape (Material's NavigationSuiteScaffold looks at the width first, and so keeps a bar
 * on a phone in landscape, where height is what is scarce).
 */
@Composable
fun AppNavigation(
    active: Destination,
    onSelect: (Destination) -> Unit,
    modifier: Modifier = Modifier,
    /** The parts shown in the bar and the rail, in order: without a part, it is left out (HAS_DOCUMENTS) */
    destinations: List<Destination> = Destination.entries,
    isEnabled: (Destination) -> Boolean = { true },
    content: @Composable (Modifier) -> Unit,
) {
    if (isPortraitWindow()) {
        Column(modifier.fillMaxSize()) {
            content(Modifier.weight(1f))
            AppNavigationBar(active, destinations, isEnabled, onSelect)
        }
    } else {
        Row(modifier.fillMaxSize()) {
            AppNavigationRail(active, destinations, isEnabled, onSelect)
            VerticalDivider()
            content(Modifier.weight(1f))
        }
    }
}
