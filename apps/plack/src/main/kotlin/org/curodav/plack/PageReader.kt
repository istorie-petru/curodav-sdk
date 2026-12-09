package org.curodav.plack

import org.curodav.design.ReaderWindow
import org.curodav.design.ReaderTop
import org.curodav.design.ReaderBottom
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavChoices
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.util.LruCache
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SwipeLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.curodav.design.CurodavMoreOptions
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavError
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.ReaderColors
import org.curodav.plack.reader.Comic
import org.curodav.plack.reader.PageCfi
import org.curodav.plack.reader.Trim

/** A book made of page pictures: a comic archive or a PDF. */
private interface Pages : AutoCloseable {
    val count: Int
    fun picture(index: Int, width: Int): Bitmap?
    /** Width over height, known without drawing the page, so a strip does not jump while pages arrive. */
    fun ratio(index: Int): Float
}

private class ComicPages(file: java.io.File) : Pages {
    private val comic = Comic(file)
    override val count = comic.pages.size
    private var closed = false
    override fun picture(index: Int, width: Int): Bitmap? {
        val bytes = synchronized(this) { if (closed) return null else comic.read(index) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        // Twice the screen is enough to zoom into; very tall strips are also kept within memory.
        while (bounds.outWidth / (sample * 2) >= width * 2 || (bounds.outWidth.toLong() / sample) * (bounds.outHeight / sample) > 16_000_000) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    override fun ratio(index: Int): Float {
        val bytes = synchronized(this) { if (closed) return 0.7f else comic.read(index) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return if (bounds.outWidth > 0 && bounds.outHeight > 0) bounds.outWidth.toFloat() / bounds.outHeight else 0.7f
    }
    @Synchronized
    override fun close() { closed = true; comic.close() }
}

/** Android's PDF renderer draws one page at a time, so every use goes through one lock. */
private class PdfPages(file: java.io.File) : Pages {
    private val renderer = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
    private var closed = false
    override val count = renderer.pageCount

    @Synchronized
    override fun picture(index: Int, width: Int): Bitmap? = if (closed) null else renderer.openPage(index).use { page ->
        val wide = width.coerceIn(1, 2600)
        val tall = (wide.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, wide * 4)
        Bitmap.createBitmap(wide, tall, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
    }

    @Synchronized
    override fun ratio(index: Int): Float = if (closed) 0.7f else renderer.openPage(index).use { it.width.toFloat() / it.height.coerceAtLeast(1) }

    @Synchronized
    override fun close() { if (!closed) { closed = true; renderer.close() } }
}

/** Cuts the plain border off a page. */
private fun cropped(source: Bitmap): Bitmap {
    val row = IntArray(source.width)
    val column = IntArray(source.height)
    val box = Trim.content(source.width, source.height,
        { y -> source.getPixels(row, 0, source.width, 0, y, source.width, 1); row },
        { x -> source.getPixels(column, 0, 1, x, 0, 1, source.height); column })
    return if (box.width == source.width && box.height == source.height) source else Bitmap.createBitmap(source, box.left, box.top, box.width, box.height)
}

/** Drawn pages kept in memory, so turning back and forth shows a page at once instead of drawing it again. */
private class PageCache(val pages: Pages) {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 4).coerceAtMost(192L shl 20).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val ratios = java.util.concurrent.ConcurrentHashMap<Int, Float>()
    private fun key(index: Int, width: Int, crop: Boolean) = "$index:$width:$crop"
    fun cached(index: Int, width: Int, crop: Boolean): Bitmap? = cache.get(key(index, width, crop))
    fun load(index: Int, width: Int, crop: Boolean): Bitmap? = cached(index, width, crop) ?: runCatching { pages.picture(index, width)?.let { if (crop) cropped(it) else it } }.getOrNull()
        ?.also { cache.put(key(index, width, crop), it); ratios[index] = it.width.toFloat() / it.height }
    fun ratio(index: Int): Float = ratios.getOrPut(index) { runCatching { pages.ratio(index) }.getOrDefault(0.7f) }
}

private val MODES = listOf("rtl" to "Right to left", "ltr" to "Left to right", "vertical" to "Vertical pages", "webtoon" to "Long strip", "gaps" to "Strip with gaps")
private val SCALES = listOf("screen" to "Fit screen", "width" to "Fit width", "height" to "Fit height")

private enum class PageSheet { Mode, Scale, Settings }

/** The comic and PDF reader: a page alone on the screen, tap zones, and controls that come with a tap in the middle. */
@Composable
fun PageReader(host: ReaderHost) {
    val opened = remember(host.book.file) { runCatching<Pages> { if (host.book.format == "PDF") PdfPages(host.book.file) else ComicPages(host.book.file) } }
    val pages = opened.getOrNull()
    if (pages == null || pages.count == 0) return Box(Modifier.fillMaxSize()) { CurodavError("This file cannot be opened", onRetry = host.close) }
    DisposableEffect(pages) { onDispose { pages.close() } }
    val cache = remember(pages) { PageCache(pages) }

    val prefs = rememberComicPrefs()
    val p = prefs.value
    val item = host.book.item
    val pdf = host.book.format == "PDF"
    val modeKey = item.series.ifBlank { item.uid }
    // Manga reads right to left and a PDF scrolls, unless chosen otherwise for this series.
    val mode = p.modes[modeKey] ?: when { pdf -> "gaps"; item.type == "manga" -> "rtl"; else -> "ltr" }
    val strip = mode == "webtoon" || mode == "gaps"
    val start = remember { (host.book.reading.place?.cfi?.let { PageCfi.page(it) } ?: 0).coerceIn(0, pages.count - 1) }
    var current by remember { mutableIntStateOf(start) }
    var wanted by remember { mutableStateOf<Int?>(null) }
    var turned by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<PageSheet?>(null) }
    var citing by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<(Boolean) -> Unit>({}) }
    val scope = rememberCoroutineScope()

    // Opening where it was left is not reading; only a page turn is a new place.
    LaunchedEffect(current) {
        if (current != start) turned = true
        if (turned) host.moved(PageCfi.write(current), if (pages.count <= 1) 1.0 else current.toDouble() / (pages.count - 1))
    }
    LaunchedEffect(host.jump) { host.jump?.let { wanted = (PageCfi.page(it.cfi) ?: 0).coerceIn(0, pages.count - 1); host.jumped() } }

    ReaderWindow(chrome, p.keepOn, -1f, lightPage = false, p.volumeKeys) { step(it) }
    BackHandler(enabled = chrome) { chrome = false }

    val backdrop = ReaderColors.backdrops[p.background] ?: ReaderColors.backdrops.getValue("black")
    BoxWithConstraints(Modifier.fillMaxSize().background(backdrop)) {
        val width = with(LocalDensity.current) { maxWidth.roundToPx() }
        val height = with(LocalDensity.current) { maxHeight.roundToPx() }
        DrawAhead(cache, current, width, p.crop)
        key(mode) {
            if (strip) {
                val list = rememberLazyListState(current)
                LaunchedEffect(list) {
                    // The page that fills most of the upper screen is the one being read; the very end counts as the last.
                    snapshotFlow {
                        val info = list.layoutInfo
                        if (!list.canScrollForward) pages.count - 1
                        else info.visibleItemsInfo.lastOrNull { it.offset <= info.viewportEndOffset / 3 }?.index ?: list.firstVisibleItemIndex
                    }.collect { current = it.coerceAtMost(pages.count - 1) }
                }
                LaunchedEffect(wanted) { wanted?.let { list.scrollToItem(it); wanted = null } }
                step = { forward -> scope.launch { list.animateScrollBy((if (forward) 1 else -1) * height * 0.75f) } }
                ZoomStrip({ at -> at.y < height * 0.3f || at.y > height * 0.7f }, { at -> when { at.y < height * 0.3f -> step(false); at.y > height * 0.7f -> step(true); else -> chrome = !chrome } }) {
                    LazyColumn(state = list, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (mode == "gaps") CurodavSpacing.Sm else 0.dp)) {
                        items(pages.count) { StripPage(cache, it, width, p.crop) }
                        host.next?.let { next -> item { NextVolume(next.title) { host.open(next) } } }
                    }
                }
            } else {
                val extra = if (host.next != null) 1 else 0
                val pager = rememberPagerState(current) { pages.count + extra }
                LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { current = it.coerceAtMost(pages.count - 1) } }
                LaunchedEffect(wanted) { wanted?.let { pager.scrollToPage(it); wanted = null } }
                step = { forward -> scope.launch { pager.animateScrollToPage((pager.currentPage + if (forward) 1 else -1).coerceIn(0, pager.pageCount - 1)) } }
                val page: @Composable (Int) -> Unit = { index ->
                    if (index >= pages.count) host.next?.let { next -> NextVolume(next.title) { host.open(next) } }
                    else ZoomPage(cache, index, width, p.scale, p.crop, mode, pdf) { at ->
                        val across = at.x / width; val down = at.y / height
                        when {
                            mode == "vertical" && down < 0.3f -> step(false)
                            mode == "vertical" && down > 0.7f -> step(true)
                            mode != "vertical" && across < 0.3f -> step(mode == "rtl")
                            mode != "vertical" && across > 0.7f -> step(mode != "rtl")
                            else -> chrome = !chrome
                        }
                    }
                }
                // A short, slow drag of a third of the page also turns it, as e-readers do; a flick always does.
                val fling = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = 0.3f)
                if (mode == "vertical") VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, flingBehavior = fling) { page(it) }
                else HorizontalPager(pager, Modifier.fillMaxSize(), reverseLayout = mode == "rtl", beyondViewportPageCount = 1, flingBehavior = fling) { page(it) }
            }
        }
        if (p.pageNumber && !chrome) Text("${current + 1} / ${pages.count}", Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(CurodavSpacing.Xs).background(ReaderColors.scrim, MaterialTheme.shapes.small).padding(horizontal = CurodavSpacing.Sm),
            color = ReaderColors.onScrim, style = MaterialTheme.typography.labelSmall)
        ReaderTop(chrome, item.title, listOf(item.series, item.volume.takeIf { it.isNotBlank() }?.let { "Volume $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "), host.close) {
            if (pdf) IconButton(onClick = { citing = true }) { Icon(Icons.Filled.FormatQuote, "Copy page citation") }
        }
        ReaderBottom(chrome) {
            var dragged by remember { mutableFloatStateOf(-1f) }
            val at = if (dragged >= 0) dragged else current.toFloat()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                // Right to left reading runs the slider the same way.
                CompositionLocalProvider(LocalLayoutDirection provides if (mode == "rtl") LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                        Text("${at.toInt() + 1}", style = MaterialTheme.typography.labelSmall)
                        Slider(at, { dragged = it }, Modifier.weight(1f), valueRange = 0f..(pages.count - 1).coerceAtLeast(1).toFloat(),
                            onValueChangeFinished = { wanted = (dragged + 0.5f).toInt().coerceIn(0, pages.count - 1); dragged = -1f })
                        Text("${pages.count}", style = MaterialTheme.typography.labelSmall)
                    }
                }
                host.next?.let { next -> IconButton(onClick = { host.open(next) }) { Icon(Icons.Filled.SkipNext, "Next volume") } }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = { sheet = PageSheet.Mode }) { Icon(Icons.Filled.SwipeLeft, "Reading mode") }
                IconButton(onClick = { sheet = PageSheet.Scale }, enabled = !strip) { Icon(Icons.Filled.AspectRatio, "Page size") }
                IconButton(onClick = { prefs.value = p.copy(crop = !p.crop) }) { Icon(Icons.Filled.Crop, if (p.crop) "Show borders" else "Cut borders", tint = if (p.crop) MaterialTheme.colorScheme.inversePrimary else ReaderColors.onScrim) }
                IconButton(onClick = { sheet = PageSheet.Settings }) { Icon(Icons.Filled.Settings, "Reader settings") }
            }
        }
    }
    // The page offered is the file's own page number; the printed one can be typed over it.
    if (citing) CiteSheet(host.citation, "", page = "${current + 1}", chapter = "", onDismiss = { citing = false }) { citing = false; host.say("Citation copied") }
    when (sheet) {
        PageSheet.Mode -> CurodavSheet("Reading mode", { sheet = null }) { CurodavChoices("For this series", MODES, mode) { prefs.value = p.copy(modes = p.modes + (modeKey to it)); sheet = null } }
        PageSheet.Scale -> CurodavSheet("Page size", { sheet = null }) { CurodavChoices("Each page", SCALES, p.scale) { prefs.value = p.copy(scale = it); sheet = null } }
        PageSheet.Settings -> CurodavSheet("Reader", { sheet = null }) {
            CurodavChoices("Background", listOf("black" to "Black", "gray" to "Gray", "white" to "White"), p.background) { prefs.value = p.copy(background = it) }
            CurodavSwitchRow("Page number", p.pageNumber, { prefs.value = p.copy(pageNumber = it) })
            CurodavMoreOptions {
                CurodavSwitchRow("Cut borders", p.crop, { prefs.value = p.copy(crop = it) })
                CurodavSwitchRow("Volume keys turn pages", p.volumeKeys, { prefs.value = p.copy(volumeKeys = it) })
                CurodavSwitchRow("Keep the screen on", p.keepOn, { prefs.value = p.copy(keepOn = it) })
            }
        }
        null -> Unit
    }
}

