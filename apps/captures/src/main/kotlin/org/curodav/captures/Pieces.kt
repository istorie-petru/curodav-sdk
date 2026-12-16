package org.curodav.captures

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.composed
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.curodav.captures.data.LocalMedia
import org.curodav.captures.data.Logic
import org.curodav.design.CurodavSpacing
import org.curodav.design.curodavImageLoader
import org.curodav.design.curodavPress
import org.curodav.sdk.Capture
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.captureImageUrl
import kotlin.math.roundToInt

/** The server's pictures load through this, with the token, and stay in the phone's picture cache. */
class Pictures(val loader: ImageLoader, val client: CurodavClient) {
    /** Items whose file a phone edit replaced, uid to when: their small copies carry that in the address, so the cache fetches them again. */
    var versions by mutableStateOf(emptyMap<String, Long>())

    fun url(uid: String, width: Int) = client.captureImageUrl(uid, width, versions[uid]?.toString().orEmpty())
}

val LocalPictures = staticCompositionLocalOf<Pictures?> { null }

fun pictureLoader(context: Context, client: CurodavClient): Pictures =
    Pictures(curodavImageLoader(context, client.captureImageUrl("x", 160).substringBefore("/api/v1/"), { client.authorization }, cache = "captures"), client)

/** The grid's step of the rendition ladder for a cell this wide. */
fun ladder(px: Int) = listOf(160, 480, 960, 1600, 2400).firstOrNull { it >= px } ?: 2400

/** One cell of the server's timeline: the picture, a play mark and length for a video, a heart for a favourite. */
@Composable
fun CloudThumb(item: Capture, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val pictures = LocalPictures.current
    var width by remember { mutableStateOf(0) }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh).onSizeChanged { width = it.width }
        .curodavPress(onLongClick, onClick)) {
        if (pictures != null && width > 0) AsyncImage(pictures.url(item.uid, ladder(width)), item.name, pictures.loader,
            Modifier.fillMaxSize().then(if (selected) Modifier.padding(10.dp).clip(RoundedCornerShape(12.dp)) else Modifier), contentScale = ContentScale.Crop)
        Marks(item.video, item.duration, item.favourite, selecting, selected, item.raw)
    }
}

/** One cell of the phone's own pictures; [waiting] puts the small "not backed up yet" mark on it. */
@Composable
fun PhoneThumb(item: LocalMedia, waiting: Boolean, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val context = LocalContext.current
    var width by remember { mutableStateOf(0) }
    // A thumbnail already in memory shows in the first frame; only new ones are read, away from the main thread.
    val bitmap by produceState(Thumbnails.peek(item), item.uri, width) { if (width > 0) value = withContext(Dispatchers.IO) { Thumbnails.load(context, item, width) } ?: value }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh).onSizeChanged { width = it.width }
        .curodavPress(onLongClick, onClick)) {
        bitmap?.let { Image(it.asImageBitmap(), item.name, Modifier.fillMaxSize().then(if (selected) Modifier.padding(10.dp).clip(RoundedCornerShape(12.dp)) else Modifier),
            contentScale = ContentScale.Crop) }
        Marks(item.video, item.durationMs / 1000.0, false, selecting, selected, item.raw)
        if (waiting && !selecting) Surface(Modifier.align(Alignment.TopEnd).padding(CurodavSpacing.Xs), shape = CircleShape, color = Color(0xCCFFFFFF)) {
            Icon(Icons.Filled.CloudUpload, "Not backed up yet", Modifier.padding(3.dp).size(14.dp), tint = Color(0xFF1B1B1B))
        }
    }
}

