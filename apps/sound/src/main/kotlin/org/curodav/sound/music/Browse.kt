package org.curodav.sound.music

import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSearchBar
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.filled.History
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSpacing
import org.curodav.design.curodavPress
import org.curodav.sdk.Rules
import org.curodav.sdk.Track
import org.curodav.sdk.playlistPictureUrl
import org.curodav.sound.LocalCovers

internal const val NO_MUSIC = "No music yet. Put it in the server's music folder and scan it under Settings, Library."

/** Search: artists, albums and songs together, or one kind alone. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@UnstableApi
@Composable
fun SearchPage(state: MusicState, model: MusicViewModel, current: String?) {
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("All") }
    val open = LocalOpen.current
    val found = remember(state.tracks, query) { Music.search(state.tracks, query) }
    val context = LocalContext.current
    val kept = remember { context.getSharedPreferences("searches", android.content.Context.MODE_PRIVATE) }
    var recent by remember { mutableStateOf(kept.getString("recent", "").orEmpty().split('\n').filter { it.isNotBlank() }) }
    fun keepSearches(next: List<String>) { recent = next; kept.edit().putString("recent", next.joinToString("\n")).apply() }
    // A search is remembered when something it found is used.
    fun used() { val q = query.trim(); if (q.isNotEmpty()) keepSearches((listOf(q) + recent.filterNot { it.equals(q, true) }).take(6)) }
    val genres = remember(state.tracks) { Music.genres(state.tracks).filter { it.title != "No genre" }.sortedByDescending { it.tracks.size }.take(12) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        CurodavSearchBar(query, { query = it }, "Artists, albums, songs", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm))
        Row(Modifier.padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            listOf("All", "Artists", "Albums", "Songs").forEach { FilterChip(kind == it, { kind = it }, { Text(it) }) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PageEnd) {
            if (query.isNotBlank() && found.empty) item { CurodavEmpty("Nothing matches", Modifier.fillMaxWidth()) }
            if (query.isBlank()) {
                if (recent.isNotEmpty()) {
                    item { SectionTitle("Recent searches") }
                    items(recent, key = { "recent:$it" }) { q ->
                        Line(q, "", { query = q }, { Icon(Icons.Filled.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                            trailing = { IconButton({ keepSearches(recent - q) }) { Icon(Icons.Filled.Close, "Forget $q") } })
                    }
                }
                if (genres.isNotEmpty()) {
                    item { SectionTitle("Genres") }
                    item {
                        FlowRow(Modifier.padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                            genres.forEach { g -> AssistChip({ open(g.key) }, { Text(g.title) }) }
                        }
                    }
                }
                return@LazyColumn
            }
            val all = kind == "All"
            fun some(size: Int, few: Int) = if (all) minOf(size, few) else size
            if (all || kind == "Artists") {
                if (all && found.artists.isNotEmpty()) item { SectionTitle("Artists", if (found.artists.size > 3) ({ kind = "Artists" }) else null) }
                items(found.artists.take(some(found.artists.size, 3)), key = { it.key }) { g ->
                    Line(g.title, "Artist", { used(); open(g.key) }, { Art(g.cover, Modifier.size(48.dp), 120, CircleShape, artistPicture(g.title)) })
                }
            }
            if (all || kind == "Albums") {
                if (all && found.albums.isNotEmpty()) item { SectionTitle("Albums", if (found.albums.size > 3) ({ kind = "Albums" }) else null) }
                items(found.albums.take(some(found.albums.size, 3)), key = { it.key }) { g ->
                    Line(g.title, listOf(g.subtitle, Music.year(g)).filter { it.isNotEmpty() }.joinToString(" · "), { used(); open(g.key) }, { Art(g.cover, Modifier.size(48.dp), 120) })
                }
            }
            if (all || kind == "Songs") {
                if (all && found.songs.isNotEmpty()) item { SectionTitle("Songs", if (found.songs.size > 5) ({ kind = "Songs" }) else null) }
                val songs = found.songs.take(some(found.songs.size, 5))
                itemsIndexed(songs, key = { _, t -> t.path }) { i, t -> SongRow(t, model, t.path == current, { used(); model.player.play(found.songs.map { it.path }, i) }) }
            }
        }
    }
}

/** The library: the ways into the music. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LibraryPage(state: MusicState, model: MusicViewModel, all: (String) -> Unit) {
    val artists = remember(state.tracks) { state.tracks.map(Music::owner).distinct().size }
    val albums = remember(state.tracks) { Music.albums(state.tracks).size }
    val genres = remember(state.tracks) { state.tracks.map { it.genre.ifBlank { "No genre" } }.distinct().size }
    val kept = remember(state.files, state.tracks) { state.tracks.count { model.store.file(it).exists() } }
    PullToRefreshBox(state.refreshing, model::refresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(top = 16.dp, bottom = CurodavSpacing.Xl * 2)) {
            val rows: List<Pair<Triple<String, String, ImageVector>, String>> = listOf(
                Triple("Artists", "$artists", Icons.Filled.Mic) to "artists", Triple("Albums", "$albums", Icons.Filled.Album) to "albums",
                Triple("Songs", "${state.tracks.size}", Icons.Filled.MusicNote) to "songs",
                Triple("Playlists", "${state.playlists.items.size}", Icons.AutoMirrored.Filled.QueueMusic) to "playlists",
                Triple("Favourites", "${state.tracks.count { it.favourite }}", Icons.Filled.Favorite) to "favourites",
                Triple("Genres", "$genres", Icons.Filled.Category) to "genres", Triple("Folders", "", Icons.Filled.Folder) to "folders",
                Triple("On this phone", if (kept == 1) "1 song" else "$kept songs", Icons.Filled.Download) to "kept")
            items(rows) { (row, key) ->
                Line(row.first, row.second, { all(key) }, {
                    Box(Modifier.size(48.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
                        Icon(row.third, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }, trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(end = CurodavSpacing.Md), tint = MaterialTheme.colorScheme.onSurfaceVariant) })
            }
        }
    }
}

/** A page of covers with its own search and order: the artist and the album browsers. */
@Composable
private fun Wall(title: String, groups: List<Music.Group>, round: Boolean, orders: List<Pair<String, (List<Music.Group>) -> List<Music.Group>>>, back: () -> Unit) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val open = LocalOpen.current
    val shown = remember(groups, query, order) { orders[order].second(groups.filter { query.isBlank() || it.title.contains(query.trim(), true) || !round && it.subtitle.contains(query.trim(), true) }) }
    Column(Modifier.fillMaxSize()) {
        PageTitle(title, back) {
            IconButton({ searching = !searching; if (!searching) query = "" }) { Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, if (searching) "Close search" else "Search") }
            Box {
                IconButton({ menu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Order") }
                DropdownMenu(menu, { menu = false }) { orders.forEachIndexed { i, o -> DropdownMenuItem({ Text(o.first, color = if (i == order) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }, { order = i; menu = false }) } }
            }
        }
        if (searching) CurodavSearchBar(query, { query = it }, "Find", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm))
        if (shown.isEmpty()) CurodavEmpty(if (groups.isEmpty()) NO_MUSIC else "Nothing matches", Modifier.fillMaxWidth())
        else LazyVerticalGrid(GridCells.Adaptive(if (round) 100.dp else 148.dp), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = CurodavSpacing.Lg, end = CurodavSpacing.Lg, top = CurodavSpacing.Sm, bottom = CurodavSpacing.Xl * 2),
            horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
            items(shown, key = { it.key }) { g -> Tile(g, round = round) { open(g.key) } }
        }
    }
}

