/** Pineart Gallery Night: the year (or month) in pictures as a keepsake PDF. Sensitive pictures are never in it. */
package org.curodav.pineart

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
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import org.curodav.design.CurodavWrappedScreen
import org.curodav.design.WrapChart
import org.curodav.design.WrapFigure
import org.curodav.design.WrapMoment
import org.curodav.design.WrapRow
import org.curodav.design.Wrapped
import org.curodav.pineart.data.Logic
import org.curodav.sdk.ArtCollection
import org.curodav.sdk.Picture
import org.curodav.sdk.pictureUrl

@Composable
fun PineartReview(art: ArtCollection, close: () -> Unit) {
    var period by rememberSaveable { mutableStateOf("year") }
    val today = LocalDate.now()
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val covers = LocalCovers.current
    val context = LocalContext.current
    val made by produceState<Pair<Boolean, Wrapped?>>(false to null, art, period) {
        value = false to null
        val since = if (period == "year") "${today.year}-" else today.toString().take(8)
        val added = Logic.visible(art.items, art.keywords, false).filter { it.added_at.startsWith(since) }
        value = true to pineartWrapped(context, covers, art, added, if (period == "year") "${today.year}" else month, period == "year")
    }
    CurodavWrappedScreen("Pineart Gallery Night", listOf("year" to "${today.year}", "month" to month), period, { period = it }, made.second, made.first, close)
}

private fun n(value: Int) = "%,d".format(Locale.ENGLISH, value)
private fun count(value: Int, one: String) = if (value == 1) "1 $one" else "${n(value)} ${one}s"

private suspend fun bitmap(context: Context, covers: Covers?, picture: Picture?): Bitmap? {
    if (covers == null || picture == null) return null
    val request = ImageRequest.Builder(context).data(covers.client.pictureUrl(picture, 700)).size(700, 700).allowHardware(false).build()
    return runCatching { (covers.loader.execute(request) as? SuccessResult)?.image?.toBitmap() }.getOrNull()
}

private suspend fun pineartWrapped(context: Context, covers: Covers?, art: ArtCollection, added: List<Picture>, period: String, byMonth: Boolean): Wrapped? {
    if (added.isEmpty()) return null
    val ordered = added.sortedBy { it.added_at }
    val sensitive = art.keywords.filter { it.sensitive }.map { it.name.lowercase() }.toSet()
    val words = added.flatMap { it.tags }.filter { it.lowercase() !in sensitive }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
    val months = added.groupingBy { it.added_at.substring(5, 7).toInt() }.eachCount().entries.sortedByDescending { it.value }
    fun month(m: Int) = Month.of(m).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val top = words.firstOrNull()
    val muse = top?.let { t -> ordered.lastOrNull { t.key in it.tags } }
    val (persona, why) = when {
        top != null && top.value * 20 >= added.size * 9 && added.size >= 4 -> "The Devotee" to "${top.value * 100 / added.size}% of your wall says “${top.key}”. Obsession, but make it art."
        words.size >= 15 -> "The Magpie" to "${words.size} different keywords. If it glitters, it gets saved."
        added.size >= 200 -> "The Hoarder of Beautiful Things" to "${n(added.size)} pictures. Your walls are running out of wall."
        else -> "The Curator" to "Only the pieces that earned their place."
    }
    val first = bitmap(context, covers, ordered.first())
    val latest = bitmap(context, covers, ordered.last())
    val museBitmap = bitmap(context, covers, muse)
    val untitled = "Untitled, mysterious"
    return Wrapped(
        product = "Pineart Gallery Night", period = period, color = 0xFF9E2218.toInt(),
        headline = WrapFigure(n(added.size), if (added.size == 1) "new piece on your walls" else "new pieces on your walls"), persona = persona, personaLine = why,
        numbersTitle = "The Exhibition",
        figures = listOfNotNull(
            WrapFigure(n(added.size), "pieces acquired, no auction needed"),
            WrapFigure(n(words.size), "keywords in your visual vocabulary"),
            WrapFigure(n(art.boards.count { !it.automatic }), if (art.boards.count { !it.automatic } == 1) "room in your gallery" else "rooms in your gallery"),
            if (byMonth) WrapFigure(n(months.size), if (months.size == 1) "month with fresh paint" else "months with fresh paint") else null,
            if (byMonth) months.firstOrNull()?.let { WrapFigure(n(it.value), "arrived in ${month(it.key)}, your big opening") } else null,
            WrapFigure(n(added.count { it.height > it.width }), "tall ones, portrait people unite"),
        ),
        moments = listOfNotNull(
            WrapMoment("The opening piece", ordered.first().title.ifBlank { untitled }, "Where this ${if (byMonth) "year" else "month"}'s show began.", first),
            top?.let { WrapMoment("Your muse", it.key, "${count(it.value, "picture")} answer to it.", museBitmap) },
            if (ordered.size > 1) WrapMoment("Wet paint", ordered.last().title.ifBlank { untitled }, "The newest thing on the wall.", latest) else null,
        ),
        chartsTitle = "The Curator's Notes",
        charts = listOf(
            WrapChart("Recurring themes", words.take(5).map { WrapRow(it.key, count(it.value, "picture"), it.value.toDouble()) }),
            WrapChart("Opening nights", if (byMonth) months.take(5).map { WrapRow(month(it.key), count(it.value, "picture"), it.value.toDouble()) } else emptyList()),
        ),
        signOff = "The gallery closes on $period. Please do not touch the art (it is yours, touch all you like).", cover = latest ?: first,
    )
}
