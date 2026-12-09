package org.curodav.mini.files

import org.curodav.design.CurodavSearchBar
import org.curodav.mini.HeaderRow
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavBreadcrumbs
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavError
import org.curodav.design.CurodavTabTopBar
import org.curodav.design.CurodavListRow
import org.curodav.design.CurodavLoading
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTopBar
import org.curodav.design.TonalIcon
import org.curodav.design.kindColors
import org.curodav.mini.FolderTile
import org.curodav.mini.SearchAddRow
import org.curodav.sdk.FileItem
import org.curodav.sdk.TrashItem

private fun List<FileItem>.sorted(s: AppSettings): List<FileItem> {
    val key: Comparator<FileItem> = when (s.sortBy) {
        SortBy.Name -> compareBy { it.name.lowercase() }
        SortBy.Modified -> compareBy { it.modified }
        SortBy.Size -> compareBy { it.size }
    }
    return sortedWith(compareBy<FileItem> { !it.isFolder }.then(if (s.descending) key.reversed() else key))
}

private fun dayLabel(modified: String): String {
    val day = modified.take(10)
    val today = java.time.LocalDate.now()
    return when (day) { today.toString() -> "Today"; today.minusDays(1).toString() -> "Yesterday"; else -> day }
}

private fun openItem(model: FilesViewModel, item: FileItem, note: (FileItem) -> Boolean) { if (item.isFolder) model.openFolder(item.path) else if (!(isNote(item) && note(item))) model.openFile(item) }

// ---------------------------------------------------------------- Explore

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun ExploreScreen(state: FilesState, settings: AppSettings, model: FilesViewModel, chips: @Composable () -> Unit, onMenu: (FileItem) -> Unit) {
    val note = LocalNoteOpener.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> if (uris.isNotEmpty()) model.share(uris) }
    // A typed name is looked for on the whole server once the typing stops.
    LaunchedEffect(state.query) {
        if (state.query.trim().length >= 2) { kotlinx.coroutines.delay(400); model.searchServer(state.query) }
    }
    val found = state.results.takeIf { state.query.isNotBlank() }
    Scaffold(topBar = { HeaderRow("Files") { Box(Modifier.padding(horizontal = CurodavSpacing.Lg)) { chips() } } }, contentWindowInsets = WindowInsets(0)) { pad ->
        PullToRefreshBox(isRefreshing = false, onRefresh = model::refresh, modifier = Modifier.padding(pad).fillMaxSize()) {
            LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(bottom = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                item(span = { GridItemSpan(2) }) {
                    SearchAddRow(state.query, model::search, "Search all files", "Add files", { picker.launch("*/*") }, onSearch = { model.searchServer(state.query) })
                }
                if (found != null || state.query.isNotBlank()) {
                    if (found.isNullOrEmpty()) item(span = { GridItemSpan(2) }) { CurodavEmpty(if (found == null) "Searching" else "Nothing matches", Modifier.fillMaxWidth()) }
                    else gridItems(found, key = { "f" + it.path }, span = { GridItemSpan(2) }) { f -> FileRow(f, state.marks(f), model, settings, onMenu, showFolder = true) { openItem(model, it, note) } }
                    return@LazyVerticalGrid
                }
                if (state.collections.isNotEmpty()) {
                    item(span = { GridItemSpan(2) }) { CurodavSectionHeader("Collections") }
                    gridItemsIndexed(state.collections, key = { _, f -> f.path }) { i, f -> AreaTile(f, i % 2 == 0, model) }
                }
                item(span = { GridItemSpan(2) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { CurodavSectionHeader("Folders") }
                        TextButton(onClick = { model.openRoot() }, Modifier.padding(end = CurodavSpacing.Sm)) { Text("All files") }
                    }
                }
                gridItemsIndexed(state.spaces, key = { _, f -> f.path }) { i, f -> AreaTile(f, i % 2 == 0, model) }
                item(span = { GridItemSpan(2) }) {
                    Card(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg), shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(Modifier.padding(vertical = CurodavSpacing.Sm)) {
                            Row(Modifier.fillMaxWidth().padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
                                Text("Recent", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = { model.showScreen(Screen.Recent) }) { Text("See all") }
                            }
                            if (state.recent.isEmpty()) Text(if (state.offline) "Recent files show when the server is reached" else "Nothing has changed lately", Modifier.padding(CurodavSpacing.Lg), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            state.recent.take(6).forEach { f -> FileRow(f, state.marks(f), model, settings, onMenu, showFolder = true) { openItem(model, it, note) } }
                        }
                    }
                }
            }
        }
    }
}

