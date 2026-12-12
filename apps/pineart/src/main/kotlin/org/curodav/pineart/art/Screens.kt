package org.curodav.pineart.art

import org.curodav.design.CurodavBell
import org.curodav.design.CurodavSheet
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.pineart.LocalCovers
import org.curodav.pineart.data.Logic
import org.curodav.pineart.data.Search
import org.curodav.pineart.data.Sort
import org.curodav.sdk.ArtLink
import org.curodav.sdk.Board
import org.curodav.sdk.Picture

/** The bar over a wall while several pictures are picked. */
@Composable
fun Selection(selected: Set<String>, clear: () -> Unit, state: ArtState, model: ArtViewModel, board: Board? = null) {
    var sheet by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = clear)
    PageTitle("${selected.size} selected") {
        IconButton({ sheet = "keyword" }) { Icon(Icons.Filled.Label, "Add a keyword") }
        IconButton({ sheet = "board" }) { Icon(Icons.Filled.Dashboard, "Save to a board") }
        if (board?.by_hand == true) {
            IconButton({ model.order(board.uid, board.items.filter { it in selected } + board.items.filter { it !in selected }); clear() }) { Icon(Icons.Filled.VerticalAlignTop, "Move to the front") }
            IconButton({ model.removeFromBoard(selected.toList(), board.uid); clear() }) { Icon(Icons.Filled.Remove, "Take off this board") }
        }
        IconButton({ model.bin(selected.toList()); clear() }) { Icon(Icons.Filled.Delete, "Delete") }
        IconButton(clear) { Icon(Icons.Filled.Close, "Clear selection") }
    }
    if (sheet == "board") SaveToBoard(selected.toList(), state, model) { sheet = null; clear() }
    if (sheet == "keyword") CurodavSheet("Add a keyword", { sheet = null }) {
        KeywordPicker(state.art, emptyList()) { picked -> picked.lastOrNull()?.let { model.addKeyword(selected.toList(), it); sheet = null; clear() } }
    }
}

/** The collection, shuffled, with the search and its filters over it. */
@Composable
fun FeedPage(state: ArtState, model: ArtViewModel, add: () -> Unit, settings: () -> Unit, open: (List<String>, Int) -> Unit) {
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val found = remember(state.art, state.nsfw, state.search) { Logic.find(state.art, state.nsfw, state.search) }
    // While pictures are being picked, a sideways swipe must not turn the page and drop them.
    val hold = if (selected.isEmpty()) Modifier else Modifier.pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> change.consume() } }
    Column(Modifier.fillMaxSize().then(hold)) {
        if (selected.isNotEmpty()) Selection(selected, { selected = emptySet() }, state, model)
        // The one line at the top: search with its filters, then adding and settings. It stays while the wall scrolls.
        else SearchBar(state.search, state.art, if (state.nsfw) "Search NSFW" else "Search", model::search, Modifier.statusBarsPadding().padding(top = CurodavSpacing.Sm)) {
            IconButton(add) { Icon(Icons.Filled.Add, "Add pictures") }
            org.curodav.design.CurodavHeaderEnd()
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Wall(found, open, selected = selected, select = { selected = if (it in selected) selected - it else selected + it },
            empty = if (state.art.items.isEmpty()) "No art yet. Sync Pineart in Curodav on the web, or share a picture to this app." else "Nothing matches")
    }
}

private data class Entry(val uid: String, val name: String, val pictures: List<Picture>, val cover: String)

