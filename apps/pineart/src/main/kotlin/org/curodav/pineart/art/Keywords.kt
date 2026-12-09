package org.curodav.pineart.art

import org.curodav.design.CurodavSheet
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.BoxWithConstraints
import org.curodav.design.CurodavSwap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.text.BasicTextField
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.pineart.data.Logic
import org.curodav.pineart.shade
import org.curodav.sdk.ArtCollection
import org.curodav.sdk.Keyword

/** Keywords as a list by category, or as the graph of which go together. */
@Composable
fun KeywordsPage(state: ArtState, model: ArtViewModel, view: (String) -> Unit) {
    var graph by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        // One line, as on the feed: the two views, search and the way to a new keyword. Search takes the line when asked for.
        val close = { searching = false; query = "" }
        BackHandler(searching, close)
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(start = CurodavSpacing.Md, end = CurodavSpacing.Xs, top = CurodavSpacing.Sm, bottom = CurodavSpacing.Sm).height(48.dp)) {
            CurodavSwap(searching) { open ->
                if (open) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    Surface(Modifier.fillMaxSize().padding(end = CurodavSpacing.Sm), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close the search") }
                            BasicTextField(query, { query = it }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Find a keyword" }, singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                decorationBox = { field ->
                                    if (query.isEmpty()) Text("Find a keyword", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    field()
                                })
                            if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "Clear") }
                        }
                    }
                } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    SingleChoiceSegmentedButtonRow(Modifier.weight(1f).height(48.dp)) {
                        listOf("List", "Graph").forEachIndexed { i, name -> SegmentedButton(graph == (i == 1), { graph = i == 1 }, SegmentedButtonDefaults.itemShape(i, 2), Modifier.fillMaxHeight()) { Text(name) } }
                    }
                    IconButton({ searching = true }) { Icon(Icons.Filled.Search, "Find a keyword") }
                    IconButton({ editing = "" }) { Icon(Icons.Filled.Add, "New keyword") }
                }
            }
        }
        if (graph) GraphView(state, query.trim(), view) { editing = it } else KeywordList(state, query.trim(), view) { editing = it }
    }
    editing?.let { KeywordSheet(it, state, model) { editing = null } }
}

