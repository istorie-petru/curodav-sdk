/** What the tab pages share: the one row at the top, headings, covers in a row and the status of an entry. */
package org.curodav.plack

import org.curodav.design.CurodavSearchBar
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavBell
import org.curodav.sdk.MediaItem

/** The side margin of every page. */
val Side = 20.dp

/** The page's name with what can be done at the end, and the filters on their own line below, so none is cut off. */
@Composable
fun <T> TopRow(title: String, choices: List<Pair<T, String>>, chosen: T, choose: (T) -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Side, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 1)
            actions()
            org.curodav.design.CurodavHeaderEnd()
        }
        if (choices.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Side), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { (key, name) -> FilterChip(key == chosen, { choose(key) }, { Text(name) }, shape = CircleShape) }
        }
    }
}

/** The search field that takes the place of the top row while searching. */
@Composable
fun SearchRow(query: String, change: (String) -> Unit, hint: String, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = Side, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CurodavSearchBar(query, change, hint, Modifier.weight(1f), focus = focus)
        IconButton(close) { Icon(Icons.Filled.Close, "Close search") }
    }
}

@Composable
fun Heading(text: String, all: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = Side, end = 8.dp, top = 28.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (all != null) TextButton(onClick = all) { Text("All") }
    }
}

@Composable
fun CoverShelf(items: List<MediaItem>, model: MediaViewModel) {
    LazyRow(contentPadding = PaddingValues(horizontal = Side), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(items, key = { it.uid }) { Cover(it, Modifier.width(112.dp), subtitle = it.kind_name) { model.show(Screen.Item(it.uid)) } }
    }
}

/** The statuses an entry can have, in the order they are offered. */
val Statuses = listOf("current", "planned", "finished", "paused", "dropped")

/** The status as a pill that opens the others. */
@Composable
fun StatusPill(item: MediaItem, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Surface(onClick = { open = true }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Catalogue.statusName(item.status, item.verb), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.Filled.ArrowDropDown, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        DropdownMenu(open, { open = false }) {
            Statuses.forEach { status -> DropdownMenuItem({ Text(Catalogue.statusName(status, item.verb)) }, { open = false; choose(status) }) }
        }
    }
}
