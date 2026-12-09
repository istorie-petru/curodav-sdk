package org.curodav.sound.music

import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavChoices
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.WindowInsets

import org.curodav.sdk.pictureUrl
import org.curodav.sdk.ArtCollection
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavCover
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTabTopBar
import org.curodav.design.CurodavTopBar
import org.curodav.design.curodavPress
import org.curodav.sound.LocalCovers
import org.curodav.sdk.Playlist
import org.curodav.sdk.Rules
import org.curodav.sdk.Track
import org.curodav.sdk.playlistPictureUrl
import org.curodav.sdk.trackCoverUrl

/** One song in a list, with what can be done with it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun SongRow(track: Track, model: MusicViewModel, current: Boolean, onPlay: () -> Unit, number: String? = null, extra: List<Pair<String, () -> Unit>> = emptyList(),
            onHold: (() -> Unit)? = null) {
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val open = LocalOpen.current
    val state by model.state.collectAsState()
    val onPhone = remember(track.path, state.files, state.offline) { model.store.file(track).exists() }
    val away = state.offline && !onPhone
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = onHold, onClick = { if (away) model.player.refused() else onPlay() }).alpha(if (away) 0.4f else 1f).padding(start = Side, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        if (number != null) Text(number, Modifier.width(CurodavSpacing.Xl), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else Art(track, Modifier.size(48.dp), 120)
        Column(Modifier.weight(1f)) {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text("${track.artist.ifBlank { "Unknown artist" }} · ${Music.clock((track.duration * 1000).toLong())}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (state.offline && onPhone) Icon(Icons.Filled.DownloadDone, "On this phone", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More for ${track.title}") }
            DropdownMenu(menu, { menu = false }) {
                val kept = model.store.file(track).exists()
                (listOf<Pair<String, () -> Unit>>("Play next" to { model.player.playNext(listOf(track.path)) }, "Add to queue" to { model.player.addToQueue(listOf(track.path)) },
                    "Add to playlist" to { adding = true }, "Go to album" to { open(Music.albums(listOf(track)).single().key) }, "Go to artist" to { open("artist:${Music.owner(track)}") },
                    (if (track.favourite) "Remove from favourites" else "Add to favourites") to { model.favourite(track.path) },
                    if (kept) "Remove from this device" to { model.removeDownloads(listOf(track)) } else "Keep on this device" to { model.download(listOf(track)) }) + extra)
                    .forEach { (name, run) -> DropdownMenuItem({ Text(name) }, { menu = false; run() }) }
            }
        }
    }
    if (adding) AddToPlaylist(model, listOf(track.path)) { adding = false }
}

/** The playlists as covers with their names under them, three to a row; the first makes a new one. */
@UnstableApi
@Composable
fun AddToPlaylist(model: MusicViewModel, paths: List<String>, onDismiss: () -> Unit) {
    var naming by remember { mutableStateOf(false) }
    val state by model.state.collectAsState()
    val covers = LocalCovers.current
    val playlists = state.playlists.items.filter { it.rules == null }
    val byPath = remember(state.tracks) { state.tracks.associateBy { it.path } }
    if (naming) NameDialog("New playlist", "", onDismiss) { model.create(it, paths); onDismiss() }
    else CurodavSheet("Add to playlist", onDismiss) {
        (listOf<Playlist?>(null) + playlists).chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = CurodavSpacing.Md), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                row.forEach { p ->
                    Column(Modifier.weight(1f).curodavPress { if (p == null) naming = true else { model.addTo(p, paths); onDismiss() } }) {
                        if (p == null) Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center) { Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.primary) }
                        else Art(p.tracks.firstNotNullOfOrNull { path -> byPath[path]?.takeIf { it.has_cover } }, Modifier.fillMaxWidth(), 300,
                            picture = p.picture.takeIf { it.isNotEmpty() }?.let { covers?.client?.playlistPictureUrl(p) })
                        Text(p?.name ?: "New playlist", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun RulesSheet(title: String, name: String, rules: Rules, onDismiss: () -> Unit, onSave: (String, Rules) -> Unit) {
    var called by remember { mutableStateOf(name) }
    var artist by remember { mutableStateOf(rules.artist.orEmpty()) }
    var genre by remember { mutableStateOf(rules.genre.orEmpty()) }
    var from by remember { mutableStateOf(rules.year_from?.toString().orEmpty()) }
    var to by remember { mutableStateOf(rules.year_to?.toString().orEmpty()) }
    var favourite by remember { mutableStateOf(rules.favourite == true) }
    var plays by remember { mutableStateOf(rules.min_plays?.toString().orEmpty()) }
    var days by remember { mutableStateOf(rules.added_days?.toString().orEmpty()) }
    var order by remember { mutableStateOf(rules.order ?: "recently_added") }
    CurodavSheet(title, onDismiss) {
        listOf<Triple<String, String, (String) -> Unit>>(Triple("Name", called) { called = it }, Triple("Artist contains", artist) { artist = it }, Triple("Genre contains", genre) { genre = it },
            Triple("From year", from) { from = it.filter(Char::isDigit) }, Triple("To year", to) { to = it.filter(Char::isDigit) }, Triple("Played at least (times)", plays) { plays = it.filter(Char::isDigit) },
            Triple("Added in the last (days)", days) { days = it.filter(Char::isDigit) }).forEach { (label, value, set) ->
            OutlinedTextField(value, set, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        CurodavSwitchRow("Favourites only", favourite, { favourite = it })
        CurodavChoices("Order", listOf("recently_added" to "Newest", "most_played" to "Most played", "title" to "Title", "year" to "Year", "random" to "Shuffled daily"), order) { order = it }
        CurodavButton("Save", {
            onSave(called.trim(), Rules(artist.trim().ifEmpty { null }, genre.trim().ifEmpty { null }, from.toIntOrNull(), to.toIntOrNull(), favourite.takeIf { it },
                plays.toIntOrNull(), days.toIntOrNull(), order))
        }, Modifier.fillMaxWidth(), enabled = called.isNotBlank())
    }
}