@Composable
private fun KeywordList(state: ArtState, query: String, view: (String) -> Unit, edit: (String) -> Unit) {
    val counts = remember(state.art, state.nsfw) {
        Logic.visible(state.art.items, state.art.keywords, state.nsfw).flatMap { it.tags }.groupingBy { it.lowercase() }.eachCount()
    }
    val order = state.art.categories.map { it.name.lowercase() }
    val groups = state.art.keywords.filter { it.name.contains(query, true) }
        .sortedWith(compareByDescending<Keyword> { counts[it.name.lowercase()] ?: 0 }.thenBy { it.name.lowercase() })
        .groupBy { it.category }.toList().sortedBy { (category, _) -> order.indexOf(category.lowercase()).let { if (it < 0) Int.MAX_VALUE else it } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = CurodavSpacing.Xl * 2)) {
        if (state.art.keywords.isEmpty()) item { CurodavEmpty("No keywords yet", Modifier.fillMaxWidth()) }
        else if (groups.isEmpty()) item { CurodavEmpty("No keyword matches", Modifier.fillMaxWidth()) }
        groups.forEach { (category, keywords) ->
            item(key = "c:$category") { Label(category.ifBlank { "No category" }) }
            items(keywords, key = { it.name }) { k ->
                Row(Modifier.fillMaxWidth().clickable { view(k.name) }.padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(shade(k.category, state.art.categories)))
                    Text(k.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    if (k.sensitive) Text("NSFW", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    if (k.link_url.isNotEmpty()) Icon(Icons.Filled.Link, "Has a link", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${counts[k.name.lowercase()] ?: 0}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton({ edit(k.name) }) { Icon(Icons.Filled.MoreVert, "Edit ${k.name}") }
                }
            }
        }
    }
}

/** The graph, drawn as a tree: drag to move about, tap a keyword to light what it goes with. */
@Composable
private fun GraphView(state: ArtState, query: String, view: (String) -> Unit, edit: (String) -> Unit) {
    val drawn by produceState<Pair<Logic.Graph, Logic.Tree>?>(null, state.art, state.nsfw) {
        value = withContext(Dispatchers.Default) {
            val graph = Logic.graph(state.art, Logic.visible(state.art.items, state.art.keywords, state.nsfw))
            graph to Logic.tree(graph)
        }
    }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    // Where the tree's corner sits on the screen; not set until the screen's size is known.
    var panX by rememberSaveable { mutableFloatStateOf(Float.NaN) }
    var panY by rememberSaveable { mutableFloatStateOf(Float.NaN) }
    var picked by rememberSaveable { mutableStateOf("") }
    val (graph, tree) = drawn ?: return
    if (graph.nodes.isEmpty()) return CurodavEmpty("Keywords that pictures share show here", Modifier.fillMaxSize())
    val measure = rememberTextMeasurer()
    val ink = MaterialTheme.colorScheme.onSurface
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val page = MaterialTheme.colorScheme.background
    // A search lights what it matches; a single match counts as picked, so its neighbours and its card show.
    val matched = if (query.isEmpty()) emptySet() else graph.nodes.indices.filter { graph.nodes[it].name.contains(query, true) }.toSet()
    val chosen = if (query.isEmpty()) graph.nodes.indexOfFirst { it.name == picked } else matched.singleOrNull() ?: matched.firstOrNull { graph.nodes[it].name == picked } ?: -1
    val most = graph.nodes.maxOf { it.count }.coerceAtLeast(1)
    val places = tree.places
    val density = LocalDensity.current.density
    fun radius(i: Int) = 11f + 15f * sqrt(graph.nodes[i].count.toFloat() / most)
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val right = places.maxOf { it.first }; val bottom = places.maxOf { it.second }
        // The screen starts on the top of the largest tree.
        val first = graph.nodes.indices.firstOrNull { tree.parents[it] < 0 } ?: 0
        if (panX.isNaN()) { panX = width / 2 - places[first].first * density; panY = 56 * density - places[first].second * density }
        fun at(i: Int) = Offset(panX + places[i].first * density * zoom, panY + places[i].second * density * zoom)
        // Some of the tree always stays on the screen.
        fun move(x: Float, y: Float) {
            panX = x.coerceIn(width / 2 - right * density * zoom, width / 2)
            panY = y.coerceIn(height / 2 - bottom * density * zoom, height / 2)
        }
        // A single search result is brought to the middle.
        LaunchedEffect(matched.singleOrNull(), query) { matched.singleOrNull()?.let { move(width / 2 - places[it].first * density * zoom, height / 3 - places[it].second * density * zoom) } }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Graph of ${graph.nodes.size} keywords; the list view names them all" }
            .pointerInput(graph, width, height) {
                detectTransformGestures { centre, pan, by, _ ->
                    // Moving is the point; a pinch only nudges the size, around the fingers.
                    val next = (zoom * by).coerceIn(0.75f, 1.25f)
                    val ratio = next / zoom
                    zoom = next
                    move(centre.x - (centre.x - panX) * ratio + pan.x, centre.y - (centre.y - panY) * ratio + pan.y)
                }
            }
            .pointerInput(graph) {
                detectTapGestures { where ->
                    val near = places.indices.minByOrNull { (at(it) - where).getDistanceSquared() }
                    picked = near?.takeIf { (at(it) - where).getDistance() < maxOf(radius(it) * density * zoom, 28.dp.toPx()) }?.let { graph.nodes[it].name }.orEmpty()
                }
            }) {
            val lit = if (chosen < 0) matched else graph.edges.filter { it.a == chosen || it.b == chosen }.flatMap { listOf(it.a, it.b) }.toSet() + chosen
            // With a pick or a search, everything else steps back.
            val focused = chosen >= 0 || query.isNotEmpty()
            fun r(i: Int) = radius(i) * density * zoom
            fun branch(a: Int, b: Int, colour: Color, thick: Float) {
                val from = at(a) + Offset(0f, r(a)); val to = at(b) - Offset(0f, r(b))
                val middle = from.y + minOf((to.y - from.y) / 2, 56 * density * zoom)
                drawPath(Path().apply { moveTo(from.x, from.y); cubicTo(from.x, middle, to.x, from.y + (middle - from.y) * 0.4f, to.x, to.y) }, colour, style = Stroke(thick))
            }
            fun hot(child: Int) = child == chosen || tree.parents[child] == chosen && chosen >= 0
            // The picked keyword's lines go on top. Colours are solid, so shared stretches don't darken.
            tree.parents.indices.sortedBy { hot(it) }.forEach { child ->
                val parent = tree.parents[child]
                if (parent < 0) return@forEach
                val colour = if (hot(child)) lerp(page, accent, 0.55f) else lerp(page, soft, if (focused) 0.12f else 0.32f)
                val thick = (if (hot(child)) 2f else 1.5f) * density
                val trunk = tree.trunks[child] ?: return@forEach branch(parent, child, colour, thick)
                // Stacked leaves branch off a line between their columns, so no line runs through another keyword.
                val down = panX + trunk * density * zoom
                val leaf = at(child)
                val side = if (leaf.x < down) 1f else -1f
                val from = at(parent) + Offset(0f, r(parent))
                val join = leaf.y - minOf(LEAF_TURN * density * zoom, leaf.y - from.y)
                val head = minOf(join, at(parent).y + (Logic.LEVEL - LEAF_HEAD) * density * zoom)
                drawPath(Path().apply {
                    moveTo(from.x, from.y); cubicTo(from.x, (from.y + head) / 2, down, (from.y + head) / 2, down, head)
                    lineTo(down, join); quadraticTo(down, leaf.y, leaf.x + side * r(child), leaf.y)
                }, colour, style = Stroke(thick))
            }
            // The links the tree leaves out appear for the picked keyword only.
            if (chosen >= 0) graph.edges.filter { (it.a == chosen || it.b == chosen) && tree.parents[it.a] != it.b && tree.parents[it.b] != it.a }.forEach {
                drawLine(accent.copy(alpha = 0.28f), at(it.a), at(it.b), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())))
            }
            graph.nodes.forEachIndexed { i, n ->
                val centre = at(i)
                // What is off the screen is not drawn.
                if (centre.x < -SLOT_PX * density || centre.x > size.width + SLOT_PX * density || centre.y < -SLOT_PX * density || centre.y > size.height + SLOT_PX * density) return@forEachIndexed
                val faded = focused && i !in lit
                val colour = shade(n.category, state.art.categories)
                if (i == chosen) drawCircle(colour.copy(alpha = 0.16f), r(i) + 8.dp.toPx(), centre)
                // A backing in the page's colour keeps lines from showing through a faded dot.
                drawCircle(page, r(i), centre)
                drawCircle(colour.copy(alpha = if (faded) 0.3f else 1f), r(i), centre)
                val text = measure.measure(n.name, TextStyle(fontSize = 12.sp * zoom, color = if (i == chosen) ink else soft.copy(alpha = if (faded) 0.35f else 1f),
                    fontWeight = if (i == chosen) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center),
                    overflow = TextOverflow.Ellipsis, maxLines = 2, constraints = Constraints(maxWidth = ((Logic.SLOT - 8) * density * zoom).toInt()))
                val under = centre + Offset(-text.size.width / 2f, r(i) + 3.dp.toPx())
                drawRect(page.copy(alpha = 0.85f), under, Size(text.size.width.toFloat(), text.size.height.toFloat()))
                drawText(text, topLeft = under)
            }
        }
        if (chosen >= 0) {
            val node = graph.nodes[chosen]
            Surface(Modifier.align(Alignment.BottomCenter).padding(CurodavSpacing.Md).fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 4.dp) {
                Row(Modifier.padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(shade(node.category, state.art.categories)))
                    Text("${node.name} · ${node.count}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    TextButton({ view(node.name) }) { Text("View") }
                    TextButton({ edit(node.name) }) { Text("Edit", color = soft) }
                }
            }
        }
    }
}

