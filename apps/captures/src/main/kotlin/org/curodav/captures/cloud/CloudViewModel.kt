package org.curodav.captures.cloud

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.curodav.captures.data.Logic
import org.curodav.sdk.ApiException
import org.curodav.sdk.Capture
import org.curodav.sdk.CaptureAlbum
import org.curodav.sdk.CaptureFolderListing
import org.curodav.sdk.CaptureInfo
import org.curodav.sdk.CaptureMonth
import org.curodav.sdk.CapturePlace
import org.curodav.sdk.CaptureSuggestionGroup
import org.curodav.sdk.Connection
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.captureAlbums
import org.curodav.sdk.captureFolders
import org.curodav.sdk.captureInfo
import org.curodav.sdk.captureMonths
import org.curodav.sdk.capturePlaces
import org.curodav.sdk.captureSuggest
import org.curodav.sdk.captureTimeline
import org.curodav.sdk.changeCaptureAlbum
import org.curodav.sdk.changeCaptures
import org.curodav.sdk.deleteCaptureAlbum
import org.curodav.sdk.newCaptureAlbum
import org.curodav.sdk.renameCaptureAlbum
import org.curodav.sdk.captureAlbumChoices
import org.curodav.sdk.pinCaptureAlbum
import org.curodav.sdk.previewCaptureAlbum
import org.curodav.sdk.restoreCaptureAlbum
import org.curodav.sdk.saveCaptureAlbum
import org.curodav.sdk.setCaptureAlbumCover
import org.curodav.sdk.keepSimilar
import org.curodav.sdk.redateCaptures
import org.curodav.sdk.restoreCaptureDates
import org.curodav.sdk.shiftCaptureDates
import org.curodav.sdk.similarCaptures
import java.io.File

/** Where a list of the server's pictures comes from. [key] names it in the state and the cache. */
sealed interface Source {
    val key: String

    /** The timeline, narrowed by a search's filters when there are any. */
    data class Timeline(val filters: Map<String, String> = emptyMap()) : Source {
        override val key get() = "timeline:" + filters.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
    }
    data class Album(val uid: String) : Source { override val key get() = "album:$uid" }
    data class Folder(val path: String) : Source { override val key get() = "folder:$path" }
    data object Archive : Source { override val key get() = "archive" }
    data object Bin : Source { override val key get() = "bin" }
}

/** One loaded list: what is here, where the next page starts, and how many a search found. */
data class Feed(val items: List<Capture> = emptyList(), val next: String = "", val loading: Boolean = false, val loaded: Boolean = false,
                val count: Int? = null, val error: String? = null) {
    val more get() = next.isNotEmpty()
}

data class CloudState(
    val feeds: Map<String, Feed> = emptyMap(),
    val albums: List<CaptureAlbum> = emptyList(),
    val places: List<CapturePlace> = emptyList(),
    val months: List<CaptureMonth> = emptyList(),
    val folders: Map<String, CaptureFolderListing> = emptyMap(),
    val info: Map<String, CaptureInfo> = emptyMap(),
    val query: String = "",
    val suggestions: List<CaptureSuggestionGroup> = emptyList(),
    val filters: Map<String, String> = emptyMap(),
    val offline: Boolean = false,
    val message: String? = null,
    /** Items just moved to the bin, for Undo. */
    val binned: List<String> = emptyList(),
    /** Look-alike groups to review, and how many pictures the server has not compared yet. */
    val similar: org.curodav.sdk.SimilarPictures? = null,
    /** Dates just changed: what to say, and each item's date before, for Undo. */
    val dated: Dated? = null,
    /** What an auto album's rules can pick from (years, places, countries, cameras). */
    val choices: org.curodav.sdk.AlbumChoices? = null,
) {
    fun feed(source: Source) = feeds[source.key] ?: Feed()
    val timeline get() = Source.Timeline(filters)
    fun albumName(uid: String) = albums.firstOrNull { it.uid == uid }?.name ?: "Album"
}

data class Dated(val text: String, val before: Map<String, String>)

@Serializable
private data class Cached(val items: List<Capture> = emptyList(), val albums: List<CaptureAlbum> = emptyList(),
                          val albumPages: Map<String, List<Capture>> = emptyMap())

