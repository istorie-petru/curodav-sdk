/** The full-screen lyrics: large lines on the cover's own colour, moving with the song. */
package org.curodav.sound.music

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.media3.common.util.UnstableApi
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavLoading
import org.curodav.design.CurodavSpacing
import org.curodav.sdk.Track
import org.curodav.sdk.trackCoverUrl
import org.curodav.sound.LocalCovers

private val Sung = Color(0xFFD9CCFF)

/** The average colour of the cover, or the app's own when there is none to read. */
@Composable
private fun coverColour(track: Track?): Color {
    val covers = LocalCovers.current
    val context = LocalContext.current
    val fallback = MaterialTheme.colorScheme.primaryContainer
    val found by produceState(fallback, track?.path, covers) {
        if (track == null || !track.has_cover || covers == null) { value = fallback; return@produceState }
        val request = ImageRequest.Builder(context).data(covers.client.trackCoverUrl(track, 160)).size(32).allowHardware(false).build()
        val result = covers.loader.execute(request) as? SuccessResult ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val picture = result.image.toBitmap()
            var r = 0L; var g = 0L; var b = 0L
            val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
            pixels.forEach { r += it shr 16 and 255; g += it shr 8 and 255; b += it and 255 }
            val n = pixels.size.coerceAtLeast(1)
            Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
        }
    }
    val shown by animateColorAsState(found, tween(400), label = "cover colour")
    return shown
}

@UnstableApi
@Composable
fun LyricsScreen(track: Track?, playing: Playing, state: MusicState, model: MusicViewModel, back: () -> Unit) {
    val colour = coverColour(track)
    // Both ends are darkened, so white words read on any cover.
    val top = lerp(colour, Color.Black, 0.15f)
    val bottom = lerp(colour, Color.Black, 0.65f)
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        val bars = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        val darkIcons = bars?.isAppearanceLightStatusBars
        val darkButtons = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            view.keepScreenOn = false
            if (darkIcons != null) bars.isAppearanceLightStatusBars = darkIcons
            if (darkButtons != null) bars.isAppearanceLightNavigationBars = darkButtons
        }
    }
    val scheme = MaterialTheme.colorScheme.copy(primary = Color.White, onPrimary = bottom, onSurface = Color.White, onSurfaceVariant = Color.White.copy(alpha = 0.7f),
        surfaceContainerHighest = Color.White.copy(alpha = 0.22f))
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = Color.White) {
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom))).statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(Icons.Filled.KeyboardArrowDown, "Back to the player") }
                    Column(Modifier.weight(1f).padding(start = CurodavSpacing.Sm)) {
                        Text(track?.title.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track?.artist.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) { Words(track, playing, state, model) }
                var dragged by remember { mutableFloatStateOf(-1f) }
                val length = playing.duration.coerceAtLeast(1)
                SeekBar(if (dragged >= 0) dragged else (playing.position.toFloat() / length).coerceIn(0f, 1f), { dragged = it },
                    { model.player.seek((it * length).toLong()); dragged = -1f }, Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Xl))
                // The ends take equal room, so play stays in the middle whatever sits beside it.
                Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Md), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    FilledIconButton(onClick = model.player::toggle, modifier = Modifier.size(64.dp)) {
                        Icon(if (playing.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing.playing) "Pause" else "Play", Modifier.size(32.dp))
                    }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                        if (track != null) IconButton({ model.favourite(track.path) }) {
                            Icon(if (track.favourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (track.favourite) "Remove from favourites" else "Add to favourites")
                        }
                    }
                }
            }
        }
    }
}

/** Synced lyrics follow the song, word by word when the file has word times; a tap on a line jumps there. */
@UnstableApi
@Composable
private fun Words(track: Track?, playing: Playing, state: MusicState, model: MusicViewModel) {
    if (track == null) return Message("No lyrics")
    LaunchedEffect(track.path) { model.loadLyrics(track) }
    val found = state.lyrics?.takeIf { it.first == track.path }?.second ?: return CurodavLoading()
    val lines = remember(found.synced) { Lrc.parse(found.synced) }
    when {
        lines.isNotEmpty() -> {
            val at = playing.position
            val current = Lrc.current(lines, at)
            val list = rememberLazyListState()
            // The line being sung glides to about a third of the way down.
            LaunchedEffect(current) {
                if (current >= 0 && !list.isScrollInProgress) {
                    val height = list.layoutInfo.viewportSize.height
                    list.animateScrollToItem(current, -height / 3)
                }
            }
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 24.dp)) {
                itemsIndexed(lines) { i, line ->
                    val here = i == current
                    val size by animateFloatAsState(if (here) 1f else 0.82f, tween(260), label = "size")
                    val shade by animateFloatAsState(if (here) 1f else if (kotlin.math.abs(i - current) == 1) 0.55f else 0.35f, tween(260), label = "shade")
                    val text = if (here && line.words.isNotEmpty()) buildAnnotatedString {
                        line.words.forEach { w -> withStyle(SpanStyle(color = if (w.at <= at) Sung else Color.White)) { append(w.text) } }
                    } else AnnotatedString(line.text.ifBlank { "♪" })
                    Text(text, Modifier.fillMaxWidth().clickable { model.player.seek(line.at) }
                        .padding(horizontal = CurodavSpacing.Xl, vertical = CurodavSpacing.Sm)
                        .graphicsLayer { scaleX = size; scaleY = size; alpha = shade; transformOrigin = TransformOrigin(0f, 0.5f) },
                        fontSize = 32.sp, lineHeight = 39.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        found.plain.isNotBlank() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(CurodavSpacing.Xl)) {
            Text(found.plain, fontSize = 22.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
            Text("From ${found.source}", Modifier.padding(top = CurodavSpacing.Lg), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> Column(Modifier.fillMaxSize().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md, Alignment.CenterVertically)) {
            Text("No lyrics found", style = MaterialTheme.typography.titleLarge)
            if (found.online) CurodavButton("Search again", { model.loadLyrics(track, again = true) })
            else {
                Text("The server can ask LRCLIB, an online lyrics service. It receives the artist, title, album and length of a song.", style = MaterialTheme.typography.bodySmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                CurodavButton("Search online", { model.lyricsOnline(true, track) })
            }
        }
    }
}

@Composable
private fun Message(text: String) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(text, style = MaterialTheme.typography.titleLarge) }
