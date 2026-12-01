/** Adding something new: lists to browse and a search over the server's lookup sources; a tap on a cover picks its status. */
package org.curodav.plack

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavLoading
import org.curodav.sdk.ApiException
import org.curodav.sdk.Browse
import org.curodav.sdk.Found
import org.curodav.sdk.FoundList
import org.curodav.sdk.FoundResults
import org.curodav.sdk.addFound
import org.curodav.sdk.browse
import org.curodav.sdk.findNew
import org.curodav.sdk.foundCoverUrl

private val Kinds = listOf("anime" to "Anime", "manga" to "Manga", "book" to "Books", "tv" to "Series", "film" to "Films")

private fun trouble(e: Exception): String = when {
    e is ApiException && e.status == 404 -> "The server needs updating to 5.1.6 for this."
    e is ApiException && e.status == 403 -> "This phone may not change the library: pair it again."
    e is java.io.IOException -> "This needs a connection to the server."
    else -> "The server could not do that."
}

private fun verbOf(kind: String) = if (kind in setOf("anime", "tv", "film")) "watch" else "read"

@Composable
fun AddScreen(model: MediaViewModel) {
    var kind by rememberSaveable { mutableStateOf("anime") }
    var query by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf("") }
    var year by rememberSaveable { mutableIntStateOf(0) }
    var opened by rememberSaveable { mutableStateOf("") }
    var browsed by remember { mutableStateOf<Browse?>(null) }
    var results by remember { mutableStateOf<FoundResults?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var chosen by remember { mutableStateOf<Found?>(null) }
    var filtering by remember { mutableStateOf(false) }
    // Uids of what was added while the page is open, by source and id.
    var added by remember { mutableStateOf(mapOf<String, String>()) }
    val client = model.server
    val narrows = kind == "anime" || kind == "manga"
    LaunchedEffect(kind, genre, year) {
        browsed = null; problem = null; opened = ""
        try { browsed = client?.browse(kind, genre, year) } catch (e: Exception) { if (e is CancellationException) throw e; problem = trouble(e) }
    }
    LaunchedEffect(kind, query) {
        results = null
        if (query.isBlank()) return@LaunchedEffect
        // Waits for the typing to pause.
        delay(600)
        try { results = client?.findNew(kind, query.trim()) } catch (e: Exception) { if (e is CancellationException) throw e; problem = trouble(e) }
    }
    BackHandler(opened.isNotEmpty() || query.isNotEmpty()) { if (query.isNotEmpty()) query = "" else opened = "" }
    fun held(item: Found) = added[item.provider + item.id] ?: item.in_library

    Scaffold { pad ->
        Column(Modifier.padding(bottom = pad.calculateBottomPadding()).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 8.dp, end = Side, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ model.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                TextField(query, { query = it }, Modifier.weight(1f).padding(start = 4.dp), singleLine = true, placeholder = { Text("Search ${Kinds.first { it.first == kind }.second.lowercase()}") },
                    shape = CircleShape, leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
                    colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
            }
            Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = Side, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kinds.forEach { (key, name) -> FilterChip(kind == key, { kind = key; genre = ""; year = 0; query = "" }, { Text(name) }, shape = CircleShape) }
                }
                if (narrows) IconButton({ filtering = true }) { Icon(Icons.Filled.FilterList, "Genre and year", tint = if (genre.isNotEmpty() || year > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }
            }
            val searching = query.isNotBlank()
            val note = problem ?: if (searching) results?.note?.ifBlank { null } else browsed?.note?.ifBlank { null }
            val list: FoundList? = browsed?.sections?.firstOrNull { it.key == opened }
            LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Side, end = Side, bottom = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                val wide: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
                if (note != null) item(span = wide) { CurodavEmpty(note, Modifier.fillMaxWidth()) }
                when {
                    searching -> {
                        val found = results
                        if (found == null && problem == null) item(span = wide) { CurodavLoading(Modifier.fillMaxWidth().padding(48.dp)) }
                        if (found != null && found.items.isEmpty() && found.note.isBlank()) item(span = wide) { CurodavEmpty("Nothing found", Modifier.fillMaxWidth()) }
                        items(found?.items.orEmpty()) { FoundTile(it, held(it).isNotEmpty(), model) { chosen = it } }
                    }
                    browsed == null && problem == null -> item(span = wide) { CurodavLoading(Modifier.fillMaxWidth().padding(48.dp)) }
                    list != null -> {
                        item(span = wide) { Title(list.title, "Less") { opened = "" } }
                        items(list.items) { FoundTile(it, held(it).isNotEmpty(), model) { chosen = it } }
                    }
                    else -> browsed?.sections?.forEach { section ->
                        item(span = wide) { Title(section.title, if (section.items.size > 6) "All" else null) { opened = section.key } }
                        items(section.items.take(6)) { FoundTile(it, held(it).isNotEmpty(), model) { chosen = it } }
                    }
                }
            }
        }
    }
    chosen?.let { item ->
        AddSheet(item, held(item), model, { chosen = null }) { uid -> added = added + (item.provider + item.id to uid) }
    }
    if (filtering) ReaderSheet("Genre and year", { filtering = false }) {
        Choices("Genre", listOf("" to "Any") + browsed?.genres.orEmpty().ifEmpty { listOf(genre).filter { it.isNotEmpty() } }.map { it to it }, genre) { genre = it }
        val now = LocalDate.now().year
        Choices("Year", listOf(0 to "Any") + (now downTo now - 12).map { it to "$it" }, year) { year = it }
    }
}

