package org.curodav.plack

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.curodav.plack.reader.Book
import org.curodav.sdk.ApiException
import org.curodav.sdk.Bookmark
import org.curodav.sdk.addBookmark
import org.curodav.sdk.removeBookmark
import org.curodav.sdk.BookFile
import org.curodav.sdk.Lookup
import org.curodav.sdk.Lookups
import org.curodav.sdk.Rating
import org.curodav.sdk.lookups
import org.curodav.sdk.rating
import org.curodav.sdk.setRating
import org.curodav.sdk.Citation
import org.curodav.sdk.ReadingStats
import org.curodav.sdk.addReadingTime
import org.curodav.sdk.citation
import org.curodav.sdk.readingStats
import org.curodav.sdk.setStatus
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.Highlight
import org.curodav.sdk.MediaItem
import org.curodav.sdk.ReadingPlace
import org.curodav.sdk.addHighlight
import org.curodav.sdk.downloadBook
import org.curodav.sdk.mediaItems
import org.curodav.sdk.reading
import org.curodav.sdk.removeHighlight
import org.curodav.sdk.savePosition
import org.curodav.sdk.VideoFile
import org.curodav.sdk.videos

/** Formats the native reader opens. A CBR arrives from the server as a CBZ. */
val READABLE = Book.FORMATS + listOf("PDF", "CBZ", "CBR", "CB7")

fun MediaItem.readableFile(): BookFile? = files.filter { it.format in READABLE }.minByOrNull { READABLE.indexOf(it.format) }

data class OpenBook(val item: MediaItem, val file: File, val format: String, val reading: LocalReading, val elsewhere: ReadingPlace? = null, val edition: String = "")

/** A screen over the tabs. */
sealed interface Screen {
    data class Item(val uid: String) : Screen
    data class Series(val name: String) : Screen
    data object Add : Screen
    data object Statistics : Screen
    data object Review : Screen
    data object Downloads : Screen
    data object Settings : Screen
    data object About : Screen
}

enum class Tab { Home, Library, Tracking, More }

data class MediaState(
    val connection: Connection? = null,
    val items: List<MediaItem> = emptyList(),
    val tab: Tab = Tab.Home,
    val screens: List<Screen> = emptyList(),
    /** The device's copies changed; screens that list them read again. */
    val downloads: Int = 0,
    val citation: Pair<String, Citation>? = null,
    val stats: Pair<String, ReadingStats>? = null,
    val loading: Boolean = false,
    val opening: String? = null,
    val open: OpenBook? = null,
    val message: String? = null,
    val offline: Boolean = false,
    /** Downloads waiting or running, by [downloadKey]. */
    val queued: Set<String> = emptySet(),
    val rating: Pair<String, Rating>? = null,
    val lookups: List<Lookup> = emptyList(),
    val review: Pair<String, ReadingStats>? = null,
    /** The server's video files of one film or series entry, by entry uid. */
    val videos: Pair<String, List<VideoFile>>? = null,
)

class MediaViewModel(app: Application) : AndroidViewModel(app) {
    private val connections = ConnectionStore(app)
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = File(app.filesDir, "catalogue.json")
    private val lookupsFile = File(app.filesDir, "lookups.json")
    private val store = ReadingStore(File(app.filesDir, "reading"))
    val settingsStore = SettingsStore(app)
    private val sending = Mutex()
    private var client: CurodavClient? = null
    private val _state = MutableStateFlow(MediaState(connection = connections.load()))
    val state = _state.asStateFlow()

    init {
        _state.value.connection?.let { client = CurodavClient(it) }
        runCatching { json.decodeFromString(ListSerializer(MediaItem.serializer()), cache.readText()) }.onSuccess { kept -> _state.update { it.copy(items = kept) } }
        runCatching { json.decodeFromString(Lookups.serializer(), lookupsFile.readText()) }.onSuccess { kept -> _state.update { it.copy(lookups = kept.items) } }
        watchDownloads()
        if (client != null) refresh()
    }

    private fun loadLookups(c: CurodavClient) {
        viewModelScope.launch {
            runCatching { c.lookups() }.onSuccess { found ->
                lookupsFile.writeText(json.encodeToString(Lookups.serializer(), Lookups(found)))
                _state.update { it.copy(lookups = found) }
            }.onFailure { if (it is CancellationException) throw it }
        }
    }

