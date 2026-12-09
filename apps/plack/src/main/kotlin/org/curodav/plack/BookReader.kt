package org.curodav.plack

import org.curodav.design.ReaderWindow
import org.curodav.design.ReaderTop
import org.curodav.design.ReaderBottom
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavChoices
import org.curodav.design.CurodavSearchBar
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AlignmentSpan
import android.text.style.BulletSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.curodav.design.CurodavMoreOptions
import org.curodav.design.CurodavError
import org.curodav.design.CurodavLoading
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.HighlightColors
import org.curodav.design.ReaderColors
import org.curodav.plack.reader.Book
import org.curodav.plack.reader.Cfi
import org.curodav.plack.reader.Mark
import org.curodav.plack.reader.SectionText
import org.curodav.plack.reader.TocEntry
import org.curodav.sdk.Highlight
import org.w3c.dom.Document

/** Where to open: a part, and what to look for in it. `turned` says the reader chose it, so it counts as a new place. */
private data class Goal(
    val section: Int, val cfi: String? = null, val anchor: String = "", val quote: String = "", val at: Int? = null,
    val within: Double = 0.0, val atEnd: Boolean = false, val turned: Boolean = true, val turn: Int = 0,
)

private class Loaded(val goal: Goal, val section: Book.Section, val document: Document, val text: SectionText, val styled: SpannableStringBuilder, val target: Int)

private data class Where(val at: Int = 0, val page: Int = 1, val pages: Int = 1)

private data class Hit(val section: Int, val at: Int, val before: String, val match: String, val after: String)

private enum class Sheet { Contents, Settings, Search }

@Composable
fun BookReader(host: ReaderHost) {
    val opened = remember(host.book.file) { runCatching { Book.open(host.book.file, host.book.format) } }
    val book = opened.getOrNull() ?: return Box(Modifier.fillMaxSize()) {
        CurodavError(opened.exceptionOrNull()?.message ?: "The book cannot be opened", onRetry = host.close)
    }
    DisposableEffect(book) { onDispose { runCatching { book.close() } } }
    Reading(host, book)
}

private fun goalFor(book: Book, cfi: String, fraction: Double, turned: Boolean): Goal {
    val parsed = if (book.sharesPlaces) Cfi.parse(cfi) else null
    if (parsed != null && parsed.spineIndex in book.sections.indices) return Goal(parsed.spineIndex, cfi, turned = turned)
    val (section, within) = book.locate(fraction)
    return Goal(section, within = within, turned = turned)
}