@Composable
private fun BoxScope.Marks(video: Boolean, seconds: Double, favourite: Boolean, selecting: Boolean, selected: Boolean, raw: Boolean = false) {
    if (raw) Surface(Modifier.align(Alignment.BottomEnd).padding(CurodavSpacing.Xs), shape = RoundedCornerShape(4.dp), color = Color(0xCC000000)) {
        Text("RAW", Modifier.padding(horizontal = 4.dp), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
    if (video) Row(Modifier.align(Alignment.BottomEnd).padding(CurodavSpacing.Xs), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.PlayArrow, null, Modifier.size(16.dp), tint = Color.White)
        if (seconds > 0) Text(Logic.duration(seconds), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
    }
    if (favourite) Icon(Icons.Filled.Favorite, "Favourite", Modifier.align(Alignment.BottomStart).padding(CurodavSpacing.Xs).size(16.dp), tint = Color.White)
    if (selecting) Icon(if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle, if (selected) "Chosen" else "Not chosen",
        Modifier.align(Alignment.TopStart).padding(CurodavSpacing.Xs).size(22.dp),
        tint = if (selected) MaterialTheme.colorScheme.primary else Color.White)
}

/** Small copies of the phone's pictures and videos from Android's own thumbnail store, kept in memory while the app runs. */
object Thumbnails {
    private val memory = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun peek(item: LocalMedia): Bitmap? = memory.get("${item.hashKey}:512") ?: memory.get("${item.hashKey}:256")

    fun load(context: Context, item: LocalMedia, px: Int): Bitmap? {
        val side = if (px <= 256) 256 else 512
        val key = "${item.hashKey}:$side"
        memory.get(key)?.let { return it }
        val bitmap = runCatching {
            if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(Uri.parse(item.uri), Size(side, side), null) else old(context, item)
        }.getOrNull() ?: return null
        memory.put(key, bitmap)
        return bitmap
    }

    @Suppress("DEPRECATION")
    private fun old(context: Context, item: LocalMedia): Bitmap? =
        if (item.video) MediaStore.Video.Thumbnails.getThumbnail(context.contentResolver, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        else MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, item.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
}

/** A row of the day grid: a day's heading or one cell. */
sealed interface GridRow {
    data class Day(val day: String) : GridRow
    data class Cell<T>(val item: T, val index: Int) : GridRow
}

/** Items grouped under their day's heading; [Cell.index] is the item's place in [items], for the viewer. */
fun <T> gridRows(items: List<T>, day: (T) -> String): List<GridRow> {
    val rows = mutableListOf<GridRow>()
    var last: String? = null
    items.forEachIndexed { i, item ->
        val d = day(item)
        if (d != last) { rows += GridRow.Day(d); last = d }
        rows += GridRow.Cell(item, i)
    }
    return rows
}

/** Pinching the grid makes the cells larger or smaller; one finger still scrolls. */
fun Modifier.pinchColumns(columns: Int, set: (Int) -> Unit): Modifier = pointerInput(columns) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var zoom = 1f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                zoom *= event.calculateZoom()
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (zoom > 1.25f) set((columns - 1).coerceAtLeast(2)) else if (zoom < 0.8f) set((columns + 1).coerceAtMost(Logic.MAX_COLUMNS))
    }
}

/**
 * Choosing in a grid, shared by every grid: a drag adds the items passed over to what was chosen when it began, a heading chooses its
 * group (or lets it go when all of it is chosen already). Ids are the screen's own: uids for the server's items, addresses for the phone's.
 */
@Composable
fun <T> rememberGridChoosing(items: List<T>, chosen: List<String>, id: (T) -> String, set: (List<String>) -> Unit): GridChoosing {
    val base = remember { mutableStateOf(emptyList<String>()) }
    return GridChoosing(chosen.isNotEmpty(), range = { a, b, start ->
        if (start) base.value = chosen
        val ids = items.subList(minOf(a, b).coerceIn(0, items.size), (maxOf(a, b) + 1).coerceIn(0, items.size)).map(id)
        set((base.value + ids).distinct())
    }, group = { indexes ->
        val ids = indexes.mapNotNull { items.getOrNull(it) }.map(id)
        set(if (ids.all { it in chosen }) chosen - ids.toSet() else (chosen + ids).distinct())
    })
}

/** What a grid's selection can do beyond a tap: [range] (anchor and current item index, true on the first call of a drag) and [group] (a heading tapped). */
class GridChoosing(val selecting: Boolean, val range: (Int, Int, Boolean) -> Unit, val group: (List<Int>) -> Unit)

/** The whole timeline's months for the scrubber, newest first, and [reach] to load down to one that is not here yet. */
class GridMonths(val months: List<Pair<String, Int>>, val reach: (String) -> Unit)

/**
 * The day grid used everywhere: headings by day (by month from [Logic.MONTHLY_AT] per row, with a thinner gap), square cells, pinch
 * for density, and the scrubber on the right that shows while scrolling. [cell] draws one item; [nearEnd] asks for the next page.
 * With [choosing], a long press starts choosing and dragging chooses every item passed over; a heading tapped while choosing chooses its group.
 * With [months], the scrubber spans the whole timeline, not only what is loaded.
 */
@Composable
fun <T> DayGrid(items: List<T>, day: (T) -> String, key: (T) -> Any, columns: Int, onColumns: (Int) -> Unit, modifier: Modifier = Modifier,
                header: (@Composable () -> Unit)? = null, nearEnd: () -> Unit = {}, state: LazyGridState = rememberLazyGridState(),
                choosing: GridChoosing? = null, months: GridMonths? = null, cell: @Composable (T, Int) -> Unit) {
    val monthly = columns >= Logic.MONTHLY_AT
    val rows = remember(items, monthly) { gridRows(items) { Logic.groupKey(day(it), columns) } }
    @Suppress("UNCHECKED_CAST")
    val indexOf = remember(rows) { HashMap<Any, Int>().also { map -> rows.forEach { r -> if (r is GridRow.Cell<*>) map[key(r.item as T)] = r.index } } }
    val groups = remember(rows) {
        val out = HashMap<String, MutableList<Int>>(); var current = ""
        rows.forEach { r -> when (r) { is GridRow.Day -> current = r.day; is GridRow.Cell<*> -> out.getOrPut(current) { mutableListOf() } += r.index } }
        out
    }
    val gap = if (monthly) 1.dp else 2.dp
    LaunchedEffect(state, rows.size) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collectLatest { last -> if (last >= rows.size - columns * 6) nearEnd() }
    }
    Box(modifier.fillMaxSize().pinchColumns(columns, onColumns).then(if (choosing != null) Modifier.dragChoose(state, indexOf, choosing.range) else Modifier)) {
        LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize(), state,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(gap),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(gap)) {
            if (header != null) item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
            rows.forEach { row ->
                when (row) {
                    is GridRow.Day -> item(key = "day:${row.day}", span = { GridItemSpan(maxLineSpan) }, contentType = "day") {
                        val choose = choosing?.takeIf { it.selecting }
                        Text(Logic.groupLabel(row.day) + if (choose != null) "  ·  choose all" else "",
                            Modifier.fillMaxWidth().then(if (choose != null) Modifier.curodavPress({}, { choose.group(groups[row.day].orEmpty()) }) else Modifier)
                                .padding(start = CurodavSpacing.Md, top = CurodavSpacing.Lg, bottom = CurodavSpacing.Sm),
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                            color = if (choose != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    is GridRow.Cell<*> -> {
                        @Suppress("UNCHECKED_CAST") val value = row.item as T
                        item(key = key(value), contentType = "cell") { cell(value, row.index) }
                    }
                }
            }
        }
        Scrubber(state, rows, header != null, months)
    }
}

/**
 * Long press, then drag: every cell passed over is chosen, and the grid scrolls by itself near its top and bottom edges. A finger that
 * moves before the long press scrolls as usual. It watches the events before the cells do, so a cell's own long press is not needed.
 */
private fun Modifier.dragChoose(state: LazyGridState, indexOf: Map<Any, Int>, range: (Int, Int, Boolean) -> Unit): Modifier = composed {
    val scope = rememberCoroutineScope()
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    pointerInput(indexOf) {
        fun at(position: Offset): Int? = state.layoutInfo.visibleItemsInfo.firstOrNull { info ->
            position.x >= info.offset.x && position.x < info.offset.x + info.size.width && position.y >= info.offset.y && position.y < info.offset.y + info.size.height
        }?.let { indexOf[it.key] }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val anchor = at(down.position) ?: return@awaitEachGesture
            // Wait out the long press; moving first, or lifting, leaves the gesture to scrolling and tapping.
            var left = false
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (!left) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull { it.id == down.id }
                    left = c == null || !c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop || e.changes.count { it.pressed } > 1
                }
                true
            }
            if (ended != null) return@awaitEachGesture
            range(anchor, anchor, true)
            var last = anchor
            var pointer = down.position
            var rolling: kotlinx.coroutines.Job? = null
            fun roll() {
                rolling?.cancel()
                val speed = when { pointer.y < edge -> -(edge - pointer.y) / 3f; pointer.y > size.height - edge -> (pointer.y - (size.height - edge)) / 3f; else -> 0f }
                if (speed != 0f) rolling = scope.launch {
                    while (true) { state.scrollBy(speed); at(pointer)?.let { if (it != last) { last = it; range(anchor, it, false) } }; delay(16) }
                }
            }
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                e.changes.forEach { it.consume() }
                if (!c.pressed) break
                pointer = c.position
                at(pointer)?.let { if (it != last) { last = it; range(anchor, it, false) } }
                roll()
            }
            rolling?.cancel()
        }
    }
}