    fun loadRating(uid: String) {
        _state.update { if (it.rating?.first != uid) it.copy(rating = null) else it }
        val c = client ?: return
        viewModelScope.launch {
            runCatching { c.rating(uid) }.onSuccess { found -> _state.update { it.copy(rating = uid to found) } }.onFailure { if (it is CancellationException) throw it }
        }
    }

    fun rate(uid: String, rating: Double?, criteria: Map<String, Double>) {
        val c = client ?: return
        viewModelScope.launch {
            try {
                c.setRating(uid, rating, criteria)
                loadRating(uid)
                say("Rating saved")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                say(explain(e))
            }
        }
    }

    fun connect(connection: Connection) {
        val next = CurodavClient(connection)
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            try {
                val items = next.mediaItems()
                connections.save(connection); client?.close(); client = next
                keep(items)
                _state.update { it.copy(connection = connection, items = items, loading = false, offline = false) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                next.close()
                _state.update { it.copy(loading = false, message = explain(e)) }
            }
        }
    }

    private fun keep(items: List<MediaItem>) {
        cache.writeText(json.encodeToString(ListSerializer(MediaItem.serializer()), items))
        ContinueWidget.refresh(getApplication())
    }

    private var readAt = 0L

    /** On coming back to the app, a library older than five minutes is read again. */
    fun refreshIfOld() { if (!_state.value.loading && System.currentTimeMillis() - readAt > 5 * 60_000L) refresh() }

    fun loadReview(range: String) {
        val c = client ?: return
        viewModelScope.launch {
            runCatching { c.readingStats(range) }.onSuccess { found -> _state.update { it.copy(review = range to found, offline = false) } }
                .onFailure { e -> if (e is CancellationException) throw e; _state.update { it.copy(offline = e is java.io.IOException) } }
        }
    }

