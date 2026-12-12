package org.curodav.sound.music

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the screens show of the player. `queue` holds track paths. */
data class Playing(
    val queue: List<String> = emptyList(), val index: Int = 0, val playing: Boolean = false, val loading: Boolean = false,
    val position: Long = 0, val duration: Long = 0, val shuffle: Boolean = false, val repeat: Int = Player.REPEAT_MODE_OFF,
    /** Where previous and next lead, which shuffle moves away from the neighbours; -1 for nowhere. */
    val before: Int = -1, val after: Int = -1,
) {
    val path: String? get() = queue.getOrNull(index)
}

/** The app's hand on the playback service. */
@UnstableApi
class PlayerLink(private val context: Context, private val scope: CoroutineScope) {
    private val state = MutableStateFlow(Playing())
    val playing = state.asStateFlow()
    private var controller: MediaController? = null
    private val waiting = mutableListOf<(MediaController) -> Unit>()
    private var connecting = false
    private var ticking: Job? = null
    /** Whether a song can play now, and what to do when none of those asked for can. */
    var playable: (String) -> Boolean = { true }
    var refused: () -> Unit = {}
    /**
     * Said when a seek is asked of a song that cannot be moved through, which the controller would otherwise drop silently. A
     * stream that arrives without its length (a server older than the 2026-12-10 fix gzipped songs, and Cloudflare dropped the length) has no seek map.
     */
    var unmovable: () -> Unit = {}

    /** Runs `use` on the controller, connecting first when needed. */
    private fun with(use: (MediaController) -> Unit) {
        controller?.takeIf { it.isConnected }?.let { use(it); return }
        waiting.add(use)
        if (connecting) return
        connecting = true
        val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        future.addListener({
            connecting = false
            val made = runCatching { future.get() }.getOrNull() ?: run { waiting.clear(); return@addListener }
            controller = made
            made.addListener(object : Player.Listener { override fun onEvents(player: Player, events: Player.Events) = look(player) })
            waiting.toList().also { waiting.clear() }.forEach { it(made) }
            look(made)
            ticking?.cancel()
            ticking = scope.launch { while (true) { delay(250); controller?.takeIf { it.isPlaying }?.let { p -> state.update { it.copy(position = p.currentPosition) } } } }
        }, MoreExecutors.directExecutor())
    }

    private fun look(p: Player) {
        state.value = Playing((0 until p.mediaItemCount).map { p.getMediaItemAt(it).mediaId }, p.currentMediaItemIndex, p.isPlaying,
            p.playbackState == Player.STATE_BUFFERING, p.currentPosition, p.duration.coerceAtLeast(0), p.shuffleModeEnabled, p.repeatMode,
            p.previousMediaItemIndex, p.nextMediaItemIndex)
    }

    /** Joins a service that is already playing, so the mini player shows after the app is reopened. */
    fun connect() = with { }

    private fun items(paths: List<String>) = paths.map { MediaItem.Builder().setMediaId(it).build() }

    fun play(wanted: List<String>, start: Int = 0, shuffle: Boolean = false, position: Long = 0) {
        if (wanted.isEmpty()) return
        val paths = wanted.filter(playable)
        if (paths.isEmpty() || !shuffle && start > 0 && wanted.getOrNull(start)?.let(playable) == false) return refused()
        val first = paths.indexOf(wanted.getOrNull(start)).coerceAtLeast(0)
        with { c ->
            c.shuffleModeEnabled = shuffle
            c.setMediaItems(items(paths), if (shuffle) paths.indices.random() else first, position)
            c.prepare(); c.play()
        }
    }

    fun playNext(asked: List<String>) = with { c -> val paths = asked.filter(playable); if (paths.isEmpty()) return@with refused(); if (c.mediaItemCount == 0) { c.setMediaItems(items(paths)); c.prepare(); c.play() } else c.addMediaItems(c.currentMediaItemIndex + 1, items(paths)) }
    fun addToQueue(asked: List<String>) = with { c -> val paths = asked.filter(playable); if (paths.isEmpty()) return@with refused(); if (c.mediaItemCount == 0) { c.setMediaItems(items(paths)); c.prepare() } else c.addMediaItems(items(paths)) }
    fun toggle() = with { c -> if (c.isPlaying) c.pause() else { if (c.playbackState == Player.STATE_IDLE) c.prepare(); c.play() } }
    fun next() = with { it.seekToNext() }
    fun previous() = with { it.seekToPrevious() }
    fun seek(to: Long) = with {
        if (!it.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) return@with unmovable()
        it.seekTo(to); state.update { s -> s.copy(position = to) }
    }
    fun jump(index: Int) = with { it.seekTo(index, 0); it.play() }
    fun shuffle() = with { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun repeat() = with { it.repeatMode = when (it.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF } }
    fun move(from: Int, to: Int) = with { if (from in 0 until it.mediaItemCount && to in 0 until it.mediaItemCount) it.moveMediaItem(from, to) }
    /** Puts a song back where it was taken from. */
    fun insert(index: Int, path: String) = with { it.addMediaItems(index.coerceIn(0, it.mediaItemCount), items(listOf(path))) }
    /** Skips back to the song before, even late into this one. */
    fun earlier() = with { it.seekToPreviousMediaItem() }
    fun remove(index: Int) = with { if (index in 0 until it.mediaItemCount) it.removeMediaItem(index) }
    fun stop() = with { it.stop(); it.clearMediaItems() }

    fun release() { ticking?.cancel(); controller?.release(); controller = null }
}
