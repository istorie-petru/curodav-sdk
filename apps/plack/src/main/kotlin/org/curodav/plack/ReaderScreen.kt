package org.curodav.plack

import org.curodav.design.CurodavAlertHost
import org.curodav.design.CurodavAlert
import org.curodav.design.AlertKind
import org.curodav.design.rememberCurodavAlerts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.curodav.sdk.Citation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.curodav.plack.reader.Book
import org.curodav.sdk.Highlight
import org.curodav.sdk.MediaItem
import org.curodav.sdk.ReadingPlace

/** What every reader needs from the screen around it. `jump` is a place to go to now, taken once. */
class ReaderHost(val book: OpenBook, val jump: ReadingPlace?, val jumped: () -> Unit, private val model: MediaViewModel, val citation: Citation?, val lookups: List<org.curodav.sdk.Lookup> = emptyList()) {
    fun say(message: String) = model.say(message)
    val close: () -> Unit = model::close
    val next: MediaItem? = model.nextInSeries(book.item)
    fun open(item: MediaItem) { model.close(); model.open(item) }
    fun moved(cfi: String, fraction: Double) = model.moved(cfi, fraction)
    fun highlight(section: Int, cfi: String, quote: String, color: String, note: String) = model.highlight(section, cfi, quote, color, note)
    fun editHighlight(old: Highlight, color: String, note: String) = model.editHighlight(old, color, note)
    fun removeHighlight(uid: String) = model.removeHighlight(uid)
    fun bookmark(section: Int, cfi: String, label: String, fraction: Double) = model.bookmark(section, cfi, label, fraction)
    fun removeBookmark(uid: String) = model.removeBookmark(uid)
}

@Composable
fun ReaderScreen(book: OpenBook, model: MediaViewModel) {
    BackHandler { model.close() }
    val alerts = rememberCurodavAlerts()
    val state by model.state.collectAsState()
    val citation = state.citation
    // Reading time counts only while the book is on screen.
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(book.file, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { delay(60_000); model.readFor(60) }
        }
    }
    var jump by remember { mutableStateOf<ReadingPlace?>(null) }
    LaunchedEffect(book.elsewhere) {
        val place = book.elsewhere ?: return@LaunchedEffect
        alerts.show(CurodavAlert("Read further on another device: ${(place.fraction * 100).toInt()} %", AlertKind.Ask, "Go there",
            onAction = { jump = place; model.takePlace(place); model.dismissElsewhere() }, onDismiss = model::dismissElsewhere))
    }
    Box(Modifier.fillMaxSize()) {
        // Another book (the next volume) starts the reader afresh.
        key(book.file) {
            val host = ReaderHost(book, jump, { jump = null }, model, citation?.takeIf { it.first == book.item.uid }?.second, state.lookups)
            if (book.format in Book.FORMATS) BookReader(host) else PageReader(host)
        }
        LaunchedEffect(state.message) { state.message?.let { model.clearMessage(); alerts.show(it) } }
        CurodavAlertHost(alerts, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}