@Composable
fun ArtistsPage(state: MusicState, back: () -> Unit) {
    val artists = remember(state.tracks) { Music.artists(state.tracks) }
    Wall("Artists", artists, true, listOf<Pair<String, (List<Music.Group>) -> List<Music.Group>>>("Name" to { it }, "Most songs" to { l -> l.sortedByDescending { it.tracks.size } }), back)
}

@Composable
fun AlbumsPage(state: MusicState, back: () -> Unit, newest: Boolean = false) {
    val albums = remember(state.tracks) { Music.albums(state.tracks) }
    val orders = listOf<Pair<String, (List<Music.Group>) -> List<Music.Group>>>("Title" to { it }, "Artist" to { l -> l.sortedBy { it.subtitle.lowercase() } },
        "Newest added" to { l -> l.sortedByDescending { g -> g.tracks.maxOf { it.added_at } } }, "Year" to { l -> l.sortedByDescending { Music.year(it) } })
    Wall(if (newest) "New in your library" else "Albums", albums, false, if (newest) listOf(orders[2], orders[0], orders[1], orders[3]) else orders, back)
}

/** An artist: albums first, then singles. */
@UnstableApi
@Composable
fun ArtistPage(name: String, state: MusicState, model: MusicViewModel, current: String?, back: () -> Unit) {
    val (albums, singles) = remember(state.tracks, name) { Music.releases(state.tracks, name) }
    val all = (albums + singles).flatMap { it.tracks }
    val open = LocalOpen.current
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PageTitle("", back) { IconButton({ adding = true }, enabled = all.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add all to a playlist") } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PageEnd) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                    Art(all.firstOrNull { it.has_cover }, Modifier.width(120.dp), 500, CircleShape, artistPicture(name))
                    Text(name, style = MaterialTheme.typography.headlineSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                        Button({ model.player.play(all.map { it.path }) }, enabled = all.isNotEmpty()) { Text("Play") }
                        OutlinedButton({ model.player.play(all.map { it.path }, shuffle = true) }, enabled = all.isNotEmpty()) { Text("Shuffle") }
                    }
                }
            }
            if (albums.isNotEmpty()) { item { SectionTitle("Albums") }; item { Shelf(albums, subtitle = { Music.year(it) }) } }
            if (singles.isNotEmpty()) {
                item { SectionTitle("Singles") }
                items(singles, key = { it.key }) { g ->
                    Line(g.title, listOf(if (g.tracks.size == 1) "Single" else "${g.tracks.size} songs", Music.year(g)).filter { it.isNotEmpty() }.joinToString(" · "),
                        { if (g.tracks.size == 1) model.player.play(listOf(g.tracks[0].path)) else open(g.key) }, { Art(g.cover, Modifier.size(48.dp), 120) },
                        current = g.tracks.any { it.path == current },
                        trailing = { IconButton({ open(g.key) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open ${g.title}") } })
                }
            }
        }
    }
    if (adding) AddToPlaylist(model, all.map { it.path }) { adding = false }
}

/** An album, a genre or a collection made from listening: its cover, what to do with it, and the songs. */
@UnstableApi
@Composable
fun GroupPage(key: String, state: MusicState, model: MusicViewModel, current: String?, back: () -> Unit) {
    val collection = if (key.startsWith("collection:")) state.playlists.collections.firstOrNull { it.key == key.removePrefix("collection:") } else null
    val group = if (collection == null) remember(state.tracks, key) { Music.group(state.tracks, key) } else null
    val tracks = collection?.let { Music.named(state.tracks, it.tracks) } ?: group?.tracks.orEmpty()
    val album = key.startsWith("album:")
    val open = LocalOpen.current
    var adding by remember { mutableStateOf(false) }
    // The cover and its line, then the play row: above the songs on a phone, beside them on a wide screen.
    val header: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
            if (collection != null) MixArt(collection.name, collection.key, tracks, Modifier.width(176.dp), 700, MaterialTheme.shapes.large)
            else Art(group?.cover ?: tracks.firstOrNull { it.has_cover }, Modifier.width(176.dp), 700, MaterialTheme.shapes.large)
            Text(collection?.name ?: group?.title.orEmpty(), Modifier.padding(top = CurodavSpacing.Md), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (album) Text(group?.subtitle.orEmpty(), Modifier.clickable { open("artist:${group?.subtitle}") }, color = MaterialTheme.colorScheme.primary)
            val minutes = (tracks.sumOf { it.duration } / 60).toInt()
            Text(listOf(group?.takeIf { album }?.let(Music::year).orEmpty(), if (tracks.size == 1) "1 song" else "${tracks.size} songs", "$minutes min",
                collection?.let { "counted from ${it.since}" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PlayBar(tracks, model, state) {
            IconButton({ adding = true }, enabled = tracks.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add all to a playlist") }
            if (collection != null) TextButton({ model.create(collection.name, collection.tracks) }) { Text("Save") }
        }
    }
    Column(Modifier.fillMaxSize()) {
        PageTitle("", back)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val split = maxWidth >= 720.dp
            androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
                if (split) Column(Modifier.width(320.dp).fillMaxHeight().padding(top = CurodavSpacing.Lg)) { header() }
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PageEnd) {
                    if (!split) item { header() }
                    itemsIndexed(tracks, key = { _, t -> t.path }) { i, t ->
                        SongRow(t, model, t.path == current, { model.player.play(tracks.map { it.path }, i) }, number = if (album) t.track.takeIf { it > 0 }?.toString() ?: "·" else null)
                    }
                }
            }
        }
    }
    if (adding) AddToPlaylist(model, tracks.map { it.path }) { adding = false }
}

/** The row under a header: keep on the phone and other actions at the start, shuffle and play at the end. */
@UnstableApi
@Composable
fun PlayBar(tracks: List<Track>, model: MusicViewModel, state: MusicState, actions: @Composable () -> Unit = {}) {
    val paths = tracks.map { it.path }
    Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Md, vertical = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
        val kept = remember(state.files, paths) { tracks.isNotEmpty() && tracks.all { model.store.file(it).exists() } }
        IconButton(onClick = { if (kept) model.removeDownloads(tracks) else model.download(tracks) }, enabled = tracks.isNotEmpty()) {
            Icon(if (kept) Icons.Filled.DownloadDone else Icons.Filled.Download, if (kept) "Remove from this device" else "Keep on this device")
        }
        actions()
        if (state.downloading > 0) Text("${state.downloading} left", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        IconButton({ model.player.play(paths, shuffle = true) }, enabled = paths.isNotEmpty()) { Icon(Icons.Filled.Shuffle, "Shuffle", tint = MaterialTheme.colorScheme.primary) }
        FilledIconButton({ model.player.play(paths) }, Modifier.size(52.dp), enabled = paths.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, "Play", Modifier.size(28.dp)) }
    }
}

/** A list of songs: all of them, the favourites, or those on the phone. */
@UnstableApi
@Composable
fun SongsPage(kind: String, state: MusicState, model: MusicViewModel, current: String?, back: () -> Unit) {
    val songs = remember(state.tracks, kind, state.files) {
        state.tracks.filter { when (kind) { "favourites" -> it.favourite; "kept" -> model.store.file(it).exists(); else -> true } }.sortedBy { it.title.lowercase() }
    }
    Column(Modifier.fillMaxSize()) {
        PageTitle(when (kind) { "favourites" -> "Favourites"; "kept" -> "On this phone"; else -> "Songs" }, back)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PageEnd) {
            if (songs.isEmpty()) item {
                CurodavEmpty(when (kind) { "favourites" -> "Songs you mark with a heart show here"; "kept" -> "Songs kept on this phone play without the server"; else -> NO_MUSIC }, Modifier.fillMaxWidth())
            } else item { PlayBar(songs, model, state) }
            itemsIndexed(songs, key = { _, t -> t.path }) { i, t -> SongRow(t, model, t.path == current, { model.player.play(songs.map { it.path }, i) }) }
        }
    }
}

@Composable
fun GenresPage(state: MusicState, back: () -> Unit) {
    val genres = remember(state.tracks) { Music.genres(state.tracks) }
    val open = LocalOpen.current
    Column(Modifier.fillMaxSize()) {
        PageTitle("Genres", back)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PageEnd) {
            items(genres, key = { it.key }) { g -> Line(g.title, g.subtitle, { open(g.key) }, { Art(g.cover, Modifier.size(48.dp), 120) }) }
        }
    }
}