/** The server's side: the timeline, search, albums, places and folders, and the changes made to them. */
private const val PAGE = 120

class CloudViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(CloudState())
    val state = _state.asStateFlow()
    private var client: CurodavClient? = null
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile = File(app.filesDir, "captures/cloud.json")
    private var suggesting: Job? = null

    fun connected(connection: Connection) {
        client?.close()
        client = CurodavClient(connection)
        restore()
        refresh()
    }

    fun signedOut() {
        client?.close(); client = null
        cacheFile.delete()
        _state.value = CloudState()
    }

    /** The first page of the timeline and the albums, from the last visit, so the app opens at once and works offline. */
    private fun restore() {
        val cached = runCatching { json.decodeFromString(Cached.serializer(), cacheFile.readText()) }.getOrNull() ?: return
        val albums = cached.albumPages.map { (uid, items) -> Source.Album(uid).key to Feed(items, loaded = false) }
        _state.update { it.copy(feeds = it.feeds + albums + (Source.Timeline().key to Feed(cached.items, loaded = true)), albums = cached.albums) }
    }

    private fun keep() {
        val s = _state.value
        runCatching {
            cacheFile.parentFile?.mkdirs()
            // Offline: the newest 1000 of the timeline and the first page of each album opened.
            val pages = s.albums.mapNotNull { a -> s.feeds[Source.Album(a.uid).key]?.items?.takeIf { it.isNotEmpty() }?.let { a.uid to it.take(PAGE) } }.toMap()
            cacheFile.writeText(json.encodeToString(Cached.serializer(), Cached(s.feed(Source.Timeline()).items.take(1000), s.albums, pages)))
        }
    }

    fun refresh() {
        load(_state.value.timeline, fresh = true)
        loadAlbums()
        viewModelScope.launch { call { c -> c.captureMonths() }?.let { m -> _state.update { it.copy(months = m) } } }
    }

    fun loadAlbums() = viewModelScope.launch {
        call { it.captureAlbums() }?.let { a -> _state.update { it.copy(albums = a) }; keep() }
    }

    fun loadPlaces() = viewModelScope.launch { call { it.capturePlaces() }?.let { p -> _state.update { it.copy(places = p) } } }

    fun loadFolder(path: String) = viewModelScope.launch {
        call { it.captureFolders(path) }?.let { f -> _state.update { it.copy(folders = it.folders + (path to f)) } }
        load(Source.Folder(path), fresh = true)
    }

    fun loadInfo(uid: String) = viewModelScope.launch {
        call { it.captureInfo(uid) }?.let { i -> _state.update { it.copy(info = it.info + (uid to i)) } }
    }

    /** Loads [source]'s first page when it is not here yet, or afresh. */
    fun open(source: Source) { if (!_state.value.feed(source).loaded) load(source, fresh = true) }

    /** The next page, when the list is scrolled near its end. */
    fun more(source: Source) { val f = _state.value.feed(source); if (f.more && !f.loading) load(source, fresh = false) }

    private fun load(source: Source, fresh: Boolean) {
        val before = _state.value.feed(source)
        setFeed(source) { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val page = call { c ->
                when (source) {
                    is Source.Timeline -> c.captureTimeline(if (fresh) "" else before.next, filters = Logic.cleanFilters(source.filters))
                    is Source.Album -> c.captureTimeline(if (fresh) "" else before.next, filters = mapOf("album" to source.uid))
                    is Source.Folder -> c.captureTimeline(if (fresh) "" else before.next, inside = source.path)
                    Source.Archive -> c.captureTimeline(if (fresh) "" else before.next, state = "archive")
                    Source.Bin -> c.captureTimeline(if (fresh) "" else before.next, state = "bin")
                }
            }
            if (page == null) { setFeed(source) { it.copy(loading = false, loaded = true, error = "Could not load") }; return@launch }
            setFeed(source) { f ->
                val items = if (fresh) page.items else (f.items + page.items).distinctBy { it.uid }
                Feed(items, page.next, loading = false, loaded = true, count = if (fresh) page.count else f.count)
            }
            if (source == Source.Timeline() || source is Source.Album) keep()
        }
    }

    /**
     * The scrubber let go on a month not loaded yet: the server reaches back to its first day in one page (up to 5000), and the list
     * carries on from there. A search is not jumped through; it scrolls.
     */
    fun reach(source: Source, month: String) {
        if (source !is Source.Timeline || _state.value.feed(source).loading) return
        setFeed(source) { it.copy(loading = true) }
        viewModelScope.launch {
            val page = call { c -> c.captureTimeline(filters = Logic.cleanFilters(source.filters), until = Logic.monthStart(month)) }
            setFeed(source) { f -> if (page == null) f.copy(loading = false) else f.copy(items = (page.items + f.items).distinctBy { it.uid }
                .sortedByDescending { it.taken_at }, next = page.next, loading = false, loaded = true) }
            if (source == Source.Timeline()) keep()
        }
    }

    private fun setFeed(source: Source, change: (Feed) -> Feed) = _state.update { it.copy(feeds = it.feeds + (source.key to change(it.feed(source)))) }

    // Search

    fun query(text: String) {
        _state.update { it.copy(query = text) }
        suggesting?.cancel()
        if (text.isBlank()) { _state.update { it.copy(suggestions = emptyList()) }; return }
        suggesting = viewModelScope.launch {
            delay(200)
            call { it.captureSuggest(text) }?.let { g -> _state.update { it.copy(suggestions = g) } }
        }
    }

    /** A chosen suggestion's filter joins the others; the typed text is cleared. */
    fun pick(filter: Map<String, String>) = setFilters(_state.value.filters + filter, clearQuery = true)

    /** Enter with nothing picked searches the text in names, places and cameras. */
    fun searchText() { val q = _state.value.query.trim(); if (q.isNotEmpty()) setFilters(_state.value.filters + ("q" to q), clearQuery = true) }

    fun toggle(key: String, value: String) = setFilters(if (_state.value.filters[key] == value) _state.value.filters - key else _state.value.filters + (key to value))

    fun remove(key: String) = setFilters(_state.value.filters - key)

    fun clearFilters() = setFilters(emptyMap(), clearQuery = true)

    private fun setFilters(filters: Map<String, String>, clearQuery: Boolean = false) {
        _state.update { it.copy(filters = Logic.cleanFilters(filters), query = if (clearQuery) "" else it.query, suggestions = if (clearQuery) emptyList() else it.suggestions) }
        load(_state.value.timeline, fresh = true)
    }

    // Changes

    /** Marks items in every loaded list at once, then on the server; a failure puts them back. */
    private fun patch(uids: Set<String>, change: (Capture) -> Capture) = _state.update { s ->
        s.copy(feeds = s.feeds.mapValues { (_, f) -> f.copy(items = f.items.map { if (it.uid in uids) change(it) else it }) },
            info = s.info.mapValues { (uid, i) -> if (uid in uids) i.copy(favourite = change(Capture(uid, favourite = i.favourite)).favourite) else i })
    }

    private fun drop(uids: Set<String>, keep: Set<String> = emptySet()) = _state.update { s ->
        s.copy(feeds = s.feeds.mapValues { (key, f) -> if (key in keep) f else f.copy(items = f.items.filterNot { it.uid in uids }) })
    }

    fun favourite(uids: List<String>, on: Boolean) {
        patch(uids.toSet()) { it.copy(favourite = on) }
        viewModelScope.launch { if (call { it.changeCaptures(uids, favourite = on) } == null) patch(uids.toSet()) { it.copy(favourite = !on) } }
    }

    fun archive(uids: List<String>, on: Boolean) {
        drop(uids.toSet())
        viewModelScope.launch {
            call { it.changeCaptures(uids, archived = on) }
            say(if (on) archivedText(uids.size) else "Back on the timeline")
            invalidate()
        }
    }

    fun bin(uids: List<String>) {
        drop(uids.toSet())
        viewModelScope.launch {
            if (call { it.changeCaptures(uids, bin = true) } != null) _state.update { it.copy(binned = uids) }
            invalidate()
        }
    }

    fun undoBin() = restore(_state.value.binned).also { _state.update { it.copy(binned = emptyList()) } }

    fun forgetBinned() = _state.update { it.copy(binned = emptyList()) }

    fun restore(uids: List<String>) {
        if (uids.isEmpty()) return
        drop(uids.toSet())
        viewModelScope.launch { call { it.changeCaptures(uids, restore = true) }; invalidate() }
    }

    fun addToAlbum(album: String, uids: List<String>) = viewModelScope.launch {
        if (call { it.changeCaptureAlbum(album, add = uids) } != null) {
            say(if (uids.size == 1) "Added to ${_state.value.albumName(album)}" else "${uids.size} added to ${_state.value.albumName(album)}")
            forget(Source.Album(album)); loadAlbums(); uids.forEach { _state.update { s -> s.copy(info = s.info - it) } }
        }
    }

    fun removeFromAlbum(album: String, uids: List<String>) {
        _state.update { s -> s.copy(feeds = s.feeds + (Source.Album(album).key to s.feed(Source.Album(album)).let { f -> f.copy(items = f.items.filterNot { it.uid in uids }) })) }
        viewModelScope.launch { call { it.changeCaptureAlbum(album, remove = uids) }; loadAlbums() }
    }

    fun newAlbum(name: String, uids: List<String> = emptyList(), opened: (String) -> Unit = {}) = viewModelScope.launch {
        val album = call { it.newCaptureAlbum(name) } ?: return@launch
        if (uids.isNotEmpty()) call { it.changeCaptureAlbum(album.uid, add = uids) }
        loadAlbums()
        if (uids.isEmpty()) opened(album.uid) else say("${uids.size} added to $name")
    }

    fun renameAlbum(uid: String, name: String) = viewModelScope.launch { call { it.renameCaptureAlbum(uid, name) }; loadAlbums() }

    fun coverAlbum(uid: String, item: String) = viewModelScope.launch { call { it.setCaptureAlbumCover(uid, item) }; loadAlbums(); say("Album cover set") }

    fun pinAlbum(uid: String, pinned: Boolean) = viewModelScope.launch {
        _state.update { s -> s.copy(albums = s.albums.map { if (it.uid == uid) it.copy(pinned = pinned) else it }) }
        call { it.pinCaptureAlbum(uid, pinned) }; loadAlbums()
    }

    /** Every item taken out of an auto album goes back in. */
    fun restoreAlbum(uid: String) = viewModelScope.launch {
        call { it.restoreCaptureAlbum(uid) }?.let { n -> say(if (n == 1) "1 item put back" else "$n items put back"); loadAlbums(); load(Source.Album(uid), fresh = true) }
    }

    /** Name, order and an auto album's rules; the album's list is loaded again, since the rules decide what is in it. */
    fun saveAlbum(uid: String, name: String? = null, sort: String? = null, rules: Map<String, String>? = null) = viewModelScope.launch {
        call { it.saveCaptureAlbum(uid, name, sort, rules?.let(Logic::cleanRules)) } ?: return@launch
        loadAlbums(); load(Source.Album(uid), fresh = true)
    }

    /** A new auto album: made, then given its rules, then opened. */
    fun newAutoAlbum(name: String, rules: Map<String, String>, opened: (String) -> Unit) = viewModelScope.launch {
        val album = call { it.newCaptureAlbum(name, auto = true) } ?: return@launch
        call { it.saveCaptureAlbum(album.uid, rules = Logic.cleanRules(rules)) }
        loadAlbums(); opened(album.uid)
    }

    fun loadChoices() = viewModelScope.launch { call { it.captureAlbumChoices() }?.let { c -> _state.update { it.copy(choices = c) } } }

    /** The live count while rules are set: how many items they match now. */
    suspend fun preview(rules: Map<String, String>): Int? = call { it.previewCaptureAlbum(Logic.cleanRules(rules)) }

    fun deleteAlbum(uid: String) = viewModelScope.launch { call { it.deleteCaptureAlbum(uid) }; forget(Source.Album(uid)); loadAlbums() }

    /** Each call compares up to 150 more pictures on the server; while some wait, the page asks again. */
    fun loadSimilar() = viewModelScope.launch { call { it.similarCaptures() }?.let { found -> _state.update { it.copy(similar = found) } } }

    /** Keeps the rest of a group after the chosen ones went to the bin, so the group is not offered again. */
    fun settleSimilar(group: List<String>, drop: List<String>) = viewModelScope.launch {
        if (drop.isNotEmpty()) { call { it.changeCaptures(drop, bin = true) }; _state.update { it.copy(binned = drop) } }
        val keep = group - drop.toSet()
        if (keep.isNotEmpty()) call { it.keepSimilar(keep) }
        _state.update { s -> s.copy(similar = s.similar?.let { sim -> sim.copy(groups = sim.groups.filterNot { g -> g.items.any { it.uid in group } }) }) }
        invalidate()
    }

    /** Moves items to another day, for a camera whose clock was wrong; the lists are read again. */
    /** Moves a selection to another day; the dates before are kept for Undo. */
    fun redate(uids: List<String>, day: String) = viewModelScope.launch {
        call { it.redateCaptures(uids, day) }?.let { before ->
            dated(uids, before, if (uids.size == 1) "Moved to ${Logic.dayLabel(day)}" else "${uids.size} moved to ${Logic.dayLabel(day)}")
        }
    }

    /** Shifts a selection's dates by [minutes] (earlier when negative): a camera whose clock was wrong. */
    fun shift(uids: List<String>, minutes: Int) = viewModelScope.launch {
        call { it.shiftCaptureDates(uids, minutes) }?.let { before -> dated(uids, before, Logic.shiftLabel(uids.size, minutes)) }
    }

    /** Undo: every date back as it was. */
    fun undoDates() {
        val before = _state.value.dated?.before ?: return
        _state.update { it.copy(dated = null) }
        viewModelScope.launch { if (call { it.restoreCaptureDates(before) } != null) reloadDated(before.keys.toList()) }
    }

    fun forgetDated() = _state.update { it.copy(dated = null) }

    private fun dated(uids: List<String>, before: Map<String, String>, text: String) {
        _state.update { it.copy(dated = Dated(text, before)) }
        reloadDated(uids)
    }

    private fun reloadDated(uids: List<String>) {
        _state.update { s -> s.copy(feeds = s.feeds.mapValues { (_, f) -> f.copy(loaded = false) }, info = s.info - uids.toSet()) }
        load(_state.value.timeline, fresh = true)
        viewModelScope.launch { call { c -> c.captureMonths() }?.let { m -> _state.update { it.copy(months = m) } } }
    }

    /** Lists other than the open one are loaded again next time they are shown. */
    private fun invalidate() {
        val keepTimeline = _state.value.timeline.key
        _state.update { s -> s.copy(feeds = s.feeds.mapValues { (k, f) -> if (k == keepTimeline) f else f.copy(loaded = false) }) }
        loadAlbums()
    }

    private fun forget(source: Source) = _state.update { it.copy(feeds = it.feeds - source.key) }

    private fun archivedText(n: Int) = if (n == 1) "Archived: it stays on the server, off the timeline" else "$n archived"

    fun say(text: String) = _state.update { it.copy(message = text) }
    fun clearMessage() = _state.update { it.copy(message = null) }

    /** Runs one call; null when it failed, with the reason shown and offline marked. */
    private suspend fun <T> call(run: suspend (CurodavClient) -> T): T? {
        val c = client ?: return null
        return try {
            run(c).also { _state.update { s -> if (s.offline) s.copy(offline = false) else s } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.io.IOException) {
            _state.update { it.copy(offline = true) }
            null
        } catch (e: ApiException) {
            _state.update { it.copy(message = when (e.status) {
                401 -> "The server no longer accepts this phone's token"
                403 -> "This token is not for Captures: connect again with a new code"
                404 -> "Not on the server any more"
                else -> "The server answered ${e.status}"
            }) }
            null
        } catch (e: Exception) {
            _state.update { it.copy(message = e.message ?: "Something went wrong") }
            null
        }
    }

    override fun onCleared() { client?.close() }
}