/** The profile, then the boards as collages. */
@Composable
fun BoardsPage(state: ArtState, model: ArtViewModel, settings: () -> Unit, open: (String) -> Unit) {
    var making by remember { mutableStateOf(false) }
    val visible = remember(state.art, state.nsfw) { Logic.visible(state.art.items, state.art.keywords, state.nsfw) }
    val byUid = remember(visible) { visible.associateBy { it.uid } }
    val entries = remember(state.art, byUid) {
        state.art.boards.filter { !it.automatic || it.uid == "auto:on-this-day" }.map { b -> Entry(b.uid, b.name, b.items.mapNotNull { byUid[it] }, b.cover) } +
            listOfNotNull(visible.filter { it.tags.isEmpty() }.takeIf { it.isNotEmpty() }?.let { Entry("auto:untagged", "Without keywords", it, "") })
    }
    val profile = state.art.profile
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = CurodavSpacing.Xl * 2),
        horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(200.dp)) {
                    if (profile["banner"].isNullOrEmpty()) Box(Modifier.fillMaxWidth().height(156.dp).background(MaterialTheme.colorScheme.primaryContainer))
                    else Thumb(profile["banner"].orEmpty(), "", Modifier.fillMaxWidth().height(156.dp))
                    Box(Modifier.align(Alignment.BottomCenter).size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).border(4.dp, MaterialTheme.colorScheme.background, CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (profile["avatar"].isNullOrEmpty()) Icon(Icons.Filled.Person, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        else Thumb(profile["avatar"].orEmpty(), "", Modifier.fillMaxSize().clip(CircleShape))
                    }
                    Surface(onClick = settings, modifier = Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = CurodavSpacing.Md), shape = CircleShape,
                        color = androidx.compose.ui.graphics.Color(0x66000000), contentColor = androidx.compose.ui.graphics.Color.White) { Icon(Icons.Filled.Settings, "Settings", Modifier.padding(8.dp)) }
                }
                Text(profile["display_name"].orEmpty().ifBlank { "My collection" }, Modifier.padding(top = CurodavSpacing.Sm), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (!profile["description"].isNullOrBlank()) Text(profile["description"].orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs, top = CurodavSpacing.Md), verticalAlignment = Alignment.CenterVertically) {
                    Text("Boards", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    IconButton({ making = true }) { Icon(Icons.Filled.Add, "New board") }
                }
            }
        }
        if (entries.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Blank(Icons.Filled.Dashboard, "Boards gather pictures, by hand or by keyword", "New board") { making = true } }
        items(entries.size, key = { entries[it].uid }) { i ->
            val e = entries[i]
            Column(Modifier.padding(start = if (i % 2 == 0) CurodavSpacing.Md else 0.dp, end = if (i % 2 == 1) CurodavSpacing.Md else 0.dp).clickable { open(e.uid) }) {
                val cover = byUid[e.cover]
                if (e.pictures.isEmpty() && e.cover.isEmpty()) Box(Modifier.fillMaxWidth().aspectRatio(1.35f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center) { Text("No pictures yet", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else {
                val first = cover ?: e.pictures.getOrNull(0)
                val rest = e.pictures.filter { it.uid != first?.uid }.take(2)
                Row(Modifier.fillMaxWidth().aspectRatio(1.35f).clip(RoundedCornerShape(16.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    // A chosen cover may be a crop that is no picture of its own.
                    Thumb(first?.uid ?: e.cover, first?.version.orEmpty(), Modifier.weight(2f).fillMaxHeight(), first?.color.orEmpty())
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        (0..1).forEach { n -> Thumb(rest.getOrNull(n)?.uid.orEmpty(), rest.getOrNull(n)?.version.orEmpty(), Modifier.weight(1f).fillMaxWidth(), rest.getOrNull(n)?.color.orEmpty()) }
                    }
                }
                }
                Text(e.name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (e.pictures.size == 1) "1 picture" else "${e.pictures.size} pictures", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (making) BoardSheet(null, state, model) { making = false }
}

@Composable
fun BoardSheet(board: Board?, state: ArtState, model: ArtViewModel, close: () -> Unit) {
    var name by remember { mutableStateOf(board?.name.orEmpty()) }
    var description by remember { mutableStateOf(board?.description.orEmpty()) }
    var dynamic by remember { mutableStateOf(board != null && !board.by_hand) }
    var all by remember { mutableStateOf(board?.match_mode == "all") }
    var query by remember { mutableStateOf(board?.query.orEmpty()) }
    var tabs by remember { mutableStateOf(board?.sub_tags.orEmpty()) }
    CurodavSheet(if (board == null) "New board" else "Edit board", close) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Description") }, maxLines = 4)
        if (board == null) Choice("Filled", listOf(false to "By hand", true to "By a saved search"), dynamic) { dynamic = it }
        if (dynamic) {
            KeywordPicker(state.art, query, "Pictures with these keywords", create = false) { query = it }
            CurodavSwitchRow("Need all of them", all, { all = it })
        }
        KeywordPicker(state.art, tabs, "Tabs on the board", create = false) { tabs = it }
        CurodavButton("Save", { model.saveBoard(board?.uid.orEmpty(), name.trim(), description.trim(), dynamic, all, query, tabs); close() }, Modifier.fillMaxWidth(),
            enabled = name.isNotBlank() && (!dynamic || query.isNotEmpty()))
    }
}

@Composable
fun BoardPage(uid: String, state: ArtState, model: ArtViewModel, back: () -> Unit, open: (List<String>, Int) -> Unit) {
    val board = state.art.boards.firstOrNull { it.uid == uid }
    var tab by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable(stateSaver = SearchSaver) { mutableStateOf(Search(sort = Sort.Random)) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val among = remember(state.art, board) {
        val byUid = state.art.items.associateBy { it.uid }
        if (uid == "auto:untagged") state.art.items.filter { it.tags.isEmpty() } else board?.items.orEmpty().mapNotNull { byUid[it] }
    }
    // A board filled by hand keeps its arrangement until another order is asked for.
    var arranged by rememberSaveable { mutableStateOf(true) }
    val found = remember(among, state.art, state.nsfw, search, tab, arranged) {
        val shown = Logic.find(state.art, state.nsfw, search, among.filter { p -> tab.isEmpty() || p.tags.any { it.equals(tab, true) } })
        if (board?.by_hand == true && arranged) { val place = among.withIndex().associate { it.value.uid to it.index }; shown.sortedBy { place[it.uid] } } else shown
    }
    Column(Modifier.fillMaxSize()) {
        if (selected.isNotEmpty()) Selection(selected, { selected = emptySet() }, state, model, board)
        else PageTitle(if (uid == "auto:untagged") "Without keywords" else board?.name ?: "Board", back) {
            if (board != null && !board.automatic) Box {
                var menu by remember { mutableStateOf(false) }
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Edit") }, { menu = false; editing = true })
                    DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { menu = false; deleting = true })
                }
            }
        }
        Wall(found, open, selected = selected, select = { selected = if (it in selected) selected - it else selected + it }, empty = "Nothing here", header = {
            Column {
                if (!board?.description.isNullOrBlank()) Text(board?.description.orEmpty(), Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Xs), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (board != null && board.sub_tags.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Md), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                    FilterChip(tab.isEmpty(), { tab = "" }, { Text("All") }, shape = CircleShape)
                    board.sub_tags.forEach { t -> FilterChip(tab == t, { tab = if (tab == t) "" else t }, { Text(t) }, shape = CircleShape) }
                }
                if (board?.by_hand == true) Row(Modifier.padding(horizontal = CurodavSpacing.Md)) { FilterChip(arranged, { arranged = !arranged }, { Text("My order") }, shape = CircleShape) }
                SearchBar(search, state.art, "Search this board", { change -> search = change(search); arranged = false }, Modifier.padding(top = CurodavSpacing.Xs))
            }
        })
    }
    if (editing && board != null) BoardSheet(board, state, model) { editing = false }
    if (deleting && board != null) CurodavConfirmDialog("Delete “${board.name}”?", "The pictures stay in the collection.", "Delete", danger = true,
        onConfirm = { deleting = false; model.deleteBoard(board.uid, back) }, onDismiss = { deleting = false })
}

/** Links to shops, profiles and portfolios, grouped, each with a preview picture. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LinksPage(state: ArtState, model: ArtViewModel) {
    var editing by remember { mutableStateOf<ArtLink?>(null) }
    val groups = remember(state.art, state.nsfw) { Logic.links(state.art.links, state.nsfw) }
    val context = LocalContext.current
    var only by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(vertical = CurodavSpacing.Sm).padding(end = CurodavSpacing.Xs), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Md), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                (listOf("") + groups.map { it.first }.filter { it.isNotBlank() }).forEach { g -> FilterChip(only == g, { only = g }, { Text(g.ifEmpty { "All" }) }) }
            }
            IconButton({ editing = ArtLink("") }) { Icon(Icons.Filled.Add, "Add a link") }
        }
        LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = CurodavSpacing.Md, end = CurodavSpacing.Md, bottom = CurodavSpacing.Xl * 2),
            horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            if (groups.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Blank(Icons.Filled.Link, if (state.nsfw) "No NSFW links" else "Keep shops, profiles and portfolios here", "Add a link") { editing = ArtLink("") } }
            groups.filter { only.isEmpty() || it.first == only || groups.none { g -> g.first == only } }.forEach { (group, links) ->
                item(key = "g:$group", span = { GridItemSpan(maxLineSpan) }) { Label(group.ifBlank { "Links" }) }
                items(links, key = { it.uid }) { link ->
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).combinedClickable(
                            onClick = { webAddress(link.url)?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } } },
                            onLongClick = { editing = link })) {
                        Column {
                            if (link.cover.isEmpty()) Box(Modifier.fillMaxWidth().aspectRatio(1.9f).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                                Text(link.title.take(1).uppercase(), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            } else Thumb(link.cover, "", Modifier.fillMaxWidth().aspectRatio(1.9f))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(CurodavSpacing.Md)) {
                                    Text(link.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    Text(link.description.ifBlank { Uri.parse(link.url).host.orEmpty() }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton({ editing = link }) { Icon(Icons.Filled.MoreVert, "Edit ${link.title}") }
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { LinkSheet(it, model) { editing = null } }
}

@Composable
private fun LinkSheet(link: ArtLink, model: ArtViewModel, close: () -> Unit) {
    var title by remember { mutableStateOf(link.title) }
    var url by remember { mutableStateOf(link.url.ifEmpty { "https://" }) }
    var description by remember { mutableStateOf(link.description) }
    var group by remember { mutableStateOf(link.group_name) }
    var cover by remember { mutableStateOf<Uri?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { cover = it }
    CurodavSheet(if (link.uid.isEmpty()) "New link" else "Edit link", close) {
        // The address field and the asked-for delete work as in Feeds' link sheet.
        OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Address") }, singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                imeAction = androidx.compose.ui.text.input.ImeAction.Next))
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
        OutlinedTextField(group, { group = it }, Modifier.fillMaxWidth(), label = { Text("Group (a name with NSFW hides it)") }, singleLine = true)
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Description") }, singleLine = true)
        CurodavButton(if (cover == null) "Choose a preview picture" else "Picture chosen", { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth())
        CurodavButton("Save", { model.saveLink(link.uid, title.trim(), url.trim(), description.trim(), group.trim(), cover); close() }, Modifier.fillMaxWidth(), enabled = url.length > 8)
        if (link.uid.isNotEmpty()) CurodavButton("Delete", { deleting = true }, Modifier.fillMaxWidth(), danger = true)
    }
    if (deleting) CurodavConfirmDialog("Delete this link?", link.title.ifBlank { link.url }, "Delete",
        { deleting = false; model.deleteLink(link.uid); close() }, { deleting = false }, danger = true)
}

/** What opens when another app shares pictures: a look at them, title, keywords and a board. */
@Composable
fun SaveSheet(state: ArtState, model: ArtViewModel) {
    var title by remember { mutableStateOf("") }
    var keywords by remember { mutableStateOf(emptyList<String>()) }
    var board by remember { mutableStateOf("") }
    val covers = LocalCovers.current
    CurodavSheet(if (state.incoming.size == 1) "Save picture" else "Save ${state.incoming.size} pictures", model::dismissIncoming) {
        if (covers != null) AsyncImage(state.incoming.first(), "The picture to save", covers.loader, Modifier.fillMaxWidth().height(200.dp), contentScale = ContentScale.Fit)
        if (state.incoming.size == 1) OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        KeywordPicker(state.art, keywords) { keywords = it }
        val byHand = state.art.boards.filter { it.by_hand }
        if (byHand.isNotEmpty()) Choice("Board", listOf("" to "None") + byHand.map { it.uid to it.name }, board) { board = it }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        CurodavButton("Save", { model.save(title, keywords.joinToString(","), board) }, Modifier.fillMaxWidth(), enabled = !state.busy)
    }
}

/** An empty page says what it is for and offers the first step. */
@Composable
private fun Blank(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, action: String, run: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        CurodavButton(action, run)
    }
}