/** The music folder, one level at a time. */
@UnstableApi
@Composable
fun FolderPage(path: String, state: MusicState, model: MusicViewModel, current: String?, back: () -> Unit) {
    val (folders, songs) = remember(state.tracks, path) { Music.inFolder(state.tracks, path) }
    val open = LocalOpen.current
    val under = remember(state.tracks, path) { state.tracks.filter { path.isEmpty() || it.path.startsWith("$path/") }.sortedBy { it.path.lowercase() } }
    Column(Modifier.fillMaxSize()) {
        PageTitle(path.substringAfterLast('/').ifEmpty { "Folders" }, back)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PageEnd) {
            if (under.isEmpty()) item { CurodavEmpty(NO_MUSIC, Modifier.fillMaxWidth()) } else item { PlayBar(under, model, state) }
            items(folders, key = { it.key }) { f ->
                Line(f.title, f.subtitle, { open(f.key) }, {
                    Box(Modifier.size(48.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary)
                    }
                })
            }
            itemsIndexed(songs, key = { _, t -> t.path }) { i, t -> SongRow(t, model, t.path == current, { model.player.play(songs.map { it.path }, i) }) }
        }
    }
}

/** The playlists, then what listening made. */
@UnstableApi
@Composable
fun PlaylistsPage(state: MusicState, model: MusicViewModel, back: (() -> Unit)? = null) {
    var making by remember { mutableStateOf<String?>(null) }
    val open = LocalOpen.current
    val covers = LocalCovers.current
    LaunchedEffect(Unit) { model.refreshCollections() }
    val byPath = remember(state.tracks) { state.tracks.associateBy { it.path } }
    fun first(paths: List<String>) = paths.firstNotNullOfOrNull { p -> byPath[p]?.takeIf { it.has_cover } }
    @Composable
    fun cell(name: String, songs: String, cover: Track?, picture: String?, key: String, mix: List<Track>? = null) {
        Column(Modifier.curodavPress { open(key) }) {
            if (mix != null) MixArt(name, key.removePrefix("collection:"), mix, Modifier.fillMaxWidth(), 400, MaterialTheme.shapes.large)
            else Art(cover, Modifier.fillMaxWidth(), 400, MaterialTheme.shapes.large, picture)
            Text(name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(songs, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Playlists", back) { IconButton({ making = "choose" }) { Icon(Icons.Filled.Add, "New playlist") } }
        LazyVerticalGrid(GridCells.Adaptive(148.dp), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = CurodavSpacing.Lg, end = CurodavSpacing.Lg, top = CurodavSpacing.Sm, bottom = CurodavSpacing.Xl * 2),
            horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
            if (state.playlists.items.isEmpty() && state.playlists.collections.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                CurodavEmpty("Playlists you make and collections from your listening show here.", Modifier.fillMaxWidth())
            }
            items(state.playlists.items, key = { it.uid }) { p ->
                cell(p.name, "${p.tracks.size} songs" + if (p.rules != null) " · by rules" else "", first(p.tracks),
                    p.picture.takeIf { it.isNotEmpty() }?.let { covers?.client?.playlistPictureUrl(p) }, "playlist:${p.uid}")
            }
            if (state.playlists.collections.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("From your listening", style = MaterialTheme.typography.titleMedium) }
            items(state.playlists.collections, key = { it.key }) { c -> cell(c.name, "${c.tracks.size} songs", null, null, "collection:${c.key}", c.tracks.mapNotNull { byPath[it] }) }
        }
    }
    when (making) {
        "choose" -> CurodavSheet("New playlist", { making = null }) {
            Button({ making = "manual" }, Modifier.fillMaxWidth()) { Text("Choose songs yourself") }
            OutlinedButton({ making = "smart" }, Modifier.fillMaxWidth()) { Text("Fill it by rules") }
            Spacer(Modifier.height(CurodavSpacing.Xl))
        }
        "manual" -> NameDialog("New playlist", "", { making = null }) { model.create(it); making = null }
        "smart" -> RulesSheet("New smart playlist", "", Rules(), { making = null }) { name, rules -> model.create(name, rules = rules); making = null }
    }
}
