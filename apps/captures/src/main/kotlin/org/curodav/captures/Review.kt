/** Captures Contact Sheet: the year (or month) in pictures and videos as a keepsake PDF, made on the phone from the server's items. */
package org.curodav.captures

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.CancellationException
import org.curodav.captures.data.Logic
import org.curodav.design.CurodavWrappedScreen
import org.curodav.design.WrapChart
import org.curodav.design.WrapFigure
import org.curodav.design.WrapMoment
import org.curodav.design.WrapRow
import org.curodav.design.Wrapped
import org.curodav.sdk.Capture
import org.curodav.sdk.Connection
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.captureTimeline
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun CapturesReview(connection: Connection?, close: () -> Unit) {
    var period by rememberSaveable { mutableStateOf("year") }
    val today = LocalDate.now()
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val context = LocalContext.current
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val made by produceState<Pair<Boolean, Wrapped?>>(false to null, connection, period) {
        value = false to null
        problem = null
        val conn = connection ?: run { value = true to null; return@produceState }
        val (from, to) = if (period == "year") "${today.year}-01-01" to "${today.year}-12-31"
            else today.withDayOfMonth(1).toString() to YearMonth.from(today).atEndOfMonth().toString()
        val client = CurodavClient(conn)
        try {
            val items = taken(client, from, to)
            value = true to capturesWrapped(context, client, items, if (period == "year") "${today.year}" else "$month ${today.year}", period == "year")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            problem = "The server could not be reached; the contact sheet needs it"
            value = true to null
        } finally { client.close() }
    }
    CurodavWrappedScreen("Captures Contact Sheet", listOf("year" to "${today.year}", "month" to month), period, { period = it }, made.second, made.first, close, problem)
}

/** Every item taken between two days, page by page (a large year is a few thousand). */
private suspend fun taken(client: CurodavClient, from: String, to: String): List<Capture> {
    val out = mutableListOf<Capture>()
    var cursor = ""
    do {
        val page = client.captureTimeline(cursor, limit = 500, filters = mapOf("from" to from, "to" to to))
        out += page.items
        cursor = page.next
    } while (cursor.isNotEmpty() && out.size < 20_000)
    return out
}

private fun n(value: Int) = "%,d".format(Locale.ENGLISH, value)
private fun count(value: Int, one: String) = if (value == 1) "1 $one" else "${n(value)} ${one}s"
private fun monthName(m: Int) = Month.of(m).getDisplayName(TextStyle.FULL, Locale.ENGLISH)

private suspend fun bitmap(context: Context, client: CurodavClient, item: Capture?): Bitmap? {
    item ?: return null
    val pictures = pictureLoader(context, client)
    val request = ImageRequest.Builder(context).data(pictures.url(item.uid, 960)).size(700, 700).allowHardware(false).build()
    return runCatching { (pictures.loader.execute(request) as? SuccessResult)?.image?.toBitmap() }.getOrNull()
}

private suspend fun capturesWrapped(context: Context, client: CurodavClient, items: List<Capture>, period: String, byMonth: Boolean): Wrapped? {
    val r = Logic.review(items) ?: return null
    val ordered = items.sortedBy { it.taken_at }
    val first = bitmap(context, client, ordered.firstOrNull { !it.video } ?: ordered.first())
    val latest = bitmap(context, client, ordered.lastOrNull { !it.video } ?: ordered.last())
    val placeShot = r.topPlace?.let { (place, _) -> bitmap(context, client, ordered.lastOrNull { it.place == place && !it.video }) }
    val favourite = items.filter { it.favourite && !it.video }.maxByOrNull { it.taken_at }
    val favouriteShot = bitmap(context, client, favourite)
    val minutes = (r.videoSeconds / 60).toInt()
    return Wrapped(
        product = "Captures Contact Sheet", period = period, color = 0xFF02637B.toInt(),
        headline = WrapFigure(n(r.photos + r.videos), if (r.photos + r.videos == 1) "moment kept" else "moments kept"),
        persona = r.persona, personaLine = r.personaLine,
        numbersTitle = "The Roll",
        figures = listOfNotNull(
            WrapFigure(n(r.photos), "shots taken, not one of them blurry (we checked, sort of)"),
            WrapFigure(n(r.videos), if (minutes > 0) "videos, $minutes minutes of footage" else "videos rolling"),
            WrapFigure(n(r.days), "days the camera came out"),
            r.busiestDay?.let { (day, c) -> WrapFigure(n(c), "shots on ${Logic.dayLabel(day)}, your busiest day") },
            if (byMonth) r.busiestMonth?.let { (m, c) -> WrapFigure(n(c), "in ${monthName(m)}, the busiest month") } else null,
            WrapFigure(n(r.favourites), "earned a heart"),
            if (r.raw > 0) WrapFigure(n(r.raw), "RAW files, for when JPEG would not do") else null,
        ),
        moments = listOfNotNull(
            WrapMoment("First frame", Logic.dayLabel(ordered.first().taken_day), "Where the roll began.", first),
            r.topPlace?.let { (place, c) -> WrapMoment("Most-visited place", place, "${count(c, "picture")} taken there.", placeShot) },
            favourite?.let { WrapMoment("A favourite", Logic.dayLabel(it.taken_day), "One you gave a heart to.", favouriteShot) },
            if (ordered.size > 1) WrapMoment("Last frame", Logic.dayLabel(ordered.last().taken_day), "Still developing.", latest) else null,
        ),
        chartsTitle = "The Darkroom Notes",
        charts = listOf(
            WrapChart("Places", r.places.map { (p, c) -> WrapRow(p, count(c, "picture"), c.toDouble()) }),
            WrapChart("Cameras", r.cameras.map { (cam, c) -> WrapRow(cam, count(c, "shot"), c.toDouble()) }),
            WrapChart("Busiest months", if (byMonth) r.months.map { (m, c) -> WrapRow(monthName(m), count(c, "item"), c.toDouble()) } else emptyList()),
        ),
        signOff = "That's a wrap on $period. The best picture is still the next one.", cover = latest ?: first,
    )
}
