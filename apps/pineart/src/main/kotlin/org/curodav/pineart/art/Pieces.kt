package org.curodav.pineart.art

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSpacing
import org.curodav.pineart.LocalCovers
import org.curodav.pineart.ReaderSheet
import org.curodav.pineart.data.Hue
import org.curodav.pineart.data.Search
import org.curodav.pineart.data.Shape
import org.curodav.pineart.data.Sort
import org.curodav.pineart.shade
import org.curodav.sdk.ArtCollection
import org.curodav.sdk.Picture
import org.curodav.sdk.artImageUrl
import org.curodav.sdk.pictureUrl

fun colourOf(value: String, other: Color): Color = runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(other)

/** Keeps a search with its screen, so it is still there after looking at a picture. */
val SearchSaver = listSaver<Search, Any>(
    save = { listOf(it.text, ArrayList(it.keywords), it.shape.name, it.hue.name, it.sort.name, it.seed) },
    restore = { v -> @Suppress("UNCHECKED_CAST") Search(v[0] as String, (v[1] as List<String>).toSet(), Shape.valueOf(v[2] as String), Hue.valueOf(v[3] as String), Sort.valueOf(v[4] as String), v[5] as Int) },
)

/** One picture at its own shape, on its own colour while it loads. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tile(picture: Picture, modifier: Modifier = Modifier, selected: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val covers = LocalCovers.current
    Box(modifier.aspectRatio((picture.width.toFloat() / picture.height.coerceAtLeast(1)).coerceIn(0.3f, 3f)).clip(RoundedCornerShape(16.dp))
        .background(colourOf(picture.color, MaterialTheme.colorScheme.surfaceContainerHigh)).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        if (covers != null) AsyncImage(covers.client.pictureUrl(picture, 480), picture.title.ifBlank { picture.tags.joinToString(", ").ifBlank { "Picture" } },
            covers.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (selected) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, "Selected", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(36.dp))
        }
    }
}

/** A small copy of a picture known only by its name and version, such as a cover, a version or a binned one. */
@Composable
fun Thumb(uid: String, version: String, modifier: Modifier = Modifier, color: String = "") {
    val covers = LocalCovers.current
    Box(modifier.background(colourOf(color, MaterialTheme.colorScheme.surfaceContainerHighest))) {
        if (uid.isNotEmpty() && covers != null) AsyncImage(covers.client.artImageUrl(uid, version, 480), null, covers.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** The masonry wall; `header` spans all its columns. With `selected` given, a long press starts picking several. */
@Composable
fun Wall(pictures: List<Picture>, open: (List<String>, Int) -> Unit, modifier: Modifier = Modifier, selected: Set<String> = emptySet(),
         select: ((String) -> Unit)? = null, empty: String = "No pictures", header: (@Composable () -> Unit)? = null) {
    LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(150.dp), modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = CurodavSpacing.Md, end = CurodavSpacing.Md, bottom = CurodavSpacing.Xl * 2),
        horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm), verticalItemSpacing = CurodavSpacing.Sm) {
        if (header != null) item(span = StaggeredGridItemSpan.FullLine) { header() }
        if (pictures.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) { CurodavEmpty(empty, Modifier.fillMaxWidth()) }
        items(pictures, key = { it.uid }) { p ->
            Tile(p, selected = p.uid in selected, onLongClick = select?.let { { it(p.uid) } }) {
                if (selected.isNotEmpty() && select != null) select(p.uid) else open(pictures.map { it.uid }, pictures.indexOf(p))
            }
        }
    }
}

@Composable
fun PageTitle(title: String, back: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = if (back == null) CurodavSpacing.Lg else CurodavSpacing.Xs, end = CurodavSpacing.Xs, top = CurodavSpacing.Sm, bottom = CurodavSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, Modifier.weight(1f).padding(start = if (back == null) 0.dp else CurodavSpacing.Xs), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        actions()
    }
}

@Composable
fun Label(text: String) = Text(text.uppercase(), Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm),
    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A quiet pill: a dot in the keyword's shade and its name. */
@Composable
fun KeywordChip(name: String, art: ArtCollection, onClick: () -> Unit) {
    val category = art.keywords.firstOrNull { it.name.equals(name, true) }?.category.orEmpty()
    Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(shade(category, art.categories)))
        Text(name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
    }
}

/** The search field; keywords, shape, colour and order are behind its filter button. `actions` share its line. */
@Composable
fun SearchBar(search: Search, art: ArtCollection, hint: String, change: ((Search) -> Search) -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    var filtering by remember { mutableStateOf(false) }
    val filtered = search.keywords.isNotEmpty() || search.shape != Shape.Any || search.hue != Hue.Any
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = CurodavSpacing.Md, end = CurodavSpacing.Xs, bottom = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.weight(1f).height(48.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, null, Modifier.padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Sm).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    BasicTextField(search.text, { v -> change { it.copy(text = v) } }, Modifier.weight(1f).semantics { contentDescription = hint }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { field ->
                            if (search.text.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            field()
                        })
                    if (search.narrows) IconButton({ change { Search(sort = it.sort, seed = it.seed) } }) { Icon(Icons.Filled.Close, "Clear the search") }
                    IconButton({ filtering = true }) { Icon(Icons.Filled.Tune, "Filters and order", tint = if (filtered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            actions()
        }
        // What narrows the wall stays in sight, to be taken away with a tap.
        if (search.keywords.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Md), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            search.keywords.forEach { k -> FilterChip(true, { change { it.copy(keywords = it.keywords - k) } }, { Text("$k  ✕") }, shape = CircleShape) }
        }
    }
    if (filtering) ReaderSheet("Filters", { filtering = false }) {
        Choice("Order", Sort.entries.map { it to it.label }, search.sort) { v -> change { it.copy(sort = v, seed = if (v == Sort.Random && it.sort == v) it.seed + 1 else it.seed) } }
        Choice("Shape", Shape.entries.map { it to it.label }, search.shape) { v -> change { it.copy(shape = v) } }
        Choice("Colour", Hue.entries.map { it to it.label }, search.hue) { v -> change { it.copy(hue = v) } }
        KeywordPicker(art, search.keywords.toList(), create = false) { picked -> change { it.copy(keywords = picked.toSet()) } }
        CurodavButton("Show", { filtering = false }, Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(label: String, options: List<Pair<T, String>>, selected: T, select: (T) -> Unit) {
    Column {
        if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            options.forEach { (value, name) -> FilterChip(value == selected, { select(value) }, { Text(name) }, shape = CircleShape) }
        }
    }
}

/** Keywords as pills to pick, found by typing; with `create`, a new one can be typed in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeywordPicker(art: ArtCollection, picked: List<String>, label: String = "Keywords", create: Boolean = true, change: (List<String>) -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = art.keywords.map { it.name }
    val typed = query.trim()
    val shown = (picked + all.filter { it !in picked && it.contains(typed, true) }.take(if (typed.isEmpty()) 12 else 30))
    Column {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            if (create && typed.isNotEmpty() && all.none { it.equals(typed, true) } && picked.none { it.equals(typed, true) })
                FilterChip(false, { change(picked + typed); query = "" }, { Text("+ $typed") }, shape = CircleShape)
            shown.forEach { k -> FilterChip(k in picked, { change(if (k in picked) picked - k else picked + k) }, { Text(k) }, shape = CircleShape) }
        }
    }
}