@Composable
private fun NextVolume(title: String, onOpen: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(0.8f), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md),
            modifier = Modifier.background(ReaderColors.scrim, MaterialTheme.shapes.large).padding(CurodavSpacing.Xl)) {
            Text("Next volume", color = ReaderColors.onScrim, style = MaterialTheme.typography.bodySmall)
            Text(title, color = ReaderColors.onScrim, style = MaterialTheme.typography.titleMedium)
            CurodavButton("Read", onOpen)
        }
    }
}

@Composable
private fun rememberPicture(cache: PageCache, index: Int, width: Int, crop: Boolean): Bitmap? {
    val picture by produceState(cache.cached(index, width, crop), cache, index, width, crop) {
        if (value == null) value = withContext(Dispatchers.IO) { cache.load(index, width, crop) }
    }
    return picture
}

/** The pages around the one being read are drawn ahead, after it, so a turn shows a finished page. */
@Composable
private fun DrawAhead(cache: PageCache, current: Int, width: Int, crop: Boolean) {
    LaunchedEffect(cache, current, width, crop) {
        kotlinx.coroutines.delay(120)
        withContext(Dispatchers.IO) { listOf(current + 1, current - 1, current + 2).filter { it in 0 until cache.pages.count }.forEach { cache.load(it, width, crop) } }
    }
}