    fun refresh() {
        val c = client ?: return
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            try {
                val items = c.mediaItems()
                keep(items)
                readAt = System.currentTimeMillis()
                _state.update { it.copy(items = items, loading = false, offline = false) }
                loadLookups(c)
                store.pending().forEach { send(it) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(loading = false, offline = true, message = explain(e)) }
            }
        }
    }

    val server: CurodavClient? get() = client
    fun tab(tab: Tab) = _state.update { it.copy(tab = tab, screens = emptyList()) }
    fun show(screen: Screen) = _state.update { it.copy(screens = it.screens + screen) }
    fun back() = _state.update { if (it.screens.isNotEmpty()) it.copy(screens = it.screens.dropLast(1)) else it.copy(tab = Tab.Home) }
    fun clearMessage() = _state.update { it.copy(message = null) }
    fun say(message: String) = _state.update { it.copy(message = message) }

    fun disconnect() {
        Downloads.cancelAll(getApplication())
        connections.clear(); client?.close(); client = null
        cache.delete(); lookupsFile.delete()
        _state.value = MediaState()
    }

    /** The films or episodes of an entry on the server; an older server without videos answers none. */
    fun loadVideos(uid: String) {
        val c = client ?: return
        viewModelScope.launch {
            val found = try { c.videos(uid) } catch (e: Exception) { if (e is CancellationException) throw e; emptyList() }
            _state.update { it.copy(videos = uid to found) }
        }
    }

    /** Back from the player: where it stopped, and the entry's status and progress, which watching may have moved on. */
    fun afterWatching(uid: String) { loadVideos(uid); refresh() }

    fun setStatus(uid: String, status: String) {
        val c = client ?: return
        viewModelScope.launch {
            try {
                c.setStatus(uid, status)
                val items = _state.value.items.map { if (it.uid == uid) it.copy(status = status) else it }
                keep(items)
                _state.update { it.copy(items = items) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                say(explain(e))
            }
        }
    }

    private fun citationFile(uid: String, edition: String) = citationTarget(getApplication(), uid, edition)

    /** The kept citation at once, then the server's, which is kept for copying offline. */
    fun loadCitation(uid: String, edition: String = "") {
        val file = citationFile(uid, edition)
        val kept = runCatching { json.decodeFromString(Citation.serializer(), file.readText()) }.getOrNull()
        _state.update { it.copy(citation = kept?.let { c -> uid to c }) }
        val c = client ?: return
        viewModelScope.launch {
            runCatching { c.citation(uid, edition) }.onSuccess { fresh ->
                file.parentFile?.mkdirs()
                file.writeText(json.encodeToString(Citation.serializer(), fresh))
                _state.update { it.copy(citation = uid to fresh) }
            }.onFailure { if (it is CancellationException) throw it }
        }
    }

    fun loadStats(range: String) {
        val c = client ?: return
        _state.update { it.copy(stats = null) }
        viewModelScope.launch {
            try {
                val found = c.readingStats(range)
                _state.update { it.copy(stats = range to found) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                say(explain(e))
            }
        }
    }

    fun readFor(seconds: Int) {
        val uid = _state.value.open?.item?.uid ?: return
        change { it.timed(java.time.LocalDate.now().toString(), seconds) }
        viewModelScope.launch { send(uid) }
    }

    fun reading(uid: String) = store.load(uid)

    private fun local(item: MediaItem, file: BookFile) = bookTarget(getApplication(), item.uid, file)

    fun isDownloaded(item: MediaItem, file: BookFile? = item.readableFile()) = file?.let { local(item, it).first.exists() } == true

    /** The books kept on this phone, each with its size. */
    fun downloaded(): List<Triple<MediaItem, BookFile, Long>> = _state.value.items.flatMap { item ->
        item.files.filter { it.format in READABLE }.mapNotNull { file -> local(item, file).first.takeIf { it.exists() }?.let { Triple(item, file, it.length()) } }
    }

    fun removeDownload(item: MediaItem, file: BookFile) {
        local(item, file).first.delete()
        _state.update { it.copy(downloads = it.downloads + 1) }
    }

    /** Keeps a book for reading without a connection; it goes on in the background. */
    fun download(item: MediaItem, wanted: BookFile) = Downloads.queue(getApplication(), item.uid, wanted, item.title)

    fun cancelDownload(item: MediaItem, file: BookFile) { Downloads.cancel(getApplication(), downloadKey(item.uid, file)) }

    private fun watchDownloads() {
        viewModelScope.launch {
            var done = emptySet<java.util.UUID>()
            var first = true
            androidx.work.WorkManager.getInstance(getApplication<Application>()).getWorkInfosByTagFlow(DOWNLOADS).collect { infos ->
                val waiting = infos.filter { !it.state.isFinished }.mapNotNull { info -> info.tags.firstOrNull { it.startsWith("key:") }?.removePrefix("key:") }.toSet()
                val finished = infos.filter { it.state.isFinished }
                val failed = finished.any { it.state == androidx.work.WorkInfo.State.FAILED && it.id !in done }
                done = finished.map { it.id }.toSet()
                _state.update { it.copy(queued = waiting, downloads = it.downloads + 1, message = if (failed && !first) "A download failed" else it.message) }
                first = false
            }
        }
    }

    private suspend fun keepCitation(uid: String, edition: String) {
        val c = client ?: return
        runCatching { c.citation(uid, edition) }.onSuccess { citationFile(uid, edition).apply { parentFile?.mkdirs() }.writeText(json.encodeToString(Citation.serializer(), it)) }
            .onFailure { if (it is CancellationException) throw it }
    }

    /** Opens the kept copy at once, downloading it first when there is none; the server's highlights follow. */
    fun open(item: MediaItem, wanted: BookFile? = item.readableFile()) {
        if (wanted == null) return
        if (_state.value.opening != null) return
        viewModelScope.launch {
            _state.update { it.copy(opening = item.uid) }
            try {
                val (target, format) = local(item, wanted)
                if (!target.exists()) (client ?: return@launch).downloadBook(item.uid, wanted, target)
                // A first opening starts where the web reader left off, so ask before showing the book.
                if (store.load(item.uid).place == null) sync(item.uid)
                _state.update { it.copy(open = OpenBook(item, target, format, store.load(item.uid), edition = wanted.edition), opening = null, downloads = it.downloads + 1) }
                loadCitation(item.uid, wanted.edition)
                sync(item.uid)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(opening = null, message = explain(e)) }
            }
        }
    }

    private suspend fun sync(uid: String) {
        val c = client ?: return
        try {
            send(uid)
            val server = c.reading(uid)
            val before = store.load(uid)
            val elsewhere = before.elsewhere(server)
            val merged = store.update(uid) { it.merged(server) }
            _state.update { s -> if (s.open?.item?.uid == uid) s.copy(open = s.open.copy(reading = merged, elsewhere = elsewhere), offline = false) else s }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update { it.copy(offline = true) }
        }
    }

    private suspend fun send(uid: String) {
        val c = client ?: return
        sending.withLock {
            runCatching {
                store.send(uid, object : ReadingServer {
                    override suspend fun add(uid: String, h: Highlight) = c.addHighlight(uid, h)
                    override suspend fun remove(uid: String, highlight: String) = c.removeHighlight(uid, highlight)
                    override suspend fun position(uid: String, place: ReadingPlace) { c.savePosition(uid, place.cfi, place.fraction, place.updated_at) }
                    override suspend fun time(uid: String, day: String, seconds: Int) = c.addReadingTime(uid, day, seconds)
                    override suspend fun mark(uid: String, bookmark: Bookmark) = c.addBookmark(uid, bookmark)
                    override suspend fun unmark(uid: String, bookmark: String) = c.removeBookmark(uid, bookmark)
                })
            }.onFailure { if (it is CancellationException) throw it }
        }
    }

    private fun change(change: (LocalReading) -> LocalReading) {
        val uid = _state.value.open?.item?.uid ?: return
        val next = store.update(uid, change)
        _state.update { s -> s.open?.let { s.copy(open = it.copy(reading = next)) } ?: s }
    }

    private var placeJob: kotlinx.coroutines.Job? = null

    fun moved(cfi: String, fraction: Double) {
        val place = _state.value.open?.reading?.place
        if (place != null && place.cfi == cfi && kotlin.math.abs(place.fraction - fraction) < 0.0005) return
        change { it.moved(cfi, fraction) }
        val uid = _state.value.open?.item?.uid ?: return
        placeJob?.cancel()
        placeJob = viewModelScope.launch { kotlinx.coroutines.delay(2000); withContext(NonCancellable) { send(uid) } }
    }

    /** The reader went to the place read elsewhere, so that is now the place here too. */
    fun takePlace(place: ReadingPlace) = change { it.copy(place = place, placeUnsent = false) }

    private fun sendOpen() { _state.value.open?.item?.uid?.let { uid -> viewModelScope.launch { send(uid) } } }

    fun highlight(section: Int, cfi: String, quote: String, color: String, note: String = "") {
        val clean = quote.replace(Regex("\\s+"), " ").trim().take(2000)
        if (clean.isEmpty()) return
        change { it.added(Highlight(UUID.randomUUID().toString(), section, cfi, clean, note, color)) }
        sendOpen()
    }

    fun editHighlight(old: Highlight, color: String, note: String) {
        if (old.color == color && old.note == note) return
        change { it.replaced(old.uid, old.copy(uid = UUID.randomUUID().toString(), color = color, note = note)) }
        sendOpen()
    }

    fun removeHighlight(uid: String) { change { it.removed(uid) }; sendOpen() }

    fun bookmark(section: Int, cfi: String, label: String, fraction: Double) {
        change { it.marked(Bookmark(UUID.randomUUID().toString(), section, cfi, label.take(200), fraction)) }
        sendOpen()
    }

    fun removeBookmark(uid: String) { change { it.unmarked(uid) }; sendOpen() }

    /** The next volume of the open book's series, when the library has one. */
    fun nextInSeries(item: MediaItem): MediaItem? {
        if (item.series.isBlank()) return null
        fun volume(m: MediaItem) = m.volume.trim().toDoubleOrNull()
        val mine = volume(item) ?: return null
        return _state.value.items.filter { it.readableFile() != null }.filter { it.series == item.series && (volume(it) ?: -1.0) > mine }.minByOrNull { volume(it)!! }
    }

    fun dismissElsewhere() = _state.update { s -> s.open?.let { s.copy(open = it.copy(elsewhere = null)) } ?: s }

    fun close() {
        val uid = _state.value.open?.item?.uid
        // The list shows where the book was left, also without a connection.
        val place = _state.value.open?.reading?.place
        val items = _state.value.items.map { if (it.uid == uid && place != null) it.copy(read_fraction = place.fraction, read_at = place.updated_at) else it }
        keep(items)
        _state.update { it.copy(open = null, items = items) }
        if (uid != null) viewModelScope.launch(Dispatchers.Main) { send(uid) }
    }

    private fun explain(e: Exception): String = when {
        e is ApiException && e.status == 401 -> "The server did not accept the token"
        e is ApiException && e.status == 403 -> "The token needs the media switches: make a new code in Settings, Connections"
        e is ApiException && e.status == 404 -> "The server does not have this, or is older than the app"
        e is java.io.IOException -> "The server cannot be reached"
        else -> e.message ?: "Something went wrong"
    }
}