@Composable
private fun Title(text: String, action: String?, act: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (action != null) Text(action, Modifier.clickable(onClick = act).padding(8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Picture(item: Found, model: MediaViewModel, modifier: Modifier) {
    val covers = LocalCovers.current
    Box(modifier.aspectRatio(2f / 3f).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Text(item.title.take(1), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val client = model.server
        if (item.cover_url.isNotEmpty() && covers != null && client != null) AsyncImage(client.foundCoverUrl(item), null, covers.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun FoundTile(item: Found, held: Boolean, model: MediaViewModel, open: () -> Unit) {
    Column(Modifier.clickable(onClick = open)) {
        Box {
            Picture(item, model, Modifier.fillMaxWidth())
            if (held) Icon(Icons.Filled.Check, "In your library", Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(4.dp),
                tint = MaterialTheme.colorScheme.onPrimary)
        }
        Text(item.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddSheet(item: Found, held: String, model: MediaViewModel, close: () -> Unit, added: (String) -> Unit) {
    var status by remember { mutableStateOf("planned") }
    var stars by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    ReaderSheet("", close) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Picture(item, model, Modifier.width(96.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(listOf(item.authors.joinToString(", ") { it.name }, item.year, item.publisher).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (item.genres.isNotEmpty()) Text(item.genres.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (item.summary.isNotBlank()) Text(item.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 6, overflow = TextOverflow.Ellipsis)
            if (held.isNotEmpty()) CurodavButton("Open in your library", { close(); model.show(Screen.Item(held)) }, Modifier.fillMaxWidth())
            else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Statuses.forEach { s -> FilterChip(status == s, { status = s }, { Text(Catalogue.statusName(s, verbOf(item.type))) }, shape = CircleShape) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rating", Modifier.weight(1f))
                    (1..5).forEach { n -> IconButton({ stars = if (stars == n) 0 else n }, Modifier.size(40.dp)) {
                        Icon(if (n <= stars) Icons.Filled.Star else Icons.Outlined.StarOutline, "$n of 5 stars", tint = MaterialTheme.colorScheme.primary)
                    } }
                }
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                CurodavButton(if (busy) "Adding" else "Add to library", {
                    val client = model.server ?: return@CurodavButton
                    busy = true; problem = null
                    scope.launch {
                        try {
                            val uid = client.addFound(item, status, stars)
                            added(uid); model.say("Added ${item.title}"); model.refresh(); close()
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            problem = trouble(e)
                        } finally { busy = false }
                    }
                }, Modifier.fillMaxWidth(), enabled = !busy)
            }
        }
    }
}
