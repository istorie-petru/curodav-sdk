package org.curodav.sound.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.curodav.design.CurodavApp
import org.curodav.design.CurodavWidgetTheme
import org.curodav.design.WidgetLine
import org.curodav.design.WidgetPanel
import org.curodav.design.WidgetSizes
import org.curodav.design.WidgetStep
import org.curodav.design.WidgetTitle
import org.curodav.design.widgetStep
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.trackCoverUrl
import org.curodav.sound.MainActivity
import org.curodav.sound.R
import org.curodav.sound.covers
import kotlin.coroutines.resume

/** What the home screen widget shows; `path` finds the song's cover. */
data class Shown(val title: String = "", val artist: String = "", val playing: Boolean = false, val path: String = "")

/** The player's word to its widgets. */
object PlayerWidgets {
    val now = MutableStateFlow<Shown?>(null)

    fun show(context: Context, item: MediaItem?, playing: Boolean) {
        now.value = item?.let { Shown(it.mediaMetadata.title?.toString().orEmpty(), it.mediaMetadata.artist?.toString().orEmpty(), playing, it.mediaId) }
        val app = context.applicationContext
        // A widget is only a mirror: failing to draw it must never disturb the music.
        CoroutineScope(Dispatchers.Default).launch { runCatching { PlayerWidget().updateAll(app) } }
    }

    /** Before the player runs, the song it would resume. */
    fun kept(context: Context): Shown {
        val store = MusicStore.get(context)
        val settings = store.settings()
        val track = settings.queue.getOrNull(settings.index)?.let { path -> store.tracks.firstOrNull { it.path == path } }
        return Shown(track?.title.orEmpty(), track?.artist.orEmpty(), path = track?.path.orEmpty())
    }
}

/**
 * The cover of the song on the widget. Every size of the widget draws at once, so they share one load and one bitmap;
 * the covers' disk cache means a song heard before shows its cover without a connection.
 */
private val loading = Mutex()
private var last: Pair<String, Bitmap?>? = null

private suspend fun cover(context: Context, path: String): Bitmap? = loading.withLock {
    last?.takeIf { it.first == path }?.let { return@withLock it.second }
    val track = MusicStore.get(context).tracks.firstOrNull { it.path == path }?.takeIf { it.has_cover } ?: return@withLock null
    val connection = ConnectionStore(context).load() ?: return@withLock null
    val client = CurodavClient(connection)
    val bitmap = try {
        val request = ImageRequest.Builder(context).data(client.trackCoverUrl(track, 300)).size(300, 300).allowHardware(false).build()
        // Widgets cross into the launcher's process, which cannot take hardware bitmaps.
        runCatching { (covers(context, client).loader.execute(request) as? SuccessResult)?.image?.toBitmap() }.getOrNull()
    } finally { client.close() }
    last = path to bitmap
    bitmap
}

/**
 * The player: play or pause when tiny, the song and its keys in a line, and from two rows up the cover too, larger as
 * the widget grows; at the full size the cover fills the top.
 */
class PlayerWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val live by PlayerWidgets.now.collectAsState()
            val kept = remember { PlayerWidgets.kept(context) }
            val shown = live ?: kept
            var art by remember { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(shown.path) { art = if (shown.path.isEmpty()) null else cover(context, shown.path) }
            CurodavWidgetTheme(CurodavApp.Sound) { WidgetPanel(actionStartActivity(Intent(context, MainActivity::class.java))) { Content(shown, art) } }
        }
    }

    @Composable
    private fun Content(shown: Shown, art: Bitmap?) {
        val empty = shown.title.isEmpty()
        when (widgetStep()) {
            WidgetStep.Tiny -> Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) { Toggle(shown, 32.dp) }
            WidgetStep.Wide -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Toggle(shown, 32.dp)
                Spacer(GlanceModifier.width(8.dp))
                Column(GlanceModifier.defaultWeight()) { Song(shown, artist = false) }
            }
            WidgetStep.Long -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Cover(art, 32.dp)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) { Song(shown, artist = !empty) }
                Keys(shown, 32.dp)
            }
            WidgetStep.Small -> Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) { Cover(art, 48.dp) }
                Song(shown, artist = false, centred = true)
                Spacer(GlanceModifier.height(4.dp))
                Keys(shown, 32.dp)
            }
            WidgetStep.Medium -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Cover(art, 88.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Song(shown, artist = true)
                    Spacer(GlanceModifier.height(8.dp))
                    Keys(shown, 32.dp)
                }
            }
            WidgetStep.Tall -> Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Cover(art, 104.dp)
                    Spacer(GlanceModifier.width(12.dp))
                    Column(GlanceModifier.defaultWeight()) { Song(shown, artist = true) }
                }
                Spacer(GlanceModifier.height(8.dp))
                Keys(shown, 40.dp)
            }
            else -> Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) { Cover(art, null) }
                Spacer(GlanceModifier.height(8.dp))
                Song(shown, artist = true, centred = true)
                Spacer(GlanceModifier.height(8.dp))
                Keys(shown, 40.dp)
            }
        }
    }

    @Composable
    private fun Song(shown: Shown, artist: Boolean, centred: Boolean = false) {
        val align = if (centred) Alignment.CenterHorizontally else Alignment.Start
        Column(horizontalAlignment = align) {
            if (shown.title.isEmpty()) WidgetLine("Nothing played yet", secondary = true)
            else {
                WidgetTitle(shown.title)
                if (artist && shown.artist.isNotEmpty()) WidgetLine(shown.artist, secondary = true, size = 12.sp)
            }
        }
    }

    /** The cover, square; without a side it takes the room it is given. A song without one shows a note. */
    @Composable
    private fun Cover(art: Bitmap?, side: Dp?) {
        val base = (if (side != null) GlanceModifier.size(side) else GlanceModifier.fillMaxSize()).cornerRadius(12.dp)
        Box(base.background(GlanceTheme.colors.secondaryContainer), contentAlignment = Alignment.Center) {
            if (art != null) Image(ImageProvider(art), "Cover", GlanceModifier.fillMaxSize().cornerRadius(12.dp), contentScale = ContentScale.Crop)
            else Image(ImageProvider(org.curodav.design.R.drawable.widget_music), null, GlanceModifier.size((side ?: 64.dp) / 2),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer))
        }
    }

    @Composable
    private fun Keys(shown: Shown, size: Dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Key(R.drawable.widget_previous, "Previous", "previous", false, size)
            Spacer(GlanceModifier.width(size / 3))
            Toggle(shown, size)
            Spacer(GlanceModifier.width(size / 3))
            Key(R.drawable.widget_next, "Next", "next", false, size)
        }
    }

    @Composable
    private fun Toggle(shown: Shown, size: Dp) =
        Key(if (shown.playing) R.drawable.widget_pause else R.drawable.widget_play, if (shown.playing) "Pause" else "Play", "toggle", true, size)

    /** A round key; the icon is 9/16 of the circle, so it looks the same at every size. */
    @Composable
    private fun Key(icon: Int, label: String, what: String, main: Boolean, size: Dp) {
        Box(GlanceModifier.size(size).cornerRadius(size / 2).background(if (main) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)
            .clickable(actionRunCallback<PlayerKey>(actionParametersOf(PlayerKey.What to what))), contentAlignment = Alignment.Center) {
            Image(ImageProvider(icon), label, GlanceModifier.size(size * 9 / 16), colorFilter = ColorFilter.tint(if (main) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer))
        }
    }
}

class PlayerKey : ActionCallback {
    @UnstableApi
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        kotlinx.coroutines.withContext(Dispatchers.Main) {
            val app = context.applicationContext
            val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
            val player = suspendCancellableCoroutine<MediaController?> { waiting ->
                future.addListener({ waiting.resume(runCatching { future.get() }.getOrNull()) }, MoreExecutors.directExecutor())
            } ?: return@withContext
            // A player that was closed takes up the kept queue again.
            if (player.mediaItemCount == 0) {
                val store = MusicStore.get(app)
                val kept = store.settings()
                if (kept.queue.isNotEmpty()) {
                    player.setMediaItems(kept.queue.map { MediaItem.Builder().setMediaId(it).build() }, kept.index.coerceIn(kept.queue.indices), kept.position)
                    player.prepare()
                }
            }
            when (parameters[What]) {
                "next" -> player.seekToNext()
                "previous" -> player.seekToPrevious()
                else -> if (player.isPlaying) player.pause() else { player.prepare(); player.play() }
            }
            // The command is on its way before the link is let go.
            kotlinx.coroutines.delay(600)
            player.release()
        }
    }

    companion object { val What = ActionParameters.Key<String>("what") }
}

class PlayerWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = PlayerWidget() }