/** Where a leaf's line leaves its trunk (above the leaf), and where the trunk starts (above the first row), in dp. */
private const val LEAF_TURN = 22f
private const val LEAF_HEAD = 34f

/** How far beyond the screen a keyword may sit and still be drawn, in dp. */
private const val SLOT_PX = 104f

/** A keyword's name, category, NSFW mark and link; joining it with another, or removing it. */
@Composable
private fun KeywordSheet(name: String, state: ArtState, model: ArtViewModel, close: () -> Unit) {
    val old = state.art.keywords.firstOrNull { it.name == name }
    var new by remember { mutableStateOf(name) }
    var category by remember { mutableStateOf(old?.category.orEmpty()) }
    var sensitive by remember { mutableStateOf(old?.sensitive == true) }
    var link by remember { mutableStateOf(old?.link_url.orEmpty()) }
    var joining by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    CurodavSheet(if (name.isEmpty()) "New keyword" else name, close) {
        if (joining) {
            Text("Pictures and boards move to the keyword you pick.")
            KeywordPicker(ArtCollection(keywords = state.art.keywords.filter { it.name != name }), emptyList(), "Join with", create = false) { picked ->
                picked.lastOrNull()?.let { model.mergeKeyword(name, it); close() }
            }
        } else {
            OutlinedTextField(new, { new = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            Choice("Category", listOf("" to "None") + state.art.categories.map { it.name to it.name }, category) { category = it }
            CurodavSwitchRow("NSFW", sensitive, { sensitive = it }, "Its pictures show only in NSFW mode")
            if (state.art.categories.firstOrNull { it.name == category }?.links_enabled == true || link.isNotEmpty())
                OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), label = { Text("Link") }, singleLine = true)
            webAddress(old?.link_url.orEmpty())?.let { address ->
                TextButton({ runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(address))) } }) { Text("Open the link") }
            }
            CurodavButton("Save", {
                if (name.isEmpty()) model.saveKeyword(new.trim(), new.trim(), category, sensitive, link.trim()) else model.saveKeyword(name, new.trim(), category, sensitive, link.trim())
                close()
            }, Modifier.fillMaxWidth(), enabled = new.isNotBlank() && '/' !in new)
            if (name.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                TextButton({ joining = true }) { Text("Join with another") }
                TextButton({ model.deleteKeywords(listOf(name)); close() }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
