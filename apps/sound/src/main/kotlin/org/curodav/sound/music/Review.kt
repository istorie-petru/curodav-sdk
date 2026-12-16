/** Sound Replay: the year (or month) in music as a keepsake PDF, from the plays the server keeps. */
package org.curodav.sound.music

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
import androidx.media3.common.util.UnstableApi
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
import org.curodav.sdk.ListeningStats
import org.curodav.sdk.Track
import org.curodav.sdk.artistPictureUrl
import org.curodav.sdk.trackCoverUrl
import org.curodav.sound.Covers
import org.curodav.sound.LocalCovers

@UnstableApi
@Composable
fun SoundReview(state: MusicState, model: MusicViewModel, close: () -> Unit) {
    var period by rememberSaveable { mutableStateOf("year") }
    LaunchedEffect(period) { model.loadReview(period) }
    val stats = state.review?.takeIf { it.first == period }?.second
    val today = LocalDate.now()
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val covers = LocalCovers.current
    val context = LocalContext.current
    // The pair says whether the figures are in; an empty period has no keepsake.
    val made by produceState<Pair<Boolean, Wrapped?>>(false to null, stats, state.tracks, period) {
        value = false to null
        if (stats != null) value = true to soundWrapped(context, covers, stats, state.tracks, state.artistPictures, if (period == "year") "${today.year}" else month)
    }
    CurodavWrappedScreen("Sound Replay", listOf("year" to "${today.year}", "month" to month), period, { period = it }, made.second, made.first, close,
        problem = if (state.offline && stats == null) "Your Replay needs a connection to the server." else null)
}

private fun n(value: Int) = "%,d".format(Locale.ENGLISH, value)
private fun count(value: Int, one: String) = if (value == 1) "1 $one" else "${n(value)} ${one}s"

private suspend fun cover(context: Context, covers: Covers?, track: Track?): Bitmap? {
    if (covers == null || track == null || !track.has_cover) return null
    return picture(context, covers, covers.client.trackCoverUrl(track, 700))
}

private suspend fun picture(context: Context, covers: Covers, url: String): Bitmap? {
    val request = ImageRequest.Builder(context).data(url).size(700, 700).allowHardware(false).build()
    return runCatching { (covers.loader.execute(request) as? SuccessResult)?.image?.toBitmap() }.getOrNull()
}

private suspend fun soundWrapped(context: Context, covers: Covers?, stats: ListeningStats, tracks: List<Track>, pictures: Map<String, Long>, period: String): Wrapped? {
    if (stats.plays == 0) return null
    val byPath = tracks.associateBy { it.path }
    val minutes = stats.seconds / 60
    val artist = stats.artists.firstOrNull()
    val song = stats.songs.firstOrNull()
    fun title(path: String, name: String) = name.ifBlank { path.substringAfterLast('/') }
    val genre = stats.songs.mapNotNull { s -> byPath[s.path]?.genre?.takeIf { it.isNotBlank() }?.let { it to s.plays } }
        .groupBy({ it.first }, { it.second }).maxByOrNull { it.value.sum() }?.key
    // The headliner's own picture (set on the web) first, else a cover of theirs.
    val own = artist?.let { a -> pictures.entries.firstOrNull { it.key.equals(a.artist, true) } }
    val artistCover = own?.let { (name, at) -> covers?.let { picture(context, it, it.client.artistPictureUrl(name, at)) } } ?: cover(context, covers, artist?.let { a -> tracks.firstOrNull { Music.owner(it).equals(a.artist, true) && it.has_cover } })
    val songCover = cover(context, covers, song?.let { byPath[it.path] })
    val perDay = minutes / stats.days.coerceAtLeast(1)
    val (persona, why) = when {
        artist != null && artist.plays * 5 >= stats.plays * 2 -> "The Loyalist" to "${artist.artist} got ${artist.plays * 100 / stats.plays}% of your plays. That is not a phase, that is commitment."
        stats.days >= 200 -> "The Daily Ritualist" to "Music on ${stats.days} days. Silence barely stood a chance."
        perDay >= 90 -> "The Marathoner" to "$perDay minutes on a listening day. Your headphones deserve a rest."
        else -> "The Free Spirit" to "No single artist could pin you down. You went where the shuffle took you."
    }
    return Wrapped(
        product = "Sound Replay", period = period, color = 0xFF4A2A96.toInt(),
        headline = WrapFigure(n(minutes), "minutes with your headphones on"), persona = persona, personaLine = why,
        numbersTitle = "The Soundcheck",
        figures = listOf(
            WrapFigure(n(stats.plays), "times you pressed play (or let it roll)"),
            WrapFigure(n(stats.days), if (stats.days == 1) "day with a soundtrack" else "days with a soundtrack"),
            WrapFigure(n(perDay), "minutes on an average listening day"),
            WrapFigure(if (stats.seconds >= 3600) n(stats.seconds / 3600) else "<1", if (stats.seconds / 3600 == 1) "hour, if you sat through it in one go" else "hours, if you sat through it in one go"),
        ) + listOfNotNull(song?.let { WrapFigure("${it.plays}×", "you replayed your anthem") }, artist?.let { WrapFigure("${it.plays}", "visits to your headliner") }),
        moments = listOfNotNull(
            artist?.let { WrapMoment("Your headliner", it.artist, "${count(it.plays, "play")} and ${count(it.seconds / 60, "minute")}. They should send you a thank-you card.", artistCover) },
            song?.let { WrapMoment("Your anthem", title(it.path, it.title), "${it.artist}. You came back ${count(it.plays, "time")}.", songCover) },
            genre?.let { WrapMoment("Your home turf", it, "The genre your favourites keep returning to.") },
        ),
        chartsTitle = "Heavy Rotation",
        charts = listOf(
            WrapChart("On repeat", stats.songs.take(5).map { WrapRow(listOf(title(it.path, it.title), it.artist).filter(String::isNotBlank).joinToString(" · "), count(it.plays, "play"), it.plays.toDouble()) }),
            WrapChart("The line-up", stats.artists.take(5).map { WrapRow(it.artist, count(it.plays, "play"), it.plays.toDouble()) }),
            WrapChart("Worn-out records", stats.albums.take(5).map { WrapRow(it.album, count(it.plays, "play"), it.plays.toDouble()) }),
        ),
        signOff = "That was your $period, played loud. See you at the next drop.", cover = songCover ?: artistCover,
    )
}