@Composable
private fun Reading(host: ReaderHost, book: Book) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val prefs = rememberBookPrefs()
    val p = prefs.value
    var turns by remember { mutableIntStateOf(0) }
    var goal by remember { mutableStateOf(host.book.reading.place.let { goalFor(book, it?.cfi.orEmpty(), it?.fraction ?: 0.0, turned = false) }) }
    var loaded by remember { mutableStateOf<Loaded?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var where by remember { mutableStateOf(Where()) }
    var chrome by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var query by remember { mutableStateOf("") }
    var tapped by remember { mutableStateOf<Highlight?>(null) }
    var noting by remember { mutableStateOf<Triple<String, Int, Int>?>(null) }
    var citing by remember { mutableStateOf<String?>(null) }
    var looking by remember { mutableStateOf<String?>(null) }
    var view by remember { mutableStateOf<PageView?>(null) }
    val contents by produceState(emptyList<TocEntry>(), book) { value = withContext(Dispatchers.Default) { runCatching { book.contents() }.getOrDefault(emptyList()) } }

    val page = ReaderColors.pages[p.theme]
    val paper = page?.first ?: MaterialTheme.colorScheme.background
    val ink = page?.second ?: MaterialTheme.colorScheme.onBackground
    val link = MaterialTheme.colorScheme.primary.toArgb()

    fun go(next: Goal) { turns++; goal = next.copy(turn = turns) }
    fun goSection(index: Int, atEnd: Boolean = false) { if (index in book.sections.indices) go(Goal(index, atEnd = atEnd)) }

    LaunchedEffect(host.jump) { host.jump?.let { go(goalFor(book, it.cfi, it.fraction, turned = false)); host.jumped() } }
    LaunchedEffect(goal) {
        failed = null
        try {
            loaded = withContext(Dispatchers.Default) {
                val section = book.sections[goal.section]
                val document = book.document(section)
                val text = SectionText.of(document, section.path, book)
                val target = goal.at
                    ?: goal.cfi?.let { Cfi.parse(it) }?.let { text.range(document, it)?.first }
                    ?: goal.anchor.takeIf { it.isNotEmpty() }?.let { text.anchors[it] }
                    ?: goal.quote.takeIf { it.isNotEmpty() }?.let { text.find(it)?.first }
                    ?: if (goal.atEnd) text.text.length else (goal.within * text.text.length).toInt()
                Loaded(goal, section, document, text, style(context, book, text, link), target)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            failed = e.message ?: "This page cannot be shown"
        }
    }

    val shown = loaded
    val length = shown?.text?.text?.length?.coerceAtLeast(1) ?: 1
    val fraction = shown?.let { book.fraction(it.section.index, where.at.toDouble() / length) } ?: host.book.reading.place?.fraction ?: 0.0
    val chapter = shown?.let { s -> contents.lastOrNull { it.section < s.section.index || (it.section == s.section.index && (s.text.anchors[it.anchor] ?: 0) <= where.at) }?.title }.orEmpty()

    /** The stored form of a place: the web's own CFI where both readers share it, otherwise nothing but the fraction. */
    fun cfiAt(l: Loaded, at: Int) = if (book.sharesPlaces) l.text.cfiAt(l.section.cfi, at).orEmpty() else ""

    val events = rememberUpdatedState(object : PageEvents {
        override fun placed(at: Int, page: Int, pages: Int, byUser: Boolean) {
            val l = loaded ?: return
            where = Where(at, page, pages)
            if (byUser) {
                // The last page of the last part is the end of the book.
                val end = l.section.index == book.sections.lastIndex && pages > 1 && page == pages
                host.moved(cfiAt(l, at), if (end) 1.0 else book.fraction(l.section.index, at.toDouble() / l.text.text.length.coerceAtLeast(1)))
            }
        }
        override fun beyond(direction: Int) { loaded?.let { goSection(it.section.index + direction, atEnd = direction < 0) } }
        override fun tappedMiddle() { chrome = !chrome }
        override fun tapped(highlight: Highlight) { tapped = highlight }
        override fun selected(start: Int, end: Int, action: String) {
            val l = loaded ?: return
            val quote = l.text.text.substring(start, end).replace("￼", "")
            when (action) {
                "search" -> { query = quote.trim().take(80); sheet = Sheet.Search }
                "note" -> noting = Triple(quote, start, end)
                "cite" -> citing = quote
                "lookup" -> looking = quote.trim().take(100)
                else -> host.highlight(l.section.index, if (book.sharesPlaces) l.text.cfiFor(l.section.cfi, start, end).orEmpty() else "", quote, action, "")
            }
        }
    })

    ReaderWindow(chrome, p.keepOn, p.brightness, lightPage = p.theme == "light" || p.theme == "sepia", p.volumeKeys) { view?.turn(it) }
    BackHandler(enabled = chrome) { chrome = false }

    Box(Modifier.fillMaxSize().background(paper)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    failed != null -> CurodavError(failed!!, onRetry = host.close)
                    shown == null -> CurodavLoading()
                    else -> AndroidView(
                        modifier = Modifier.fillMaxSize().clipToBounds(),
                        factory = { PageView(it).also { made -> view = made } },
                        update = { v ->
                            v.events = object : PageEvents {
                                override fun placed(at: Int, page: Int, pages: Int, byUser: Boolean) = events.value.placed(at, page, pages, byUser)
                                override fun beyond(direction: Int) = events.value.beyond(direction)
                                override fun tappedMiddle() = events.value.tappedMiddle()
                                override fun tapped(highlight: Highlight) = events.value.tapped(highlight)
                                override fun selected(start: Int, end: Int, action: String) = events.value.selected(start, end, action)
                            }
                            val marks = host.book.reading.highlights.mapNotNull { h ->
                                val range = if (book.sharesPlaces) Cfi.parse(h.cfi)?.takeIf { it.spineIndex == shown.section.index }?.let { shown.text.range(shown.document, it) }
                                else if (h.cfi.isNotEmpty() || h.section == shown.section.index) shown.text.find(h.quote)?.let { it.first until it.last + 1 } else null
                                range?.let { h to it }
                            }
                            val face = when (p.font) { "sans" -> Typeface.SANS_SERIF; "mono" -> Typeface.MONOSPACE; "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
                                "casual" -> Typeface.create("casual", Typeface.NORMAL); else -> Typeface.SERIF }
                            val style = with(density) {
                                PageStyle(ink.toArgb(), face, p.size.toFloat(), p.line, p.margin.dpPx(density.density), (CurodavSpacing.Xl * 2).roundToPx(),
                                    CurodavSpacing.Lg.roundToPx(), p.justify, p.hyphenate, p.paged)
                            }
                            v.show(shown.styled, shown.target, shown.goal.turned, marks, style)
                        },
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Xl, vertical = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
                Text(chapter, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val pages = if (p.paged) "${where.page} of ${where.pages}   " else ""
                Text("$pages${percent(fraction)}", color = ink, style = MaterialTheme.typography.labelSmall)
            }
        }
        val bookmarks = host.book.reading.bookmarks
        val marked = bookmarks.firstOrNull { b -> kotlin.math.abs(b.fraction - fraction) < 0.002 }
        ReaderTop(chrome, host.book.item.title, chapter, host.close) {
            IconButton(onClick = { sheet = Sheet.Search }) { Icon(Icons.Filled.Search, "Find in book") }
            IconButton(onClick = {
                val l = loaded ?: return@IconButton
                if (marked != null) host.removeBookmark(marked.uid)
                else host.bookmark(l.section.index, cfiAt(l, where.at), chapter.ifEmpty { l.text.text.substring(where.at.coerceAtMost(l.text.text.length)).take(60).trim() }, fraction)
            }) { Icon(if (marked != null) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, if (marked != null) "Remove bookmark" else "Bookmark this page") }
        }
        ReaderBottom(chrome) {
            var dragged by remember { mutableFloatStateOf(-1f) }
            val at = if (dragged >= 0) dragged else fraction.toFloat()
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { shown?.let { goSection(it.section.index - 1) } }, enabled = (shown?.section?.index ?: 0) > 0) { Icon(Icons.Filled.SkipPrevious, "Previous chapter") }
                Slider(at, { dragged = it }, Modifier.weight(1f), onValueChangeFinished = {
                    val (section, within) = book.locate(dragged.toDouble()); dragged = -1f; go(Goal(section, within = within))
                })
                IconButton(onClick = { shown?.let { goSection(it.section.index + 1) } }, enabled = (shown?.section?.index ?: 0) < book.sections.lastIndex) { Icon(Icons.Filled.SkipNext, "Next chapter") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { sheet = Sheet.Contents }) { Icon(Icons.AutoMirrored.Filled.List, "Contents, bookmarks and highlights") }
                Text(percent(at.toDouble()), style = MaterialTheme.typography.labelSmall)
                IconButton(onClick = { sheet = Sheet.Settings }) { Icon(Icons.Filled.TextFields, "Text and page settings") }
            }
        }
    }

    when (sheet) {
        Sheet.Settings -> BookSettings(prefs) { sheet = null }
        Sheet.Contents -> ContentsSheet(contents, shown?.section?.index ?: 0, chapter, host, { sheet = null }) { target ->
            sheet = null; chrome = false
            when (target) {
                is TocEntry -> go(Goal(target.section, anchor = target.anchor))
                is org.curodav.sdk.Bookmark -> go(goalFor(book, target.cfi, target.fraction, turned = true))
                is Highlight -> if (book.sharesPlaces && target.cfi.isNotEmpty()) go(goalFor(book, target.cfi, 0.0, turned = true))
                    else if (target.cfi.isEmpty() && target.section in book.sections.indices) go(Goal(target.section, quote = target.quote))
                    else { query = target.quote.take(80); sheet = Sheet.Search }
            }
        }
        Sheet.Search -> SearchSheet(book, contents, query, { query = it }, { sheet = null }) { hit -> sheet = null; chrome = false; go(Goal(hit.section, at = hit.at)) }
        null -> Unit
    }
    tapped?.let { h -> HighlightDialog(h.quote, h.color, h.note, onDismiss = { tapped = null }, onRemove = { host.removeHighlight(h.uid); tapped = null }) { color, note -> host.editHighlight(h, color, note); tapped = null } }
    looking?.let { LookupSheet(it, host.lookups) { looking = null } }
    citing?.let { quote -> CiteSheet(host.citation, quote, page = "", chapter = chapter, onDismiss = { citing = null }) { citing = null; host.say("Copied with citation") } }
    noting?.let { (quote, start, end) ->
        HighlightDialog(quote, "yellow", "", onDismiss = { noting = null }, onRemove = null) { color, note ->
            loaded?.let { l -> host.highlight(l.section.index, if (book.sharesPlaces) l.text.cfiFor(l.section.cfi, start, end).orEmpty() else "", quote, color, note) }
            noting = null
        }
    }
}