/** A collection, a folder of Home or a device's folder, as a tile; the outer side keeps the page's margin. */
@Composable
private fun AreaTile(f: FileItem, left: Boolean, model: FilesViewModel) {
    val (container, tint) = kindColors(areaKind(f.name))
    val where = when {
        f.path.startsWith("Collections/") -> if (f.name == "Notes") "Spaces and tags" else "Collection"
        f.path.startsWith("Volumes/") -> "From a device"
        f.path == "Templates" -> "Starters"
        f.path == "Home" -> "Your own files"
        else -> "Home"
    }
    Box(Modifier.padding(start = if (left) CurodavSpacing.Lg else 0.dp, end = if (left) 0.dp else CurodavSpacing.Lg)) { FolderTile(f.name, where, areaIcon(f.name), container, tint) { model.openFolder(f.path) } }
}

// ---------------------------------------------------------------- Files

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun FilesTab(state: FilesState, settings: AppSettings, model: FilesViewModel, chips: @Composable () -> Unit, onMenu: (FileItem) -> Unit, onNewFolder: () -> Unit, onMoveSelected: () -> Unit) {
    val note = LocalNoteOpener.current
    var addSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) model.share(uris)
    }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val parts = state.path.split('/').filter { it.isNotEmpty() }.drop(1)
    val top = state.path.substringBefore('/').ifEmpty { "Home" }  // Home, or Volumes for a folder shared by a device
    val first = if (state.path.isEmpty()) "Files" to "" else top to top
    val crumbs = listOf(first) + parts.indices.map { i -> parts[i] to ("$top/" + parts.take(i + 1).joinToString("/")) }
    val shown = (state.results ?: state.items).filter { state.query.isBlank() || it.name.contains(state.query, ignoreCase = true) }.sorted(settings)
    val files = shown.filter { !it.isFolder }
    val pictures = files.isNotEmpty() && files.count(::isImage) * 2 >= files.size
    val grid = state.results == null && when (settings.view) { ViewMode.Grid -> true; ViewMode.List -> false; ViewMode.Auto -> pictures }
    val selecting = state.selected.isNotEmpty()

    Scaffold(
        topBar = {
            Column {
                if (selecting) TopAppBar(
                    title = { Text("${state.selected.size} selected") },
                    navigationIcon = { IconButton(onClick = model::clearSelection) { Icon(Icons.Filled.Close, "Clear selection") } },
                    actions = {
                        IconButton(onClick = model::selectAll) { Icon(Icons.Filled.SelectAll, "Select all") }
                        IconButton(onClick = model::pinSelected) { Icon(Icons.Filled.PushPin, "Save on this device") }
                        IconButton(onClick = onMoveSelected) { Icon(Icons.Filled.DriveFileMove, "Move") }
                        IconButton(onClick = { model.delete(state.selected) }) { Icon(Icons.Filled.DeleteOutline, "Delete") }
                    })
                else CurodavTopBar(parts.lastOrNull() ?: state.path.ifEmpty { "All files" }, onBack = if (state.path.isEmpty() && !state.searching) null else ({ model.back() }), actions = {
                    IconButton(onClick = { if (state.searching) model.stopSearch() else model.startSearch() }) { Icon(if (state.searching) Icons.Filled.Close else Icons.Filled.Search, "Search") }
                })
                if (state.searching) CurodavSearchBar(state.query, model::search, "Find by name, Search key for the whole server", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm),
                    onSearch = { if (state.query.trim().length >= 2) model.searchServer(state.query) })
                else if (!selecting) { if (state.path.isEmpty()) Box(Modifier.padding(horizontal = CurodavSpacing.Lg)) { chips() } else CurodavBreadcrumbs(crumbs) { model.open(it) } }
            }
        },
        floatingActionButton = { if (state.canAdd && !selecting && !state.searching) ExtendedFloatingActionButton(onClick = { addSheet = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New") }) },
        contentWindowInsets = WindowInsets(0),
    ) { pad ->
        PullToRefreshBox(isRefreshing = state.loading && state.items.isNotEmpty(), onRefresh = model::refresh, modifier = Modifier.padding(pad).fillMaxSize()) {
            when {
                state.error != null -> CurodavError(state.error, model::refresh)
                state.loading && state.items.isEmpty() -> CurodavLoading()
                shown.isEmpty() -> CurodavEmpty(if (state.query.isBlank()) "This folder is empty" else "Nothing matches")
                grid -> LazyVerticalGrid(GridCells.Adaptive(112.dp), contentPadding = PaddingValues(CurodavSpacing.Lg),
                    horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
                    gridItems(shown, key = { it.path }) { item ->
                        val picked = item.path in state.selected
                        Column(Modifier.combinedClickable(onClick = { if (selecting) model.toggleSelect(item.path) else openItem(model, item, note) }, onLongClick = { model.toggleSelect(item.path) })) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                                val bmp by produceState<ImageBitmap?>(null, item.path) { value = model.thumbnail(item, 384) }
                                val b = bmp
                                if (b != null) Image(b, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else { val (c, t) = kindColors(kindOf(item)); Box(Modifier.fillMaxSize().background(c), contentAlignment = Alignment.Center) { Icon(iconFor(item), null, Modifier.size(40.dp), tint = t) } }
                                if (picked) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.onPrimary) }
                            }
                            Text(shownName(item), Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                else -> LazyColumn { items(shown, key = { it.path }) { item -> Box(Modifier.animateItem()) { FileRow(item, state.marks(item), model, settings, onMenu, showFolder = state.results != null) { openItem(model, it, note) } } } }
            }
        }
    }
    if (addSheet) ModalBottomSheet(onDismissRequest = { addSheet = false }) {
        ListItem(headlineContent = { Text("Upload files") }, leadingContent = { Icon(Icons.Filled.Upload, null) }, modifier = Modifier.clickable { addSheet = false; picker.launch("*/*") })
        if (state.canFolder) ListItem(headlineContent = { Text("New folder") }, leadingContent = { Icon(Icons.Filled.CreateNewFolder, null) }, modifier = Modifier.clickable { addSheet = false; onNewFolder() })
        androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = CurodavSpacing.Xl))
    }
}