/**
 * Taps that do not wait: a tap where [instant] is true acts on lifting the finger; elsewhere a second tap within the
 * double-tap time zooms, and a single one acts after it. A drag is never a tap.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.zoneTaps(instant: (Offset) -> Boolean, onTap: (Offset) -> Unit, onDoubleTap: (Offset) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
        if (instant(down.position)) { onTap(up.position); return@awaitEachGesture }
        val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown(requireUnconsumed = false) }
        if (second == null) onTap(up.position)
        else if (waitForUpOrCancellation() != null) onDoubleTap(second.position)
    }
}

@Composable
private fun StripPage(cache: PageCache, index: Int, width: Int, crop: Boolean) {
    val picture = rememberPicture(cache, index, width, crop)
    val ratio = picture?.let { it.width.toFloat() / it.height } ?: remember(cache, index) { cache.ratio(index) }
    Box(Modifier.fillMaxWidth().aspectRatio(ratio)) {
        if (picture != null) {
            val image = remember(picture) { picture.asImageBitmap() }
            androidx.compose.foundation.Image(image, "Page ${index + 1}", Modifier.fillMaxSize())
        }
    }
}

/**
 * One page of a pager: pinch or double tap to zoom, drag to move. A drag that runs along the pager's direction turns
 * the page unless the page itself can still move that way; a drag across it moves the page.
 */
