package org.curodav.plack

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.VideoFile
import org.curodav.sdk.prepareVideo
import org.curodav.sdk.saveVideoPlace
import org.curodav.sdk.video
import org.curodav.sdk.videoSubtitleUrl
import org.curodav.sdk.videoUrl

/**
 * Plays one film or episode from the server, full screen. The file is streamed as it is first (ExoPlayer opens MKV);
 * only when the phone cannot play it does the server repackage it once. Where playback stops is saved every quarter
 * minute and on leaving; playing to the end lets the server mark the Library entry on.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class VideoActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var client: CurodavClient? = null
    private var player: ExoPlayer? = null
    private var video: VideoFile? = null
    private var triedCopy = false
    private var saving: Job? = null
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(EXTRA_ID, -1)
        client = ConnectionStore(this).load()?.let(::CurodavClient)
        if (id < 0 || client == null) { finish(); return }
        setResult(RESULT_OK)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).run {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val view = PlayerView(this).apply { setBackgroundColor(Color.BLACK); setShowSubtitleButton(true) }
        status = TextView(this).apply { setTextColor(Color.WHITE); gravity = Gravity.CENTER; textSize = 16f; text = intent.getStringExtra(EXTRA_TITLE).orEmpty() }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        })
        val c = client!!
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(false).setDefaultRequestProperties(mapOf("Authorization" to c.authorization))
        val exo = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
        player = exo
        view.player = exo
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) status.text = ""
                if (state == Player.STATE_ENDED) { save(ended = true); finish() }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) save() }
            override fun onPlayerError(error: PlaybackException) { useServerCopy(error) }
        })
        scope.launch {
            val found = try { c.video(id) } catch (e: Exception) {
                if (e is CancellationException) throw e
                status.text = "This video is not on the server any more"; return@launch
            }
            video = found
            play(original = true, startAt = if (found.watched) 0.0 else found.position)
            saving = scope.launch { while (isActive) { delay(15_000); if (exo.isPlaying) save() } }
        }
    }

    private fun play(original: Boolean, startAt: Double) {
        val c = client ?: return
        val v = video ?: return
        val subtitles = v.subtitles.map { s ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(c.videoSubtitleUrl(v.id, s.id))).setMimeType(MimeTypes.TEXT_VTT).setLabel(s.label).build()
        }
        val item = MediaItem.Builder().setUri(c.videoUrl(v.id, original)).setSubtitleConfigurations(subtitles).build()
        player?.run {
            setMediaItem(item, (startAt * 1000).toLong().coerceAtLeast(0))
            prepare()
            playWhenReady = true
        }
    }

    /** The phone could not play the file as it is: ask the server for its repackaged copy, once. */
    private fun useServerCopy(error: PlaybackException) {
        val c = client ?: return
        val v = video ?: return
        if (triedCopy || v.play == "direct") {
            status.text = "This video cannot be played on this phone"; return
        }
        triedCopy = true
        val at = (player?.currentPosition ?: 0L) / 1000.0
        status.text = "Preparing the video for this phone"
        scope.launch {
            try {
                var state = c.prepareVideo(v.id)
                while (state == "running") { delay(3_000); state = c.video(v.id).state }
                if (state != "ready") { status.text = state.ifBlank { "The server could not prepare this video" }; return@launch }
                status.text = ""
                play(original = false, startAt = if (at > 0) at else v.position)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                status.text = "The server could not prepare this video"
            }
        }
    }

    private fun save(ended: Boolean = false) {
        val c = client ?: return
        val v = video ?: return
        val p = player ?: return
        val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.div(1000.0) ?: return
        val position = if (ended) duration else p.currentPosition / 1000.0
        CoroutineScope(Dispatchers.IO).launch {
            withContext(NonCancellable) { runCatching { c.saveVideoPlace(v.id, position, duration) } }
        }
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        saving?.cancel()
        save()
        player?.release(); player = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_ID = "video"
        private const val EXTRA_TITLE = "title"
        fun intent(context: Context, id: Int, title: String): Intent =
            Intent(context, VideoActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title)
    }
}