// ---------------------------------------------------------------- Saved

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavedScreen(state: FilesState, settings: AppSettings, model: FilesViewModel, chips: @Composable () -> Unit, onMenu: (FileItem) -> Unit) {
    val note = LocalNoteOpener.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var confirm by remember { mutableStateOf(false) }
    Scaffold(topBar = { HeaderRow("Files") { Box(Modifier.padding(horizontal = CurodavSpacing.Lg)) { chips() } } }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (state.saved.isEmpty()) CurodavEmpty("Files you save on this device appear here and open without the server. Long-press files in Files, then tap the pin.")
            else LazyColumn {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg), verticalAlignment = Alignment.CenterVertically) {
                        Text("${state.saved.size} file(s) · ${sizeText(state.cacheBytes)}", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { confirm = true }) { Text("Remove all") }
                    }
                }
                items(state.saved, key = { it.path }) { f -> Box(Modifier.animateItem()) { FileRow(f, state.marks(f), model, settings, onMenu, showFolder = true) { openItem(model, it, note) } } }
            }
        }
    }
    if (confirm) CurodavConfirmDialog("Remove all saved files?", "They are deleted from this phone. The server is not changed.", "Remove", danger = true,
        onConfirm = { confirm = false; model.removeAllSaved() }, onDismiss = { confirm = false })
}

// ---------------------------------------------------------------- Recent, More, Trash, About

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecentScreen(state: FilesState, settings: AppSettings, model: FilesViewModel, onMenu: (FileItem) -> Unit) {
    val note = LocalNoteOpener.current
    Scaffold(topBar = { CurodavTopBar("Recent", onBack = { model.showScreen(null) }) }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (state.recent.isEmpty()) CurodavEmpty("Nothing has changed lately")
            else LazyColumn {
                state.recent.groupBy { dayLabel(it.modified) }.forEach { (day, list) ->
                    item(key = "h$day") { CurodavSectionHeader(day) }
                    items(list, key = { "$day${it.path}" }) { f -> FileRow(f, state.marks(f), model, settings, onMenu, showFolder = true) { openItem(model, it, note) } }
                }
            }
        }
    }
}

@Composable
fun TrashScreen(state: FilesState, model: FilesViewModel, back: () -> Unit) {
    var purge by remember { mutableStateOf<TrashItem?>(null) }
    Scaffold(topBar = { CurodavTopBar("Trash", onBack = back) }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (state.trash.isEmpty()) CurodavEmpty("The trash is empty")
            else LazyColumn {
                items(state.trash, key = { it.id }) { t ->
                    val from = t.origin.substringBeforeLast('/', "").removePrefix("Home").trim('/').ifEmpty { "Home" }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            CurodavListRow(t.name, if (t.isFolder) Icons.Filled.Folder else androidx.compose.material.icons.Icons.Filled.Info,
                                subtitle = listOf(from, sizeText(t.size), t.deleted.take(10)).filter { it.isNotEmpty() }.joinToString(" · "), leading = { TonalIcon(if (t.isFolder) Icons.Filled.Folder else Icons.Filled.DeleteOutline, size = 56.dp, shape = RoundedCornerShape(16.dp)) })
                        }
                        IconButton(onClick = { model.restoreFromTrash(t) }) { Icon(Icons.Filled.Restore, "Restore ${t.name}") }
                        IconButton(onClick = { purge = t }) { Icon(Icons.Filled.DeleteForever, "Delete ${t.name} for good", tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    purge?.let { t -> CurodavConfirmDialog("Delete ${t.name} for good?", "It cannot be restored afterwards.", "Delete", danger = true, onConfirm = { purge = null; model.purgeFromTrash(t) }, onDismiss = { purge = null }) }
}
