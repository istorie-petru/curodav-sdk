package org.curodav.sound.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.ColorFilter
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.curodav.design.CurodavApp
import org.curodav.design.CurodavWidgetTheme
import org.curodav.design.WidgetLine
import org.curodav.design.WidgetPanel
import org.curodav.design.WidgetSizes
import org.curodav.design.WidgetTitle
import org.curodav.sound.MainActivity
import org.curodav.sound.R
import kotlin.coroutines.resume

/** What the home screen widget shows. */
data class Shown(val title: String = "", val artist: String = "", val playing: Boolean = false)

/** The player's word to its widgets. */
object PlayerWidgets {
    val now = MutableStateFlow<Shown?>(null)

    fun show(context: Context, item: MediaItem?, playing: Boolean) {
        now.value = item?.let { Shown(it.mediaMetadata.title?.toString().orEmpty(), it.mediaMetadata.artist?.toString().orEmpty(), playing) }
        val app = context.applicationContext
        // A widget is only a mirror: failing to draw it must never disturb the music.
        CoroutineScope(Dispatchers.Default).launch { runCatching { PlayerWidget().updateAll(app) } }
    }

    /** Before the player runs, the song it would resume. */
    fun kept(context: Context): Shown {
        val store = MusicStore.get(context)
        val settings = store.settings()
        val track = settings.queue.getOrNull(settings.index)?.let { path -> store.tracks.firstOrNull { it.path == path } }
        return Shown(track?.title.orEmpty(), track?.artist.orEmpty())
    }
}

/** A small player: the song, and previous, play or pause, next. */
class PlayerWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val live by PlayerWidgets.now.collectAsState()
            CurodavWidgetTheme(CurodavApp.Sound) { WidgetPanel(actionStartActivity(Intent(context, MainActivity::class.java))) { Content(live ?: PlayerWidgets.kept(context)) } }
        }
    }

    @Composable
    private fun Content(shown: Shown) {
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            if (shown.title.isEmpty()) WidgetLine("Nothing played yet", secondary = true)
            else { WidgetTitle(shown.title); WidgetLine(shown.artist, secondary = true, size = 12.sp) }
            Spacer(GlanceModifier.size(8.dp))
            Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Key(R.drawable.widget_previous, "Previous", "previous", false)
                Spacer(GlanceModifier.width(14.dp))
                Key(if (shown.playing) R.drawable.widget_pause else R.drawable.widget_play, if (shown.playing) "Pause" else "Play", "toggle", true)
                Spacer(GlanceModifier.width(14.dp))
                Key(R.drawable.widget_next, "Next", "next", false)
            }
        }
    }

    @Composable
    private fun Key(icon: Int, label: String, what: String, main: Boolean) {
        Box(GlanceModifier.size(40.dp).cornerRadius(20.dp).background(if (main) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)
            .clickable(actionRunCallback<PlayerKey>(actionParametersOf(PlayerKey.What to what))), contentAlignment = Alignment.Center) {
            Image(ImageProvider(icon), label, GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(if (main) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer))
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
