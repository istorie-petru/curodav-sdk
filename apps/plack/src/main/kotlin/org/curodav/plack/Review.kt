/** Plack Marginalia: the year (or month) in reading as a keepsake PDF, from the reading the server keeps. */
package org.curodav.plack

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import org.curodav.design.CurodavWrappedScreen
import org.curodav.design.WrapChart
import org.curodav.design.WrapFigure
import org.curodav.design.WrapMoment
import org.curodav.design.WrapRow
import org.curodav.design.Wrapped
import org.curodav.sdk.MediaItem
import org.curodav.sdk.ReadingStats
import org.curodav.sdk.coverUrl

@Composable
fun PlackReview(state: MediaState, model: MediaViewModel) {
    var period by rememberSaveable { mutableStateOf("year") }
    LaunchedEffect(period) { model.loadReview(period) }
    val stats = state.review?.takeIf { it.first == period }?.second
    val today = LocalDate.now()
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val covers = LocalCovers.current
    val context = LocalContext.current
    val made by produceState<Pair<Boolean, Wrapped?>>(false to null, stats, state.items, period) {
        value = false to null
        if (stats != null) value = true to plackWrapped(context, covers, stats, state.items, if (period == "year") "${today.year}" else month)
    }
    CurodavWrappedScreen("Plack Marginalia", listOf("year" to "${today.year}", "month" to month), period, { period = it }, made.second, made.first, model::back,
        problem = if (state.offline && stats == null) "Your Marginalia need a connection to the server." else null)
}

private fun n(value: Int) = "%,d".format(Locale.ENGLISH, value)
private fun count(value: Int, one: String) = if (value == 1) "1 $one" else "${n(value)} ${one}s"
private fun spent(seconds: Int) = if (seconds < 3600) count(seconds / 60, "minute") else "${seconds / 3600} h ${seconds % 3600 / 60} min"

private suspend fun cover(context: Context, covers: Covers?, item: MediaItem?): Bitmap? {
    if (covers == null || item == null || item.cover.isEmpty()) return null
    val request = ImageRequest.Builder(context).data(covers.client.coverUrl(item.uid, item.cover, 600)).size(600, 900).allowHardware(false).build()
    return runCatching { (covers.loader.execute(request) as? SuccessResult)?.image?.toBitmap() }.getOrNull()
}

private suspend fun plackWrapped(context: Context, covers: Covers?, stats: ReadingStats, items: List<MediaItem>, period: String): Wrapped? {
    if (stats.seconds == 0 && stats.finished.total == 0) return null
    val byUid = items.associateBy { it.uid }
    val top = stats.top_books.firstOrNull()
    val authors = stats.top_books.flatMap { b -> byUid[b.uid]?.authors.orEmpty().map { it to b.seconds } }.groupBy({ it.first }, { it.second })
        .map { it.key to it.value.sum() }.sortedByDescending { it.second }
    val topCover = cover(context, covers, top?.let { byUid[it.uid] })
    val finished = stats.finished.total
    val (persona, why) = when {
        finished >= 12 -> "The Page Devourer" to "$finished finished. Bookmarks fear you."
        stats.streak.longest >= 14 -> "The Nightly Reader" to "${stats.streak.longest} days in a row. One more chapter, every single time."
        stats.started >= 4 && stats.started > finished * 2 -> "The Serial Starter" to "${stats.started} new beginnings. Endings can wait."
        else -> "The Slow Burner" to "You read at the pace the pages asked for. No rush, no regrets."
    }
    return Wrapped(
        product = "Plack Marginalia", period = period, color = 0xFF6E2A44.toInt(),
        headline = WrapFigure(n(stats.seconds / 60), "minutes spent between the pages"), persona = persona, personaLine = why,
        numbersTitle = "Between the Lines",
        figures = listOf(
            WrapFigure(n(stats.days_read), "days you opened a book"),
            WrapFigure(n(stats.books_read), "books you wandered into"),
            WrapFigure(n(finished), if (finished == 1) "story you saw through to the end" else "stories you saw through to the end"),
            WrapFigure(n(stats.started), "fresh first pages"),
            WrapFigure(n(stats.streak.longest), "days in a row, your longest streak"),
            WrapFigure(n(stats.seconds / 60 / stats.days_read.coerceAtLeast(1)), "minutes on a reading day"),
        ),
        moments = listOfNotNull(
            top?.let { WrapMoment("The one that would not let go", it.title, "${spent(it.seconds)} together.", topCover) },
            authors.firstOrNull()?.let { WrapMoment("Your co-conspirator", it.first, "${spent(it.second)} inside their head.") },
        ),
        chartsTitle = "The Top Shelf",
        charts = listOf(
            WrapChart("Where the hours went", stats.top_books.take(5).map { WrapRow(it.title, spent(it.seconds), it.seconds.toDouble()) }),
            WrapChart("Authors in residence", authors.take(5).map { WrapRow(it.first, spent(it.second), it.second.toDouble()) }),
        ),
        signOff = "End of volume $period. The margins are yours; keep scribbling.", cover = topCover,
    )
}
