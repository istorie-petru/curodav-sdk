package org.curodav.sound.music

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.curodav.sound.MainActivity
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.Play
import org.curodav.sdk.Track
import org.curodav.sdk.streamUrl
import org.curodav.sdk.trackCoverUrl

/** One track as the player and Android Auto see it. A downloaded file is used before the server. */
@UnstableApi
fun playable(track: Track, store: MusicStore, client: CurodavClient?): MediaItem {
    val file = store.file(track)
    val uri = if (file.exists()) Uri.fromFile(file) else client?.let { Uri.parse(it.streamUrl(track)) }
    return MediaItem.Builder().setMediaId(track.path).setUri(uri)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).setAlbumArtist(track.albumartist)
            .setArtworkUri(client?.takeIf { track.has_cover }?.let { Uri.parse(it.trackCoverUrl(track, 600)) }).setIsPlayable(true).setIsBrowsable(false).build())
        .build()
}

/**
 * Plays music, also with the app closed: the notification, lock screen, headset buttons and Android Auto all talk to this
 * service. It records a play once half a track (or four minutes) has been heard.
 */
@UnstableApi
class PlaybackService : MediaLibraryService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private lateinit var store: MusicStore
    private var client: CurodavClient? = null
    private val equalizer = EqualizerProcessor()
    private var heardId = ""
    private var heardMs = 0L
    private var counted = false

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(androidx.media3.session.DefaultMediaNotificationProvider(this).apply { setSmallIcon(org.curodav.sound.R.drawable.ic_notification) })
        store = MusicStore.get(this)
        val connection = ConnectionStore(this).load()
        client = connection?.let { CurodavClient(it) }
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(client?.let { mapOf("Authorization" to it.authorization) }.orEmpty())
        val data = DefaultDataSource.Factory(this, http)
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: android.content.Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(equalizer)).build()
        }
        player = ExoPlayer.Builder(this, renderers)
            // Files without a seek table (bare AAC, some MP3) can still be moved through, judged by their bit rate.
            .setMediaSourceFactory(DefaultMediaSourceFactory(data, androidx.media3.extractor.DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        applySettings()
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { started(); remember(); PlayerWidgets.show(this@PlaybackService, mediaItem, player.isPlaying) }
            override fun onTracksChanged(tracks: Tracks) = level(tracks)
            override fun onIsPlayingChanged(isPlaying: Boolean) { remember(); PlayerWidgets.show(this@PlaybackService, player.currentMediaItem, isPlaying) }
            override fun onPlaybackStateChanged(playbackState: Int) {
                // "End of this song" also holds for the last song of the queue.
                if (playbackState == Player.STATE_ENDED) sleepAfterTrack = false
            }
            override fun onPlayerError(error: PlaybackException) {
                // A track that cannot be played is passed over; the app says which.
                lastError = player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
                if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare() }
            }
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        session = MediaLibrarySession.Builder(this, player, Browse()).setSessionActivity(open)
            .setBitmapLoader(CacheBitmapLoader(DataSourceBitmapLoader(MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor()), data)))
            .build()
        instance = this
        scope.launch {
            var ticks = 0
            while (isActive) {
                delay(1000)
                if (player.isPlaying) {
                    heardMs += 1000
                    if (!counted && Music.counts(heardMs, player.duration.coerceAtLeast(0))) record()
                    if (++ticks % 10 == 0) remember()
                }
                val end = sleepAt
                if (end != 0L && System.currentTimeMillis() >= end) { sleepAt = 0; if (finishSong && player.isPlaying) sleepAfterTrack = true else player.pause() }
            }
        }
    }

    private fun started() {
        // A repeated track counts again.
        heardId = player.currentMediaItem?.mediaId.orEmpty()
        heardMs = 0
        counted = false
        if (sleepAfterTrack) { sleepAfterTrack = false; player.pause() }
    }

    private fun record() {
        counted = true
        val path = heardId.ifEmpty { player.currentMediaItem?.mediaId ?: return }
        store.addPlay(Play(UUID.randomUUID().toString(), path, Instant.now().toString(), LocalDate.now().toString(), (player.duration.coerceAtLeast(heardMs) / 1000).toInt()))
        val c = client ?: return
        scope.launch(Dispatchers.IO) { runCatching { store.sendPlays(c) } }
    }

    private fun remember() {
        if (player.mediaItemCount == 0) return
        val queue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        scope.launch(Dispatchers.IO) { store.change { it.copy(queue = queue, index = index, position = position) } }
    }

    /** ReplayGain written in the file turns loud tracks down to an even level. */
    private fun level(tracks: Tracks) {
        var gain: Float? = null
        for (group in tracks.groups) for (i in 0 until group.length) {
            val metadata = group.getTrackFormat(i).metadata ?: continue
            for (e in 0 until metadata.length()) {
                val entry = metadata.get(e)
                val value = when {
                    entry is VorbisComment && entry.key.equals("REPLAYGAIN_TRACK_GAIN", true) -> entry.value
                    entry is TextInformationFrame && entry.description.equals("REPLAYGAIN_TRACK_GAIN", true) -> entry.values.firstOrNull()
                    else -> null
                }
                value?.trim()?.removeSuffix("dB")?.removeSuffix("db")?.trim()?.toFloatOrNull()?.let { gain = it }
            }
        }
        trackGain = gain
        player.volume = if (store.settings().replayGain) gain?.let { 10f.pow(it / 20f).coerceAtMost(1f) } ?: 1f else 1f
    }

    private var trackGain: Float? = null

    fun applySettings() {
        val s = store.settings()
        equalizer.set(if (s.equalizer) s.bands else Bands.flat)
        if (::player.isInitialized) player.volume = if (s.replayGain) trackGain?.let { 10f.pow(it / 20f).coerceAtMost(1f) } ?: 1f else 1f
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        PlayerWidgets.show(this, player.currentMediaItem, false)
        instance = null
        scope.cancel()
        session.release()
        player.release()
        client?.close()
        super.onDestroy()
    }

    /** The folders a car shows: playlists, collections, recent albums and all albums. */
    private inner class Browse : MediaLibrarySession.Callback {
        private fun folder(id: String, title: String, subtitle: String = "") = MediaItem.Builder().setMediaId(id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setSubtitle(subtitle).setIsBrowsable(true).setIsPlayable(false).build()).build()

        private fun listed(id: String): List<Track> {
            val tracks = store.tracks
            return when {
                id.startsWith("playlist:") -> store.playlists.items.firstOrNull { it.uid == id.removePrefix("playlist:") }?.let { Music.named(tracks, it.tracks) }
                id.startsWith("collection:") -> store.playlists.collections.firstOrNull { it.key == id.removePrefix("collection:") }?.let { Music.named(tracks, it.tracks) }
                else -> Music.group(tracks, id)?.tracks
            }.orEmpty()
        }

        private fun children(id: String): List<MediaItem> = when (id) {
            ROOT -> listOf(folder("playlists", "Playlists"), folder("recent", "Recently added"), folder("albums", "Albums"))
            "playlists" -> store.playlists.items.map { folder("playlist:${it.uid}", it.name) } + store.playlists.collections.map { folder("collection:${it.key}", it.name) }
            "recent" -> Music.recentAlbums(store.tracks).take(50).map { folder(it.key, it.title, it.subtitle) }
            "albums" -> Music.albums(store.tracks).map { folder(it.key, it.title, it.subtitle) }
            else -> listed(id).map { playable(it, store, client) }
        }

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "Curodav"), params))

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val all = children(parentId)
            val from = (page.toLong() * pageSize).coerceAtMost(all.size.toLong()).toInt()
            return Futures.immediateFuture(LibraryResult.ofItemList(all.subList(from, (from.toLong() + pageSize).coerceAtMost(all.size.toLong()).toInt()), params))
        }

        /** Controllers send ids; the address of each track is filled in here. */
        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> {
            val byPath = store.tracks.associateBy { it.path }
            return Futures.immediateFuture(mediaItems.mapNotNull { item -> byPath[item.mediaId]?.let { playable(it, store, client) } }.toMutableList())
        }

        /**
         * The same, for a whole new queue: songs the index no longer has are left out, so the song asked to start is looked up
         * again among those kept. The start index as sent would point past the end, or at another song, and the player throws.
         */
        override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int,
                                     startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val byPath = store.tracks.associateBy { it.path }
            val kept = mediaItems.withIndex().mapNotNull { (i, item) -> byPath[item.mediaId]?.let { i to playable(it, store, client) } }
            val start = if (startIndex == C.INDEX_UNSET) C.INDEX_UNSET else kept.indexOfFirst { it.first >= startIndex }.let { if (it < 0) 0 else it }
            val moved = start != C.INDEX_UNSET && kept.getOrNull(start)?.first != startIndex
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(kept.map { it.second }, if (kept.isEmpty()) C.INDEX_UNSET else start,
                if (moved) 0 else startPositionMs))
        }

        override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val s = store.settings()
            val items = Music.named(store.tracks, s.queue).map { playable(it, store, client) }
            return if (items.isEmpty()) Futures.immediateFailedFuture(UnsupportedOperationException())
            else Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(items, s.index.coerceIn(items.indices), s.position))
        }
    }

    companion object {
        private const val ROOT = "root"
        /** The running service, for settings that change while it plays. */
        @Volatile var instance: PlaybackService? = null
        @Volatile var sleepAt = 0L
        @Volatile var sleepAfterTrack = false
        /** Whether a timer that runs out lets the song end first. */
        @Volatile var finishSong = false
        @Volatile var lastError = ""
    }
}
