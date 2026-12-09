/** A playlist: its picture across the top, shuffle, play and similar, and the songs, which a long press selects. */
package org.curodav.sound.music

import org.curodav.design.CurodavSheet
import org.curodav.sdk.trackCoverUrl
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.foundation.lazy.rememberLazyListState
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import kotlin.math.roundToInt
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.sdk.Playlist
import org.curodav.sdk.Track
import org.curodav.sdk.playlistPictureUrl
import org.curodav.sound.LocalCovers

private val SongHeight = 68.dp

@UnstableApi
@Composable
fun PlaylistScreen(uid: String, state: MusicState, model: MusicViewModel, current: String?, back: () -> Unit) {
    val playlist: Playlist? = state.playlists.items.firstOrNull { it.uid == uid }
    if (playlist == null) {
        Column(Modifier.fillMaxSize()) { PageTitle("Playlist", back); CurodavEmpty("This playlist is gone", Modifier.fillMaxSize()) }
        return
    }
    val tracks = remember(state.tracks, playlist.tracks) { Music.named(state.tracks, playlist.tracks) }
    val byHand = playlist.rules == null
    // The paths picked; empty while not selecting.
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf<List<String>?>(null) }
    val chosen = tracks.map { it.path }.filter { it in picked }
    val selecting = chosen.isNotEmpty()
    BackHandler(selecting) { picked = emptyList() }
    var from by remember { mutableIntStateOf(-1) }
    var moved by remember { mutableFloatStateOf(0f) }
    val height = with(LocalDensity.current) { SongHeight.toPx() }
    val now by rememberUpdatedState(playlist.tracks)
    val shown by rememberUpdatedState(tracks)

    Column(Modifier.fillMaxSize()) {
        if (selecting) Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ picked = emptyList() }) { Icon(Icons.Filled.Close, "Stop selecting") }
            Text("${chosen.size} selected", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton({ picked = tracks.map { it.path } }) { Text("Select all") }
        }
        val list = rememberLazyListState()
        // White status icons while the picture is under them, the theme's own once it has scrolled away.
        val onPicture by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 600 } }
        LightStatusIcons(!selecting && onPicture)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 32.dp)) {
            if (!selecting) item(key = "top") {
                Column {
                    Hero(playlist, tracks, back, byHand, { editing = true }, { model.player.addToQueue(tracks.map { it.path }) }, { deleting = true })
                    Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        val kept = remember(state.files, tracks) { tracks.isNotEmpty() && tracks.all { model.store.file(it).exists() } }
                        if (kept) Control(Icons.Filled.DownloadDone, "On phone", true) { model.removeDownloads(tracks) }
                        else Control(Icons.Filled.Download, "Download", tracks.isNotEmpty()) { model.download(tracks) }
                        Control(Icons.Filled.Shuffle, "Shuffle", tracks.isNotEmpty()) { model.player.play(tracks.map { it.path }, shuffle = true) }
                        FilledIconButton({ model.player.play(tracks.map { it.path }) }, Modifier.size(64.dp), enabled = tracks.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, "Play", Modifier.size(32.dp)) }
                        Control(Icons.Filled.Waves, "Similar", tracks.isNotEmpty()) { model.player.play(Picks.similar(tracks).map { it.path }) }
                    }
                    if (tracks.size < playlist.tracks.size) Text("${playlist.tracks.size - tracks.size} songs are missing from the music folder", Modifier.padding(Side), style = MaterialTheme.typography.bodySmall)
                    if (playlist.tracks.isEmpty()) CurodavEmpty(if (!byHand) "No song fits the rules" else "Add songs from the Library: the menu beside a song", Modifier.fillMaxWidth())
                }
            }
            itemsIndexed(tracks, key = { i, t -> "$i${t.path}" }) { i, t ->
                val to = if (from < 0) -1 else (from + (moved / height).roundToInt()).coerceIn(0, tracks.lastIndex)
                val shift = when { from < 0 -> 0f; i == from -> moved; i in (from + 1)..to -> -height; i in to until from -> height; else -> 0f }
                val on = t.path in picked
                fun toggle() { picked = if (on) picked - t.path else picked + t.path }
                if (selecting) Surface(onClick = { toggle() }, modifier = Modifier.zIndex(if (i == from) 1f else 0f).offset { IntOffset(0, shift.roundToInt()) }.height(SongHeight),
                    color = if (on || i == from) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background) {
                    Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Checkbox(on, { toggle() })
                        Art(t, Modifier.size(48.dp), 120, MaterialTheme.shapes.small)
                        Column(Modifier.weight(1f)) {
                            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist.ifBlank { "Unknown artist" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (byHand) Icon(Icons.Filled.DragHandle, "Drag to move ${t.title}", Modifier.size(48.dp).pointerInput(t.path, i) {
                            detectDragGestures(
                                onDragStart = { from = i; moved = 0f },
                                onDragEnd = {
                                    val target = (i + (moved / height).roundToInt()).coerceIn(0, shown.lastIndex)
                                    if (target != i) {
                                        // Moved among the paths, so songs missing from the folder keep their place.
                                        val all = now.toMutableList()
                                        val a = all.indexOf(shown[i].path); val b = all.indexOf(shown[target].path)
                                        if (a >= 0 && b >= 0) { all.add(b, all.removeAt(a)); model.change(uid, tracks = all) }
                                    }
                                    from = -1; moved = 0f
                                },
                                onDragCancel = { from = -1; moved = 0f },
                            ) { change, drag -> change.consume(); moved += drag.y }
                        }.padding(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else SongRow(t, model, t.path == current, { model.player.play(tracks.map { it.path }, i) },
                    extra = if (byHand) listOf("Remove from this playlist" to { model.change(uid, tracks = playlist.tracks - t.path) }) else emptyList(),
                    onHold = { picked = listOf(t.path) })
            }
        }
        if (selecting) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Control(Icons.Filled.QueuePlayNext, "Play next", true) { model.player.playNext(chosen); picked = emptyList() }
                Control(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to", true) { adding = chosen }
                if (byHand) Control(Icons.Filled.Delete, "Remove", true) { model.change(uid, tracks = playlist.tracks.filter { it !in chosen }); picked = emptyList() }
            }
        }
    }
    adding?.let { paths -> AddToPlaylist(model, paths) { adding = null; picked = emptyList() } }
    if (editing) EditPlaylist(playlist, tracks, model) { editing = false }
    if (deleting) CurodavConfirmDialog("Delete “${playlist.name}”?", "The songs stay in your library.", "Delete", danger = true,
        onConfirm = { deleting = false; model.delete(playlist); back() }, onDismiss = { deleting = false })
}

@Composable
private fun LightStatusIcons(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        val bars = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        val was = bars?.isAppearanceLightStatusBars
        if (on) bars?.isAppearanceLightStatusBars = false
        onDispose { if (on && was != null) bars.isAppearanceLightStatusBars = was }
    }
}