/**
 * A thin handle on the right edge: drag it to jump; a bubble names the month under it. It fades a moment after scrolling stops.
 * With [months] it spans the whole timeline: letting go on a month not loaded yet asks for it, then scrolls there when it arrives.
 */
@Composable
private fun BoxScope.Scrubber(state: LazyGridState, rows: List<GridRow>, header: Boolean, months: GridMonths?) {
    val whole = months != null && months.months.isNotEmpty()
    if (rows.size < 60 && !whole) return
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var height by remember { mutableFloatStateOf(1f) }
    var dragAt by remember { mutableFloatStateOf(0f) }
    var pending by remember { mutableStateOf<String?>(null) }
    val offset = if (header) 1 else 0
    fun rowOf(month: String): Int? = rows.indexOfFirst { it is GridRow.Day && it.day.startsWith(month) }.takeIf { it >= 0 }?.plus(offset)
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collectLatest { moving -> if (moving) shown = true else { delay(1500); if (!dragging) shown = false } }
    }
    LaunchedEffect(rows, pending) { pending?.let { m -> rowOf(m)?.let { state.scrollToItem(it); pending = null } } }
    if (!shown && !dragging) return
    val total = (rows.size + offset).coerceAtLeast(1)
    val first = state.firstVisibleItemIndex
    val currentMonth = rows.subList((first - offset).coerceIn(0, (rows.size - 1).coerceAtLeast(0)), rows.size).firstNotNullOfOrNull { r -> (r as? GridRow.Day)?.day }
        ?: rows.asReversed().firstNotNullOfOrNull { (it as? GridRow.Day)?.day }.orEmpty()
    val fraction = when {
        dragging -> dragAt
        whole -> Logic.monthFraction(months.months, currentMonth.take(7))
        else -> (first.toFloat() / total).coerceIn(0f, 1f)
    }
    val handle = 48.dp
    val density = LocalDensity.current
    val handlePx = with(density) { handle.toPx() }
    val y = (fraction * (height - handlePx)).coerceAtLeast(0f)
    val label = if (dragging && whole) Logic.monthAt(months.months, dragAt) else currentMonth
    Box(Modifier.align(Alignment.TopEnd).fillMaxHeight().width(40.dp).onSizeChanged { height = it.height.toFloat() }
        .pointerInput(rows.size, whole) {
            detectVerticalDragGestures(onDragStart = { dragging = true }, onDragCancel = { dragging = false }, onDragEnd = {
                dragging = false
                if (whole) {
                    val month = Logic.monthAt(months.months, dragAt)
                    val row = rowOf(month)
                    if (row != null) scope.launch { state.scrollToItem(row) } else { pending = month; months.reach(month) }
                }
            }) { change, _ ->
                change.consume()
                dragAt = (change.position.y / size.height).coerceIn(0f, 1f)
                if (!whole) scope.launch { state.scrollToItem((dragAt * (total - 1)).roundToInt()) }
                else rowOf(Logic.monthAt(months.months, dragAt))?.let { r -> scope.launch { state.scrollToItem(r) } }
            }
        }) {
        Box(Modifier.offset { IntOffset(0, y.roundToInt()) }.align(Alignment.TopEnd).padding(end = 4.dp).size(6.dp, handle)
            .clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.primary))
    }
    if (dragging && label.isNotEmpty()) Surface(Modifier.align(Alignment.TopEnd).offset { IntOffset(-with(density) { 52.dp.roundToPx() }, y.roundToInt()) },
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primary) {
        Text(Logic.monthLabel(label), Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
    }
}

/** The ring around a chosen cell, used by the selection bar's count. */
fun Modifier.chosen(on: Boolean, color: Color) = if (on) border(2.dp, color) else this
