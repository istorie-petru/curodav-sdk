package org.curodav.captures

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.curodav.captures.cloud.CloudState
import org.curodav.captures.cloud.CloudViewModel
import org.curodav.captures.cloud.Source
import org.curodav.captures.data.Logic
import org.curodav.design.CurodavAction
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.curodavPress
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavLoading
import org.curodav.design.CurodavPageTitle
import org.curodav.design.CurodavSearchBar
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTextDialog
import org.curodav.design.CurodavValueRow
import org.curodav.sdk.Capture
import org.curodav.sdk.CaptureAlbum

/** What the user is choosing in a grid: long press starts, taps add and remove, Back or × ends. */
@Composable
fun rememberChoice() = rememberSaveable { mutableStateOf(emptyList<String>()) }

/** The bar over a grid while items are chosen. [bin] shows Put back instead of the usual actions. */
@Composable
fun ChoiceBar(chosen: List<String>, clear: () -> Unit, model: CloudViewModel, addToAlbum: (List<String>) -> Unit, source: Source) {
    BackHandler(onBack = clear)
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = CurodavSpacing.Xs, vertical = CurodavSpacing.Xs), verticalAlignment = Alignment.CenterVertically) {
            IconButton(clear) { Icon(Icons.Filled.Close, "Stop choosing") }
            Text(if (chosen.size == 1) "1 chosen" else "${chosen.size} chosen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            fun run(action: () -> Unit) { action(); clear() }
            when (source) {
                Source.Bin -> IconButton({ run { model.restore(chosen) } }) { Icon(Icons.Filled.RestoreFromTrash, "Put back") }
                Source.Archive -> IconButton({ run { model.archive(chosen, false) } }) { Icon(Icons.Filled.Unarchive, "Back to the timeline") }
                else -> {
                    val actions = LocalCloudActions.current
                    val albums by model.state.collectAsState()
                    var more by remember { mutableStateOf(false) }
                    fun picked() = model.state.value.feed(source).items.filter { it.uid in chosen }
                    if (actions != null) IconButton({ actions.shareMany(picked()); clear() }) { Icon(Icons.Filled.Share, "Share") }
                    IconButton({ run { model.favourite(chosen, true) } }) { Icon(Icons.Filled.Favorite, "Favourite") }
                    IconButton({ val list = chosen; clear(); addToAlbum(list) }) { Icon(Icons.Filled.LibraryAdd, "Add to album") }
                    IconButton({ run { model.bin(chosen) } }) { Icon(Icons.Filled.Delete, "Move to the bin") }
                    Box {
                        IconButton({ more = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(more, { more = false }) {
                            if (actions != null) DropdownMenuItem({ Text("Save to this phone") }, { more = false; actions.saveMany(picked()); clear() })
                            if (actions != null) DropdownMenuItem({ Text("Change date") }, { more = false; val list = chosen; clear(); actions.redate(list) })
                            if (source is Source.Album) {
                                val auto = albums.albums.firstOrNull { it.uid == source.uid }?.auto == true
                                DropdownMenuItem({ Text(if (auto) "Take out of this album" else "Remove from this album") }, { more = false; run { model.removeFromAlbum(source.uid, chosen) } })
                                if (chosen.size == 1) DropdownMenuItem({ Text("Use as album cover") }, { more = false; run { model.coverAlbum(source.uid, chosen.first()) } })
                            }
                            DropdownMenuItem({ Text("Archive") }, { more = false; run { model.archive(chosen, true) } })
                            DropdownMenuItem({ Text("Not a favourite") }, { more = false; run { model.favourite(chosen, false) } })
                        }
                    }
                }
            }
        }
    }
}

/** What a selection of the server's items can do that needs the app around it: fetch originals to share or save, and change dates. */
class CloudActions(val shareMany: (List<Capture>) -> Unit, val saveMany: (List<Capture>) -> Unit, val redate: (List<String>) -> Unit)

val LocalCloudActions = staticCompositionLocalOf<CloudActions?> { null }

/** A grid of one of the server's lists, with its own title bar; used for albums, folders, places, archive and bin. */
@Composable
fun CloudGridPage(title: String, source: Source, state: CloudState, model: CloudViewModel, columns: Int, onColumns: (Int) -> Unit, back: () -> Unit,
                  open: (Source, Int) -> Unit, addToAlbum: (List<String>) -> Unit, empty: String, menu: (@Composable () -> Unit)? = null,
                  header: (@Composable () -> Unit)? = null) {
    LaunchedEffect(source) { model.open(source) }
    var chosen by rememberChoice()
    val feed = state.feed(source)
    Column(Modifier.fillMaxSize()) {
        if (chosen.isNotEmpty()) ChoiceBar(chosen, { chosen = emptyList() }, model, addToAlbum, source)
        else CurodavPageTitle(title, back) { menu?.invoke() }
        when {
            feed.items.isEmpty() && (feed.loading || !feed.loaded) -> CurodavLoading()
            feed.items.isEmpty() && header == null -> CurodavEmpty(empty)
            else -> DayGrid(feed.items, { it.taken_day }, { it.uid }, columns, onColumns, header = header, nearEnd = { model.more(source) },
                choosing = rememberGridChoosing(feed.items, chosen, { it.uid }) { chosen = it }) { item, index ->
                CloudThumb(item, chosen.isNotEmpty(), item.uid in chosen,
                    onClick = { if (chosen.isEmpty()) open(source, index) else chosen = if (item.uid in chosen) chosen - item.uid else chosen + item.uid },
                    onLongClick = {})
            }
        }
    }
}

/** The Photos tab: the search box and chips over the whole timeline. */
@Composable
fun PhotosTab(state: CloudState, model: CloudViewModel, columns: Int, onColumns: (Int) -> Unit, open: (Source, Int) -> Unit, addToAlbum: (List<String>) -> Unit,
              upload: () -> Unit, settings: () -> Unit) {
    val source = state.timeline
    val feed = state.feed(source)
    var chosen by rememberChoice()
    val matches: (@Composable () -> Unit)? = feed.count?.let { n ->
        @Composable {
            Text(if (n == 1) "1 match" else "$n matches", Modifier.padding(start = CurodavSpacing.Md, top = CurodavSpacing.Sm),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (chosen.isNotEmpty()) ChoiceBar(chosen, { chosen = emptyList() }, model, addToAlbum, source)
        else Column(Modifier.statusBarsPadding()) {
            Row(Modifier.padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs, top = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
                Text("Captures", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton(upload) { Icon(Icons.Filled.CloudUpload, "Upload from this phone") }
                IconButton({ onColumns(Logic.nextDensity(columns)) }) { Icon(Icons.Filled.GridView, "Pictures per row: $columns") }
                IconButton(settings) { Icon(Icons.Filled.MoreVert, "Settings") }
            }
            CurodavSearchBar(state.query, model::query, "Search places, dates, albums, cameras", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Xs),
                onSearch = model::searchText)
            Chips(state, model)
        }
        Box(Modifier.weight(1f)) {
            when {
                feed.items.isEmpty() && (feed.loading || !feed.loaded) -> CurodavLoading()
                feed.items.isEmpty() -> CurodavEmpty(if (state.filters.isEmpty()) "Nothing here yet. Turn on backup in On this phone, or sync a folder to Photos from a computer."
                    else "Nothing matches")
                else -> DayGrid(feed.items, { it.taken_day }, { it.uid }, columns, onColumns, nearEnd = { model.more(source) }, header = matches,
                    choosing = rememberGridChoosing(feed.items, chosen, { it.uid }) { chosen = it },
                    // The whole timeline's months, when it is not a search: the scrubber can jump to any of them.
                    months = if (state.filters.isEmpty() && state.months.isNotEmpty()) GridMonths(state.months.map { it.month to it.count }) { m -> model.reach(source, m) } else null) { item, index ->
                    CloudThumb(item, chosen.isNotEmpty(), item.uid in chosen,
                        onClick = { if (chosen.isEmpty()) open(source, index) else chosen = if (item.uid in chosen) chosen - item.uid else chosen + item.uid },
                        onLongClick = {})
                }
            }
            if (state.suggestions.isNotEmpty()) Suggestions(state, model)
        }
    }
}

/** The chosen filters first (each with × to drop it), then the quick ones. */
@Composable
private fun Chips(state: CloudState, model: CloudViewModel) {
    val quick = listOf(Triple("kind", "photo", "Photos"), Triple("kind", "video", "Videos"), Triple("favourites", "1", "Favourites"),
        Triple("shape", "landscape", "Landscape"), Triple("shape", "portrait", "Portrait"))
    LazyRow(contentPadding = PaddingValues(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
        val own = state.filters.filterKeys { k -> quick.none { it.first == k } }
        items(own.entries.toList(), key = { "set:" + it.key }) { (k, v) ->
            InputChip(true, { model.remove(k) }, { Text(Logic.filterLabel(k, v, state::albumName), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = { Icon(Icons.Filled.Close, "Remove", Modifier.size(16.dp)) })
        }
        items(quick, key = { "quick:" + it.first + it.second }) { (k, v, label) ->
            FilterChip(state.filters[k] == v, { model.toggle(k, v) }, { Text(label) })
        }
        if (state.filters.isNotEmpty()) item(key = "clear") { AssistChip(model::clearFilters, { Text("Clear") }) }
    }
}

/** What the typed text could mean, grouped by kind; tapping one makes it a chip. */
@Composable
private fun Suggestions(state: CloudState, model: CloudViewModel) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg), shape = RoundedCornerShape(16.dp), tonalElevation = 3.dp, shadowElevation = 6.dp) {
        LazyColumn(Modifier.fillMaxWidth()) {
            state.suggestions.forEach { group ->
                item(key = "g:" + group.kind) { CurodavSectionHeader(group.title) }
                items(group.entries, key = { group.kind + ":" + it.label + it.filter.toString() }) { s ->
                    ListItem(headlineContent = { Text(s.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = { s.count?.let { Text("$it") } }, modifier = Modifier.clickable { model.pick(s.filter) })
                }
            }
        }
    }
}

/** A cover from the server, or a plain tile when there is none. */
@Composable
fun CoverTile(uid: String, modifier: Modifier = Modifier) {
    val pictures = LocalPictures.current
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        if (pictures != null && uid.isNotEmpty()) AsyncImage(pictures.url(uid, 480), null, pictures.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** The Albums tab: pinned albums first, then the rest; + makes a manual album. Auto albums' rules are set on the web. */
@Composable
fun AlbumsTab(state: CloudState, model: CloudViewModel, open: (String) -> Unit, settings: () -> Unit) {
    var naming by remember { mutableStateOf(false) }
    var making by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<CaptureAlbum?>(null) }
    val albums = remember(state.albums) { state.albums.sortedByDescending { it.pinned } }
    Scaffold(topBar = { Column(Modifier.statusBarsPadding()) { CurodavPageTitle("Albums") { IconButton(settings) { Icon(Icons.Filled.MoreVert, "Settings") } } } },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { making = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New album") }) },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0)) { pad ->
        if (albums.isEmpty()) CurodavEmpty("No albums yet. Make one here: one you fill yourself, or an auto album that gathers by rules.", Modifier.padding(pad).fillMaxSize())
        else LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(CurodavSpacing.Lg),
            horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
            items(albums, key = { it.uid }) { album -> AlbumCard(album, { held = album }) { open(album.uid) } }
        }
    }
    if (making) CurodavSheet("New album", { making = false }) {
        CurodavAction("Album", Icons.Filled.LibraryAdd) { making = false; naming = true }
        CurodavAction("Auto album: gathers by rules", Icons.Filled.AutoAwesome) { making = false; auto = true }
    }
    if (auto) AlbumRulesSheet(null, state, model, { auto = false }, open)
    held?.let { album ->
        CurodavSheet(album.name, { held = null }) {
            CurodavAction(if (album.pinned) "Unpin" else "Pin to the top", Icons.Filled.PushPin) { held = null; model.pinAlbum(album.uid, !album.pinned) }
            CurodavAction("Open") { held = null; open(album.uid) }
        }
    }
    if (naming) CurodavTextDialog("New album", "Name", confirm = "Make", onConfirm = { name -> naming = false; if (name.isNotBlank()) model.newAlbum(name.trim(), opened = open) },
        onDismiss = { naming = false })
}

@Composable
private fun AlbumCard(album: CaptureAlbum, onLongClick: () -> Unit, onClick: () -> Unit) {
    Column(Modifier.curodavPress(onLongClick, onClick)) {
        CoverTile(album.cover, Modifier.fillMaxWidth().aspectRatio(1f))
        Row(Modifier.padding(top = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
            if (album.pinned) Icon(Icons.Filled.PushPin, "Pinned", Modifier.size(14.dp).padding(end = 2.dp))
            if (album.auto) Icon(Icons.Filled.AutoAwesome, "Auto album", Modifier.size(14.dp).padding(end = 2.dp))
            Text(album.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (album.count == 1) "1 item" else "${album.count} items", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One album: its grid, and a menu to rename or delete it. */
@Composable
fun AlbumPage(uid: String, state: CloudState, model: CloudViewModel, columns: Int, onColumns: (Int) -> Unit, back: () -> Unit, open: (Source, Int) -> Unit,
              addToAlbum: (List<String>) -> Unit) {
    val album = state.albums.firstOrNull { it.uid == uid }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var ordering by remember { mutableStateOf(false) }
    CloudGridPage(album?.name ?: "Album", Source.Album(uid), state, model, columns, onColumns, back, open, addToAlbum,
        if (album?.auto == true) "Nothing matches this album's rules yet" else "Empty. Add pictures from the viewer or by choosing several in a grid.",
        menu = {
            Box {
                var menuOpen by remember { mutableStateOf(false) }
                IconButton({ menuOpen = true }) { Icon(Icons.Filled.MoreVert, "Album menu") }
                DropdownMenu(menuOpen, { menuOpen = false }) {
                    if (album?.auto == true) DropdownMenuItem({ Text("Edit rules") }, { menuOpen = false; editing = true })
                    if (album?.auto == true && album.excluded > 0) DropdownMenuItem({ Text("Put back ${album.excluded} taken out") }, { menuOpen = false; model.restoreAlbum(uid) })
                    DropdownMenuItem({ Text(if (album?.pinned == true) "Unpin" else "Pin to the top") }, { menuOpen = false; model.pinAlbum(uid, album?.pinned != true) })
                    DropdownMenuItem({ Text("Order: " + if (album?.sort == "oldest") "oldest first" else "newest first") }, { menuOpen = false; ordering = true })
                    DropdownMenuItem({ Text("Rename") }, { menuOpen = false; renaming = true })
                    DropdownMenuItem({ Text("Delete album", color = MaterialTheme.colorScheme.error) }, { menuOpen = false; deleting = true })
                }
            }
        }, header = if (album?.auto == true) {
            @Composable { Text(Logic.rulesLine(album.ruleMap()), Modifier.padding(horizontal = CurodavSpacing.Md, vertical = CurodavSpacing.Xs),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else null)
    if (editing && album != null) AlbumRulesSheet(album, state, model, { editing = false })
    if (ordering) CurodavChoiceDialog("Order", listOf("newest" to "Newest first", "oldest" to "Oldest first"), album?.sort ?: "newest",
        { v -> model.saveAlbum(uid, sort = v) }) { ordering = false }
    if (renaming) CurodavTextDialog("Rename album", "Name", album?.name.orEmpty(), onConfirm = { renaming = false; if (it.isNotBlank()) model.renameAlbum(uid, it.trim()) },
        onDismiss = { renaming = false })
    if (deleting) CurodavConfirmDialog("Delete this album?", "Only the album goes. Its pictures and videos stay in Captures.", "Delete",
        onConfirm = { deleting = false; model.deleteAlbum(uid); back() }, onDismiss = { deleting = false }, danger = true)
}

/** Add to album: the manual albums, and a new one. */
@Composable
fun AlbumPicker(uids: List<String>, state: CloudState, model: CloudViewModel, close: () -> Unit) {
    var naming by remember { mutableStateOf(false) }
    CurodavSheet(if (uids.size == 1) "Add to album" else "Add ${uids.size} to album", close) {
        CurodavValueRow("New album", "Make one with these") { naming = true }
        state.albums.filterNot { it.auto }.forEach { album ->
            ListItem(headlineContent = { Text(album.name) }, supportingContent = { Text(if (album.count == 1) "1 item" else "${album.count} items") },
                leadingContent = { CoverTile(album.cover, Modifier.size(48.dp)) }, modifier = Modifier.clickable { model.addToAlbum(album.uid, uids); close() })
        }
    }
    if (naming) CurodavTextDialog("New album", "Name", confirm = "Make", onConfirm = { name -> naming = false; if (name.isNotBlank()) { model.newAlbum(name.trim(), uids); close() } },
        onDismiss = { naming = false })
}

/** The Library tab: the other ways in, and the places of things kept off the timeline. */
@Composable
fun LibraryTab(state: CloudState, model: CloudViewModel, show: (Screen) -> Unit) {
    LaunchedEffect(Unit) { model.loadPlaces() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        CurodavPageTitle("Library")
        LazyColumn(Modifier.fillMaxSize()) {
            item { CurodavValueRow("Places", state.places.take(3).joinToString(" · ") { "${it.place} ${it.count}" }.ifBlank { "Where things were taken" }) { show(Screen.Places) } }
            item { CurodavValueRow("Folders", "The Photos folder as it is on the server") { show(Screen.Folder("")) } }
            item { CurodavValueRow("Videos", "Only videos") { show(Screen.Filtered("Videos", mapOf("kind" to "video"))) } }
            item { CurodavValueRow("Favourites", "Everything with a heart") { show(Screen.Filtered("Favourites", mapOf("favourites" to "1"))) } }
            item { CurodavValueRow("Similar pictures", "Look-alikes taken the same day, to keep or bin") { show(Screen.Similar) } }
            item { CurodavValueRow("Archive", "Kept, but off the timeline") { show(Screen.Archive) } }
            item { CurodavValueRow("Bin", "Put back from here; the server empties it") { show(Screen.Bin) } }
            item { CurodavValueRow("Backup", "Folders, Wi-Fi and charging") { show(Screen.BackupSettings) } }
            item { CurodavValueRow("Settings", "Look, server, about") { show(Screen.Settings) } }
        }
    }
}

@Composable
fun PlacesPage(state: CloudState, model: CloudViewModel, back: () -> Unit, show: (Screen) -> Unit) {
    LaunchedEffect(Unit) { model.loadPlaces() }
    Column(Modifier.fillMaxSize()) {
        CurodavPageTitle("Places", back)
        if (state.places.isEmpty()) CurodavEmpty("No places yet. Pictures with a position show their place here.")
        else LazyColumn(Modifier.fillMaxSize()) {
            items(state.places, key = { it.place }) { p ->
                ListItem(headlineContent = { Text(p.place) }, supportingContent = { Text((if (p.count == 1) "1 item" else "${p.count} items") + " · latest " + Logic.dayLabel(p.latest)) },
                    modifier = Modifier.clickable { show(Screen.Filtered(p.place, mapOf("place" to p.place))) })
            }
        }
    }
}

/** A folder of the server's Photos folder: its subfolders, then its own items. */
@Composable
fun FolderPage(path: String, state: CloudState, model: CloudViewModel, columns: Int, onColumns: (Int) -> Unit, back: () -> Unit, open: (Source, Int) -> Unit,
               addToAlbum: (List<String>) -> Unit, show: (Screen) -> Unit) {
    LaunchedEffect(path) { model.loadFolder(path) }
    val listing = state.folders[path]
    CloudGridPage(listing?.crumbs?.lastOrNull()?.name ?: path.substringAfterLast('/').ifBlank { "Photos" }, Source.Folder(path), state, model, columns, onColumns, back, open,
        addToAlbum, "Nothing in this folder itself", header = {
            Column {
                listing?.folders?.forEach { f ->
                    ListItem(headlineContent = { Text(f.name) }, supportingContent = { Text(if (f.count == 1) "1 item" else "${f.count} items") },
                        leadingContent = { if (f.cover.isNotEmpty()) CoverTile(f.cover, Modifier.size(48.dp)) else Icon(Icons.Filled.Folder, null) },
                        modifier = Modifier.clickable { show(Screen.Folder(f.path)) })
                }
            }
        })
}

@Composable
fun FilteredPage(title: String, filters: Map<String, String>, state: CloudState, model: CloudViewModel, columns: Int, onColumns: (Int) -> Unit, back: () -> Unit,
                 open: (Source, Int) -> Unit, addToAlbum: (List<String>) -> Unit) =
    CloudGridPage(title, Source.Timeline(filters), state, model, columns, onColumns, back, open, addToAlbum, "Nothing here")

/**
 * Look-alike pictures, one group per row: tap to choose the ones to drop, then Done bins those and keeps the rest. Nothing is deleted
 * without a choice, and binned items can be put back from the bin.
 */
@Composable
fun SimilarPage(state: CloudState, model: CloudViewModel, back: () -> Unit, open: (Source, Int) -> Unit) {
    LaunchedEffect(Unit) { model.loadSimilar() }
    val similar = state.similar
    LaunchedEffect(similar?.waiting) { if ((similar?.waiting ?: 0) > 0) { kotlinx.coroutines.delay(1500); model.loadSimilar() } }
    var dropping by rememberSaveable { mutableStateOf(emptyList<String>()) }
    Column(Modifier.fillMaxSize()) {
        CurodavPageTitle("Similar pictures", back)
        when {
            similar == null -> CurodavLoading()
            similar.groups.isEmpty() -> CurodavEmpty(if (similar.waiting > 0) "Comparing pictures, ${similar.waiting} to go…" else "No look-alikes found")
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = CurodavSpacing.Xl)) {
                if (similar.waiting > 0) item(key = "waiting") {
                    Text("Still comparing ${similar.waiting} pictures", Modifier.padding(horizontal = CurodavSpacing.Lg), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(similar.groups, key = { g -> g.day + g.items.joinToString { it.uid } }) { group ->
                    val uids = group.items.map { it.uid }
                    Column(Modifier.padding(vertical = CurodavSpacing.Sm)) {
                        Row(Modifier.padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
                            val chosenHere = dropping.count { it in uids }
                            Text(Logic.dayLabel(group.day) + " · " + (if (chosenHere == 0) "tap the ones to drop" else "$chosenHere to drop"), Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall)
                            androidx.compose.material3.TextButton({ model.settleSimilar(uids, dropping.filter { it in uids }); dropping = dropping - uids.toSet() }) {
                                Text(if (chosenHere == 0) "Keep all" else "Done")
                            }
                        }
                        LazyRow(contentPadding = PaddingValues(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
                            items(group.items, key = { it.uid }) { item ->
                                Box(Modifier.size(140.dp)) {
                                    CloudThumb(item, true, item.uid in dropping, onClick = { dropping = if (item.uid in dropping) dropping - item.uid else dropping + item.uid },
                                        onLongClick = { open(Source.Timeline(mapOf("from" to group.day, "to" to group.day)), 0) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