@Composable
private fun Control(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
        IconButton(onClick, enabled = enabled) { Icon(icon, label, tint = MaterialTheme.colorScheme.primary) }
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Picture(playlist: Playlist, tracks: List<Track>, modifier: Modifier) {
    val covers = LocalCovers.current
    val cover = tracks.firstOrNull { it.has_cover }
    val url = covers?.let { c -> if (playlist.picture.isNotEmpty()) c.client.playlistPictureUrl(playlist) else cover?.let { c.client.trackCoverUrl(it, 900) } }
    // Cut to whatever shape it is given: wide across the top of the page, square in the editor.
    Box(modifier.clipToBounds().background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.MusicNote, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        if (url != null) AsyncImage(url, null, covers!!.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun Hero(playlist: Playlist, tracks: List<Track>, back: () -> Unit, byHand: Boolean, edit: () -> Unit, queue: () -> Unit, delete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().height(300.dp)) {
        Picture(playlist, tracks, Modifier.fillMaxSize())
        // Dark at both ends, so the buttons and the words read on any picture.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))))
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Round(Icons.AutoMirrored.Filled.ArrowBack, "Back", back)
            Box {
                Round(Icons.Filled.MoreVert, "Playlist options") { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    listOf<Pair<String, () -> Unit>>((if (byHand) "Edit playlist" else "Change the rules") to edit, "Add to queue" to queue, "Delete playlist" to delete)
                        .forEach { (name, run) -> DropdownMenuItem({ Text(name) }, { menu = false; run() }) }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(Side)) {
            Text(playlist.name, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (playlist.description.isNotBlank()) Text(playlist.description, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text("${if (tracks.size == 1) "1 song" else "${tracks.size} songs"} · ${(tracks.sumOf { it.duration } / 60).toInt()} min", Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
        }
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = Color.Black.copy(alpha = 0.4f), contentColor = Color.White) { Icon(icon, label, Modifier.padding(10.dp)) }
}

/** Picture, title and text; a playlist filled by rules edits its rules here too. */
@UnstableApi
@Composable
private fun EditPlaylist(playlist: Playlist, tracks: List<Track>, model: MusicViewModel, done: () -> Unit) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) model.picture(playlist.uid, uri) }
    var rules by remember { mutableStateOf(false) }
    val choose = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    if (rules) { RulesSheet("Smart playlist", playlist.name, playlist.rules!!, done) { name, next -> model.change(playlist.uid, name = name, rules = next); done() }; return }
    var name by remember { mutableStateOf(playlist.name) }
    var description by remember { mutableStateOf(playlist.description) }
    CurodavSheet("Edit playlist", done) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(onClick = choose, shape = MaterialTheme.shapes.large) { Picture(playlist, tracks, Modifier.width(140.dp).aspectRatio(1f)) }
            TextButton(onClick = choose) { Text("Change picture") }
        }
        OutlinedTextField(name, { name = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(description, { description = it }, label = { Text("About") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5)
        if (playlist.rules != null) TextButton({ rules = true }) { Text("Rules") }
        CurodavButton("Save", { model.change(playlist.uid, name = name.trim(), description = description.trim()); done() }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
    }
}