private fun Int.dpPx(density: Float) = (this * density).toInt()

private fun percent(fraction: Double) = "${(fraction * 100).toInt()} %"

@Composable
private fun HighlightDialog(quote: String, color: String, note: String, onDismiss: () -> Unit, onRemove: (() -> Unit)?, onSave: (String, String) -> Unit) {
    var chosen by remember { mutableStateOf(color) }
    var written by remember { mutableStateOf(note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onRemove == null) "Add a note" else "Highlight") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                Text("“${quote.trim().take(240)}”", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                    HighlightColors.byName.forEach { (name, paint) ->
                        FilterChip(chosen == name, { chosen = name }, { Box(Modifier.background(paint).padding(CurodavSpacing.Sm)) { Text(if (chosen == name) "✓" else " ") } })
                    }
                }
                OutlinedTextField(written, { written = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth(), maxLines = 5)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(chosen, written.trim()) }) { Text("Save") } },
        dismissButton = {
            Row {
                if (onRemove != null) TextButton(onClick = onRemove) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun BookSettings(prefs: Stored<BookPrefs>, onDismiss: () -> Unit) {
    val p = prefs.value
    CurodavSheet("Text and page", onDismiss) {
        CurodavChoices("Page colour", listOf("app" to "App", "light" to "Light", "sepia" to "Sepia", "dark" to "Dark", "black" to "Black"), p.theme) { prefs.value = p.copy(theme = it) }
        CurodavChoices("Font", listOf("serif" to "Serif", "sans" to "Sans", "condensed" to "Narrow", "casual" to "Casual", "mono" to "Mono"), p.font) { prefs.value = p.copy(font = it) }
        Stepper("Text size", p.size.toFloat(), 12f..36f, 23, "${p.size}") { prefs.value = p.copy(size = it.toInt()) }
        CurodavChoices("Layout", listOf(true to "Pages", false to "Scroll"), p.paged) { prefs.value = p.copy(paged = it) }
        CurodavMoreOptions {
            Stepper("Line spacing", p.line, 1.0f..2.2f, 11, "%.1f".format(p.line)) { prefs.value = p.copy(line = it) }
            Stepper("Side margins", p.margin.toFloat(), 8f..64f, 6, "${p.margin}") { prefs.value = p.copy(margin = it.toInt()) }
            CurodavSwitchRow("Justify text", p.justify, { prefs.value = p.copy(justify = it) })
            CurodavSwitchRow("Hyphenate", p.hyphenate, { prefs.value = p.copy(hyphenate = it) })
            CurodavSwitchRow("Volume keys turn pages", p.volumeKeys, { prefs.value = p.copy(volumeKeys = it) })
            CurodavSwitchRow("Keep the screen on", p.keepOn, { prefs.value = p.copy(keepOn = it) })
            CurodavSwitchRow("Phone's brightness", p.brightness < 0, { prefs.value = p.copy(brightness = if (it) -1f else 0.5f) })
            if (p.brightness >= 0) Slider(p.brightness, { prefs.value = p.copy(brightness = it) }, valueRange = 0.02f..1f)
        }
    }
}

@Composable
private fun Stepper(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, shown: String, onChange: (Float) -> Unit) {
    var dragged by remember(value) { mutableFloatStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Slider(dragged, { dragged = it }, Modifier.weight(2f), valueRange = range, steps = steps - 1, onValueChangeFinished = { onChange(dragged) })
        Text(shown, style = MaterialTheme.typography.labelSmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContentsSheet(contents: List<TocEntry>, section: Int, chapter: String, host: ReaderHost, onDismiss: () -> Unit, onOpen: (Any) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val reading = host.book.reading
    ModalBottomSheet(onDismissRequest = onDismiss) {
        TabRow(tab) {
            listOf("Contents", "Bookmarks", "Highlights").forEachIndexed { i, name -> Tab(tab == i, { tab = i }, text = { Text(name) }) }
        }
        val list = rememberLazyListState(contents.indexOfLast { it.section <= section }.coerceAtLeast(0))
        Box(Modifier.fillMaxWidth().padding(bottom = CurodavSpacing.Xl)) {
            when (tab) {
                0 -> LazyColumn(state = list) {
                    items(contents) { entry ->
                        val here = entry.title == chapter && entry.section <= section
                        Text(entry.title, Modifier.fillMaxWidth().clickable { onOpen(entry) }.padding(start = CurodavSpacing.Xl + CurodavSpacing.Lg * entry.depth, end = CurodavSpacing.Xl, top = CurodavSpacing.Md, bottom = CurodavSpacing.Md),
                            color = if (here) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
                1 -> if (reading.bookmarks.isEmpty()) Empty("No bookmarks yet") else LazyColumn {
                    items(reading.bookmarks.sortedBy { it.fraction }, key = { it.uid }) { b ->
                        Entry(b.label.ifEmpty { "Bookmark" }, percent(b.fraction), { onOpen(b) }) { host.removeBookmark(b.uid) }
                    }
                }
                else -> if (reading.highlights.isEmpty()) Empty("No highlights yet") else LazyColumn {
                    items(reading.highlights.sortedBy { it.section }, key = { it.uid }) { h ->
                        Entry("“${h.quote.take(160)}”", h.note, { onOpen(h) }, HighlightColors.byName[h.color]) { host.removeHighlight(h.uid) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Empty(message: String) = Text(message, Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Entry(title: String, detail: String, onClick: () -> Unit, paint: androidx.compose.ui.graphics.Color? = null, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = CurodavSpacing.Xl, vertical = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, if (paint != null) Modifier.background(paint) else Modifier, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        IconButton(onClick = onRemove) { Icon(Icons.Filled.Delete, "Remove") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchSheet(book: Book, contents: List<TocEntry>, query: String, onQuery: (String) -> Unit, onDismiss: () -> Unit, onOpen: (Hit) -> Unit) {
    var asked by remember { mutableStateOf(query) }
    var running by remember { mutableStateOf(false) }
    val hits by produceState(emptyList<Hit>(), asked) {
        value = emptyList()
        if (asked.trim().length < 2) return@produceState
        running = true
        withContext(Dispatchers.Default) {
            val found = mutableListOf<Hit>()
            for (s in book.sections) {
                ensureActive()
                val text = runCatching { SectionText.of(book.document(s), s.path, book) }.getOrNull() ?: continue
                var from = 0
                while (found.size < 200) {
                    val range = text.find(asked, ignoreAccents = true, from = from) ?: break
                    val t = text.text
                    found.add(Hit(s.index, range.first, t.substring((range.first - 40).coerceAtLeast(0), range.first).replace('\n', ' '),
                        t.substring(range.first, range.last + 1), t.substring(range.last + 1, (range.last + 60).coerceAtMost(t.length)).replace('\n', ' ')))
                    from = range.last + 1
                }
                value = found.toList()
                if (found.size >= 200) break
            }
        }
        running = false
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxSize()) {
            CurodavSearchBar(query, onQuery, "Find in book", Modifier.padding(horizontal = CurodavSpacing.Xl), onSearch = { asked = query })
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Xl))
            else if (asked.trim().length >= 2) Text(if (hits.size >= 200) "First 200 places" else "${hits.size} places", Modifier.padding(horizontal = CurodavSpacing.Xl), style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f)) {
                items(hits) { hit ->
                    Column(Modifier.fillMaxWidth().clickable { onOpen(hit) }.padding(horizontal = CurodavSpacing.Xl, vertical = CurodavSpacing.Sm)) {
                        Text(contents.lastOrNull { it.section <= hit.section }?.title.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text("…${hit.before}${hit.match}${hit.after}…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

private fun style(context: Context, book: Book, section: SectionText, linkColor: Int): SpannableStringBuilder {
    val out = SpannableStringBuilder(section.text)
    val density = context.resources.displayMetrics.density
    for (span in section.spans) {
        val styles: List<Any> = when (span.mark) {
            Mark.Bold -> listOf(StyleSpan(Typeface.BOLD)); Mark.Italic -> listOf(StyleSpan(Typeface.ITALIC))
            Mark.Underline -> listOf(UnderlineSpan()); Mark.Strike -> listOf(StrikethroughSpan())
            Mark.Sup -> listOf(SuperscriptSpan(), RelativeSizeSpan(0.7f)); Mark.Sub -> listOf(SubscriptSpan(), RelativeSizeSpan(0.7f))
            Mark.Mono -> listOf(TypefaceSpan("monospace")); Mark.Link -> if (span.href.isNotEmpty()) listOf(ForegroundColorSpan(linkColor)) else emptyList()
            Mark.Heading1 -> listOf(RelativeSizeSpan(1.5f), StyleSpan(Typeface.BOLD), AlignmentSpan.Standard(android.text.Layout.Alignment.ALIGN_CENTER))
            Mark.Heading2 -> listOf(RelativeSizeSpan(1.3f), StyleSpan(Typeface.BOLD)); Mark.Heading3 -> listOf(RelativeSizeSpan(1.12f), StyleSpan(Typeface.BOLD))
            Mark.Quote -> listOf(LeadingMarginSpan.Standard((20 * density).toInt())); Mark.ListItem -> listOf(BulletSpan((8 * density).toInt()))
        }
        styles.forEach { out.setSpan(it, span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }
    val width = context.resources.displayMetrics.widthPixels - (64 * density).toInt()
    // A picture must fit on one page.
    val height = (context.resources.displayMetrics.heightPixels * 0.7f).toInt()
    var kept = 0L
    for (picture in section.pictures) {
        val bytes = runCatching { book.read(picture.path) }.getOrNull() ?: continue
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width) sample *= 2
        // A part crowded with pictures shows them smaller, so it fits in memory.
        while (kept > 48L * 1024 * 1024 && bounds.outWidth / (sample * 2) >= 64) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: continue
        kept += bitmap.byteCount
        var w = minOf(width, (bitmap.width * sample * density).toInt())
        var h = (w.toLong() * bitmap.height / bitmap.width).toInt()
        if (h > height) { w = (w.toLong() * height / h).toInt(); h = height }
        val drawable = BitmapDrawable(context.resources, bitmap).apply { setBounds(0, 0, w, h) }
        out.setSpan(ImageSpan(drawable), picture.at, picture.at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return out
}