@Composable
private fun ZoomPage(cache: PageCache, index: Int, width: Int, scale: String, crop: Boolean, mode: String, sharpen: Boolean, onTap: (Offset) -> Unit) {
    val base = rememberPicture(cache, index, width, crop)
    if (base == null) { Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = onTap) }); return }
    val tap by rememberUpdatedState(onTap)
    val vertical = mode == "vertical"
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
        val fit = minOf(boxW / base.width, boxH / base.height)
        val rest = when (scale) { "width" -> boxW / base.width / fit; "height" -> boxH / base.height / fit; else -> 1f }
        var zoom by remember(rest, index) { mutableFloatStateOf(rest) }
        fun limit(o: Offset, z: Float): Offset {
            val x = ((base.width * fit * z - boxW) / 2).coerceAtLeast(0f); val y = ((base.height * fit * z - boxH) / 2).coerceAtLeast(0f)
            return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y))
        }
        // A page larger than the screen starts at the top, on the side reading starts from.
        var shift by remember(rest, index, mode) { mutableStateOf(limit(Offset(if (mode == "rtl") -boxW * 8 else boxW * 8, boxH * 8), rest)) }
        // A zoomed PDF page is drawn again sharper; the plain one is shown until it is ready.
        val sharp = if (sharpen && zoom > rest * 1.4f) rememberPicture(cache, index, (width * 2.2f).toInt(), crop) else null
        val image = remember(sharp ?: base) { (sharp ?: base).asImageBitmap() }
        Canvas(Modifier.fillMaxSize()
            .pointerInput(rest, index, mode) {
                zoneTaps({ at -> if (vertical) at.y < boxH * 0.3f || at.y > boxH * 0.7f else at.x < boxW * 0.3f || at.x > boxW * 0.7f }, { tap(it) }) { at ->
                    if (zoom > rest * 1.01f) { zoom = rest; shift = limit(shift, rest) }
                    else { val next = rest * 2.5f; val centre = Offset(boxW / 2, boxH / 2); shift = limit((shift - (at - centre)) * 2.5f + (at - centre), next); zoom = next }
                }
            }
            .pointerInput(rest, index, mode) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var owner = 0 // 0 not decided, 1 the page moves, 2 the pager turns
                    var travelled = Offset.Zero
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1) {
                            owner = 1
                            val nextZoom = (zoom * event.calculateZoom()).coerceIn(rest, rest * 5)
                            shift = limit(shift * (nextZoom / zoom) + event.calculatePan(), nextZoom); zoom = nextZoom
                        } else {
                            val pan = event.calculatePan()
                            if (owner == 0) {
                                travelled += pan
                                if (travelled.getDistance() > viewConfiguration.touchSlop) {
                                    val along = if (vertical) travelled.y else travelled.x
                                    val across = if (vertical) travelled.x else travelled.y
                                    val tried = limit(shift + travelled, zoom)
                                    val pageMovesAlong = if (vertical) tried.y != shift.y else tried.x != shift.x
                                    owner = if (kotlin.math.abs(along) >= kotlin.math.abs(across) && !pageMovesAlong) 2 else 1
                                    if (owner == 1) shift = tried
                                }
                            } else if (owner == 1) shift = limit(shift + pan, zoom)
                        }
                        // What the page does not use is left for the pager.
                        if (owner == 1) event.changes.filter { it.positionChanged() }.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }) {
            val w = base.width * fit * zoom; val h = base.height * fit * zoom
            drawImage(image, dstOffset = IntOffset(((boxW - w) / 2 + shift.x).toInt(), ((boxH - h) / 2 + shift.y).toInt()), dstSize = IntSize(w.toInt(), h.toInt()),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
        }
    }
}

/** A strip zooms as a whole: pinch or double tap, drag sideways while zoomed; up and down keeps scrolling. */
@Composable
private fun ZoomStrip(edge: (Offset) -> Boolean, onTap: (Offset) -> Unit, content: @Composable () -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableFloatStateOf(0f) }
    val tap by rememberUpdatedState(onTap)
    val isEdge by rememberUpdatedState(edge)
    Box(Modifier.fillMaxSize().clipToBounds()
        .pointerInput(Unit) { zoneTaps({ isEdge(it) }, { tap(it) }) { zoom = if (zoom > 1.01f) 1f else 2f; shift = 0f } }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    val fingers = event.changes.count { it.pressed }
                    if (fingers > 1 || zoom > 1f) {
                        if (fingers > 1) zoom = (zoom * event.calculateZoom()).coerceIn(1f, 4f)
                        val room = size.width * (zoom - 1) / 2
                        shift = (shift + event.calculatePan().x).coerceIn(-room, room)
                        if (fingers > 1) event.changes.filter { it.positionChanged() }.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }) {
        Box(Modifier.fillMaxSize().graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = shift)) { content() }
    }
}
