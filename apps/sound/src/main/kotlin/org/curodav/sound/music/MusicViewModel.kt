package org.curodav.sound.music

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.curodav.sound.Downloads
import org.curodav.sound.MUSIC_DOWNLOADS
import org.curodav.sound.PATH_TAG
import org.curodav.sound.WIFI_TAG
import androidx.work.NetworkType
import org.curodav.sdk.ApiException
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.ListeningStats
import org.curodav.sdk.Lyrics
import org.curodav.sdk.Playlist
import org.curodav.sdk.Playlists
import org.curodav.sdk.Rules
import org.curodav.sdk.Track
import org.curodav.sdk.changePlaylist
import org.curodav.sdk.deletePlaylist
import org.curodav.sdk.listeningStats
import org.curodav.sdk.lyrics
import org.curodav.sdk.newPlaylist
import org.curodav.sdk.playlists
import org.curodav.sdk.restorePlaylist
import org.curodav.sdk.setFavourite
import org.curodav.sdk.lyricsOnlineState
import org.curodav.sdk.setLyricsOnline
import org.curodav.sdk.setPlaylistPicture
import org.curodav.sdk.trackIndex

data class MusicState(
    val tracks: List<Track> = emptyList(),
    val playlists: Playlists = Playlists(),
    /** Artists with a picture of their own (set on the web), each with the picture's time. */
    val artistPictures: Map<String, Long> = emptyMap(),
    val settings: PlayerSettings = PlayerSettings(),
    /** Downloads under way: how many tracks are left. */
    val downloading: Int = 0,
    val files: Int = 0,
    /** Songs waiting to be downloaded or downloading, and songs whose download failed. */
    val queue: List<QueuedSong> = emptyList(),
    val failed: List<QueuedSong> = emptyList(),
    val lyrics: Pair<String, Lyrics>? = null,
    /** Whether the server may ask for lyrics online; not known until it has said. */
    val online: Boolean? = null,
    val stats: Pair<String, ListeningStats>? = null,
    val message: String? = null,
    /** A playlist just removed, which can be brought back. */
    val removed: Playlist? = null,
    /** No network, or the server did not answer: only the songs on the phone can play. */
    val offline: Boolean = false,
    val refreshing: Boolean = false,
    /** The figures of the year in review, apart from those of the Statistics page. */
    val review: Pair<String, ListeningStats>? = null,
)

@UnstableApi
class MusicViewModel(app: Application) : AndroidViewModel(app) {
    private val connections = ConnectionStore(app)
    val store = MusicStore.get(app)
    private var client: CurodavClient? = null
    private var address: String? = null
    private val _state = MutableStateFlow(MusicState(store.tracks, store.playlists, store.artistPictures, store.settings()))
    val state = _state.asStateFlow()
    val player = PlayerLink(app, viewModelScope)

    private var readAt = 0L
    private var network = true
    private val unwatch: () -> Unit

    init {
        // What is kept on the phone is read once, away from the main thread; the pages then ask it from memory.
        viewModelScope.launch(Dispatchers.IO) { store.rescanKept(); _state.update { it.copy(files = it.files + 1) } }
        watchDownloads()
        player.playable = { path -> !_state.value.offline || _state.value.tracks.firstOrNull { it.path == path }?.let { store.kept(it) } == true }
        player.refused = { say("Not on this phone. Connect to play it.") }
        player.unmovable = { say("This song can't be moved through while it streams. Keep it on this phone, or update the server.") }
        unwatch = org.curodav.design.watchNetwork(app) { online ->
            viewModelScope.launch {
                if (online == network) return@launch
                network = online
                if (online) refresh() else _state.update { it.copy(offline = true) }
            }
        }
    }

    override fun onCleared() { unwatch(); player.release(); client?.close() }

    /** On coming back to the app, a list older than five minutes is read again. */
    fun refreshIfOld() { if (System.currentTimeMillis() - readAt > 5 * 60_000L) refresh() }

    /** Called whenever the app is connected; a first call joins a running player and fetches the index. */
    fun connected() {
        val connection = connections.load() ?: return
        if (address == connection.baseUrl + connection.token) return
        address = connection.baseUrl + connection.token
        client?.close(); client = CurodavClient(connection)
        player.connect()
        refresh()
    }

    fun signedOut() {
        Downloads.cancelTracks(getApplication())
        player.stop(); store.clear(); address = null; client?.close(); client = null
        _state.value = MusicState()
    }

