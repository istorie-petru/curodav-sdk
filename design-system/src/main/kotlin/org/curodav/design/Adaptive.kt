package org.curodav.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/*
 * The one frame on wide screens (tablets, unfolded phones, landscape from 840 dp): the bottom bar becomes a rail on the
 * left, and an item opens in a right panel beside the list instead of covering it, as on the web. Phones are unchanged.
 */

/** True from 840 dp wide, where the rail and the right panel are used. */
@Composable
fun curodavWide(): Boolean = LocalConfiguration.current.screenWidthDp >= 840

/** One place in an app's bar or rail: name, icon at rest and when chosen. */
class CurodavNavItem(val label: String, val icon: ImageVector, val selectedIcon: ImageVector = icon)

/** The rail the bottom bar becomes on a wide screen. */
@Composable
fun CurodavRail(items: List<CurodavNavItem>, selected: Int, onSelect: (Int) -> Unit) {
    NavigationRail(Modifier.fillMaxHeight()) {
        Spacer(Modifier.statusBarsPadding().height(CurodavSpacing.Lg))
        items.forEachIndexed { i, item ->
            NavigationRailItem(i == selected, { onSelect(i) }, { Icon(if (i == selected) item.selectedIcon else item.icon, null) }, label = { Text(item.label) })
        }
    }
}

/** On a wide screen, [rail] at the left of [content]; on a phone, the content alone (the app keeps its bottom bar). */
@Composable
fun CurodavRailFrame(wide: Boolean, rail: @Composable () -> Unit, content: @Composable () -> Unit) {
    if (!wide) { content(); return }
    Row(Modifier.fillMaxSize()) {
        rail()
        VerticalDivider()
        Box(Modifier.weight(1f).fillMaxHeight()) { content() }
    }
}

/** The right panel's width, as on the web (--panel-w 420px). */
val CurodavPanelWidth = 420.dp

/**
 * The list with an item open in the right panel. With no [detail] the list takes the whole width; on a phone the app
 * opens the item as a screen of its own instead and does not call this.
 */
@Composable
fun CurodavListDetail(detail: (@Composable () -> Unit)?, list: @Composable () -> Unit) {
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f).fillMaxHeight()) { list() }
        if (detail != null) {
            VerticalDivider()
            Column(Modifier.width(CurodavPanelWidth).fillMaxHeight()) { detail() }
        }
    }
}
