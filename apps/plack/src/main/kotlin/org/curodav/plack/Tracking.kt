/** Tracking: what is being read or watched and what waits, each with its status to change. No counting of pages or episodes. */
package org.curodav.plack

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavEmpty

@Composable
fun TrackingTab(state: MediaState, model: MediaViewModel) {
    var only by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    fun leave() { searching = false; query = "" }
    BackHandler(searching) { leave() }
    val headings = mapOf("current" to "Watching and reading", "planned" to "To watch or read", "finished" to "Finished", "paused" to "On hold", "dropped" to "Dropped")
    val lists = remember(state.items, only, query) {
        Statuses.filter { only.isEmpty() || it == only }
            .map { status -> status to Catalogue.withStatus(state.items, status).filter { Catalogue.matches(it, query) } }
            // Under All, what is done with stays short.
            .map { (status, list) -> status to if (only.isEmpty() && query.isBlank() && status == "finished") list.take(10) else list }
            .filter { it.second.isNotEmpty() }
    }
    Column(Modifier.fillMaxSize()) {
        if (searching) SearchRow(query, { query = it }, "Search what you track") { leave() }
        else TopRow("Tracking", listOf("" to "All", "current" to "In progress", "planned" to "Planned", "finished" to "Finished", "paused" to "On hold", "dropped" to "Dropped"), only, { only = it }) {
            IconButton({ searching = true }) { Icon(Icons.Filled.Search, "Search") }
            IconButton({ model.show(Screen.Add) }) { Icon(Icons.Filled.Add, "Add to the library") }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            if (lists.isEmpty()) item { CurodavEmpty(if (query.isNotBlank()) "Nothing matches" else "Nothing here yet. Add something with the plus above.", Modifier.fillMaxWidth()) }
            lists.forEach { (status, list) ->
                if (only.isEmpty()) item(key = "h$status") { Heading(headings.getValue(status)) }
                items(list, key = { it.uid }) { item ->
                    Row(Modifier.fillMaxWidth().clickable { model.show(Screen.Item(item.uid)) }.padding(horizontal = Side, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Cover(item, Modifier.width(52.dp), subtitle = "", caption = false) { model.show(Screen.Item(item.uid)) }
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOf(item.kind_name, item.year).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(item) { model.setStatus(item.uid, it) }
                    }
                }
            }
        }
    }
}