    fun refresh() {
        val c = client ?: return
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            try {
                withContext(Dispatchers.IO) { store.sendPlays(c) }
                val index = c.trackIndex()
                val tracks = index.items
                val playlists = c.playlists()
                withContext(Dispatchers.IO) { store.follow(index.moved); store.keepTracks(tracks); store.keepPlaylists(playlists); store.keepArtistPictures(index.artist_pictures) }
                readAt = System.currentTimeMillis()
                _state.update { it.copy(tracks = tracks, playlists = playlists, artistPictures = index.artist_pictures, offline = false, refreshing = false) }
                keepPlaylistSongs()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // A token without the media switches, an old server or no connection: the kept copy stays.
                _state.update { it.copy(offline = e is java.io.IOException, refreshing = false) }
                if (_state.value.tracks.isEmpty() && e !is ApiException) say("The music list could not be fetched")
            }
        }
    }

    /** Sends waiting plays and reads the playlists and collections again, since listening changes them. */
    fun refreshCollections() {
        val c = client ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { store.sendPlays(c) }; c.playlists() }.onSuccess { found ->
                withContext(Dispatchers.IO) { store.keepPlaylists(found) }
                _state.update { it.copy(playlists = found) }
                keepPlaylistSongs()
            }.onFailure { if (it is CancellationException) throw it }
        }
    }

    fun say(message: String) = _state.update { it.copy(message = message) }
    fun clearMessage() = _state.update { it.copy(message = null) }

    private fun act(done: String? = null, call: suspend (CurodavClient) -> Unit) {
        val c = client ?: return
        viewModelScope.launch {
            try {
                call(c)
                val playlists = c.playlists()
                withContext(Dispatchers.IO) { store.keepPlaylists(playlists) }
                _state.update { it.copy(playlists = playlists, message = done) }
                keepPlaylistSongs()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                say("This needs a connection to the server")
            }
        }
    }

    fun favourite(path: String) {
        val on = _state.value.tracks.firstOrNull { it.path == path }?.favourite != true
        val c = client ?: return
        viewModelScope.launch {
            try {
                c.setFavourite(path, on)
                val tracks = _state.value.tracks.map { if (it.path == path) it.copy(favourite = on) else it }
                withContext(Dispatchers.IO) { store.keepTracks(tracks) }
                _state.update { it.copy(tracks = tracks) }
                refresh()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                say("This needs a connection to the server")
            }
        }
    }

    fun create(name: String, tracks: List<String>? = null, rules: Rules? = null) = act("“$name” made") { it.newPlaylist(UUID.randomUUID().toString(), name, tracks, rules) }
    fun addTo(playlist: Playlist, paths: List<String>) = act("Added to ${playlist.name}") { c -> c.changePlaylist(playlist.uid, tracks = playlist.tracks + paths) }
    fun change(uid: String, name: String? = null, description: String? = null, tracks: List<String>? = null, rules: Rules? = null) = act { it.changePlaylist(uid, name, description, tracks, rules) }

    fun picture(uid: String, uri: Uri?) = act { c ->
        val bytes = uri?.let { withContext(Dispatchers.IO) { getApplication<Application>().contentResolver.openInputStream(it)?.use { s -> s.readBytes() } } } ?: return@act
        c.setPlaylistPicture(uid, bytes)
    }

    fun delete(playlist: Playlist) = act { it.deletePlaylist(playlist.uid); _state.update { s -> s.copy(removed = playlist) } }
    fun undoDelete() { val gone = _state.value.removed ?: return; _state.update { it.copy(removed = null) }; act { it.restorePlaylist(gone.uid) } }
    fun forgetRemoved() = _state.update { it.copy(removed = null) }

    /** Keeps songs for listening without a connection; it goes on when the app is left. */
    fun download(tracks: List<Track>) {
        val wanted = tracks.filter { !store.kept(it) }
        if (wanted.isEmpty()) { say("Already on this device"); return }
        Downloads.queueTracks(getApplication(), wanted)
        say(if (wanted.size == 1) "Downloading 1 song" else "Downloading ${wanted.size} songs")
    }

    private fun watchDownloads() {
        viewModelScope.launch {
            var done = emptySet<UUID>()
            var first = true
            WorkManager.getInstance(getApplication<Application>()).getWorkInfosByTagFlow(MUSIC_DOWNLOADS).collect { infos ->
                val finished = infos.filter { it.state.isFinished }
                val failed = finished.any { it.state == WorkInfo.State.FAILED && it.id !in done }
                done = finished.map { it.id }.toSet()
                val left = infos.size - finished.size
                val works = infos.mapNotNull { info ->
                    val path = info.tags.firstOrNull { it.startsWith(PATH_TAG) }?.removePrefix(PATH_TAG) ?: return@mapNotNull null
                    DownloadQueue.Work(path, info.state, WIFI_TAG in info.tags || info.constraints.requiredNetworkType == NetworkType.UNMETERED)
                }
                val (queue, lost) = DownloadQueue.rows(works)
                withContext(Dispatchers.IO) { store.rescanKept() }
                val gone = lost.filter { f -> _state.value.tracks.firstOrNull { it.path == f.path }?.let { store.kept(it) } != true }
                _state.update { it.copy(downloading = left, files = it.files + 1, queue = queue, failed = gone,
                    message = if (failed && !first) "A song could not be downloaded" else it.message) }
                first = false
            }
        }
    }

    private val comesBack = "Playlist songs come back on the next refresh while keeping playlists is on"

    private fun inPlaylists(paths: Collection<String>): Boolean {
        val state = _state.value
        return state.settings.keepPlaylists && state.playlists.items.any { p -> p.tracks.any { it in paths } }
    }

    fun cancelQueued(path: String) {
        Downloads.cancelTrack(getApplication(), path)
        if (inPlaylists(listOf(path))) say(comesBack)
    }

    fun cancelQueue() {
        val paths = _state.value.queue.map { it.path }
        Downloads.cancelTracks(getApplication())
        say(if (inPlaylists(paths)) comesBack else "Download queue emptied")
    }

    /** Songs waiting for Wi-Fi download on any connection; songs that failed are asked for once more. */
    fun downloadNow(paths: List<String>) {
        val tracks = Music.named(_state.value.tracks, paths).filter { !store.kept(it) }
        if (tracks.isNotEmpty()) Downloads.queueTracks(getApplication(), tracks)
    }

    fun keepPlaylists(on: Boolean) {
        settings { it.copy(keepPlaylists = on) }
        if (on) keepPlaylistSongs()
    }

    /** Queues the playlist songs that are not on the phone yet; what is already waiting stays as it is. */
    private fun keepPlaylistSongs() {
        if (!_state.value.settings.keepPlaylists) return
        viewModelScope.launch(Dispatchers.IO) {
            val state = _state.value
            val wanted = Music.named(state.tracks, state.playlists.items.flatMap { it.tracks }.distinct()).filter { !store.kept(it) }
            if (wanted.isNotEmpty()) Downloads.queueTracks(getApplication(), wanted, wifi = true)
        }
    }

    fun removeDownloads(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) { tracks.forEach { store.file(it).delete() }; store.rescanKept(); _state.update { it.copy(files = it.files + 1) } }
    }

    private fun settings(change: (PlayerSettings) -> PlayerSettings) {
        val next = store.change(change)
        _state.update { it.copy(settings = next) }
        PlaybackService.instance?.applySettings()
    }

    fun replayGain(on: Boolean) = settings { it.copy(replayGain = on) }
    fun equalizer(on: Boolean) = settings { it.copy(equalizer = on) }
    fun bands(next: List<Float>) = settings { it.copy(equalizer = true, bands = next) }

    fun loadLyrics(track: Track, again: Boolean = false) {
        val c = client
        val kept = java.io.File(store.file(track).path + ".lyrics")
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        _state.update { it.copy(lyrics = null) }
        viewModelScope.launch {
            val found = runCatching { c!!.lyrics(track, again) }.onSuccess { l ->
                withContext(Dispatchers.IO) { kept.parentFile?.mkdirs(); kept.writeText(json.encodeToString(Lyrics.serializer(), l)) }
            }.getOrElse { if (it is CancellationException) throw it; runCatching { json.decodeFromString(Lyrics.serializer(), kept.readText()) }.getOrDefault(Lyrics()) }
            _state.update { it.copy(lyrics = track.path to found, online = found.online.takeIf { found.source.isNotEmpty() || found.online } ?: it.online) }
        }
    }

    fun readLyricsOnline() {
        val c = client ?: return
        viewModelScope.launch { runCatching { c.lyricsOnlineState() }.onSuccess { on -> _state.update { it.copy(online = on) } } }
    }

    fun lyricsOnline(on: Boolean, then: Track? = null) = act {
        it.setLyricsOnline(on)
        _state.update { s -> s.copy(online = on) }
        if (then != null) loadLyrics(then, again = true)
    }

    fun loadReview(range: String) {
        val c = client ?: return
        viewModelScope.launch {
            runCatching { c.listeningStats(range) }.onSuccess { s -> _state.update { it.copy(review = range to s) } }.onFailure { if (it is CancellationException) throw it }
        }
    }

    fun loadStats(range: String) {
        val c = client ?: return
        _state.update { it.copy(stats = null) }
        viewModelScope.launch {
            runCatching { c.listeningStats(range) }.onSuccess { s -> _state.update { it.copy(stats = range to s) } }.onFailure { if (it is CancellationException) throw it }
        }
    }
}
