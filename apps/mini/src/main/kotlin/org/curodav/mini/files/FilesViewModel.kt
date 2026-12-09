package org.curodav.mini.files

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.curodav.sdk.Conflict
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.FileItem
import org.curodav.sdk.OfflineStore
import org.curodav.sdk.TrashItem
import java.io.File

/** What the open document screen shows. */
sealed interface Doc {
    val item: FileItem
    data class Text(override val item: FileItem, val text: String, val editable: Boolean) : Doc
    data class Image(override val item: FileItem, val bytes: ByteArray) : Doc
}

/** The dashboard and the folder browser (together "Browse"), and what is saved on the phone. */
enum class Tab { Explore, Files, Saved }

/** The server's top folders: back from one of them goes to Explore. */
private val TOPS = setOf("Home", "Volumes", "Collections")

/** Full screens pushed over the tabs. */
enum class Screen { Recent }

/** A file waiting to be uploaded. */
class Pending(val name: String, val bytes: ByteArray, val mime: String)

/** An upload that hit a taken name and waits for Keep both / Replace / Skip. */
data class ConflictState(val folder: String, val queue: List<Pending>, val taken: Set<String>, val chosen: Map<String, Conflict> = emptyMap())

data class FilesState(
    val connection: Connection? = null,
    val tab: Tab = Tab.Explore,
    val screen: Screen? = null,
    val path: String = "",
    val items: List<FileItem> = emptyList(),
    val canAdd: Boolean = false,
    val canFolder: Boolean = false,
    /** Changes made on the phone that the server does not have yet. */
    val queued: List<FileOp> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val undoIds: List<String> = emptyList(),
    val doc: Doc? = null,
    val offline: Boolean = false,
    val query: String = "",
    val searching: Boolean = false,
    val results: List<FileItem>? = null,
    val selected: Set<String> = emptySet(),
    val spaces: List<FileItem> = emptyList(),
    /** The managed folders on the server (Collections: Notes, Books, Music, ...), empty on a server older than files as the truth. */
    val collections: List<FileItem> = emptyList(),
    val recent: List<FileItem> = emptyList(),
    val saved: List<FileItem> = emptyList(),
    val pinned: Set<String> = emptySet(),
    val trash: List<TrashItem> = emptyList(),
    val cacheBytes: Long = 0,
    val external: File? = null,
    val shared: List<Uri> = emptyList(),
    val conflict: ConflictState? = null,
) {
    /** What a row needs to know about itself, so a row redraws only when its own marks change. */
    fun marks(item: FileItem) = RowMarks(selected.isNotEmpty(), item.path in selected, item.path in pinned || item.path in savedPaths)
    private val savedPaths: Set<String> by lazy { saved.mapTo(HashSet()) { it.path } }
}

data class RowMarks(val selecting: Boolean, val selected: Boolean, val saved: Boolean)

class FilesViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ConnectionStore(app)
    private val offline = OfflineStore(app)
    private val cacheDir = app.cacheDir
    private val settingsStore = SettingsStore(app)
    val settings: StateFlow<AppSettings> = settingsStore.flow
    private var client: CurodavClient? = null
    private val _state = MutableStateFlow(FilesState())
    val state: StateFlow<FilesState> = _state.asStateFlow()
    private val thumbs = LruCache<String, ImageBitmap>(80)
    private val queue = FilePending.queue(app)
    /** The folder as the server listed it; the waiting changes are shown over it. */
    private var raw: List<FileItem> = emptyList()

    init {
        store.load()?.let { connect(it, persist = false) }
        viewModelScope.launch { queue.ops.collect { ops -> _state.update { it.copy(queued = ops, items = FileOps.overlay(it.path.ifEmpty { "Home" }, raw, ops)) } } }
    }

    private fun shown(folder: String, items: List<FileItem>) = FileOps.overlay(folder.ifEmpty { "Home" }, items, queue.ops.value)

    /** Sends the waiting changes first when there is a connection, then runs [then]. */
    private fun sendQueued(then: () -> Unit) {
        val c = client
        if (c == null || queue.ops.value.none { it.problem.isEmpty() }) { then(); return }
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { queue.send(c.asFileServer(), uploads = { settingsStore.flow.value.uploadOnMobile || !FilePending.metered(getApplication()) }) } }
            then()
        }
    }

    fun discardWaiting(id: String) = queue.discard(id)
    fun retryWaiting(id: String) { queue.retry(id); sendQueued { open(_state.value.path) } }

    fun updateSettings(change: (AppSettings) -> AppSettings) = settingsStore.update(change)

    fun connect(connection: Connection, persist: Boolean = true) {
        client?.close()
        client = CurodavClient(connection)
        if (persist) store.save(connection)
        _state.update { FilesState(connection = connection) }
        refreshAll()
    }

    fun disconnect() {
        client?.close(); client = null; store.clear(); queue.clear()
        _state.value = FilesState()
    }

    private fun launch(block: suspend (CurodavClient) -> Unit) {
        val c = client ?: return
        viewModelScope.launch {
            runCatching { block(c) }.onFailure { e -> _state.update { it.copy(loading = false, error = e.message ?: e.toString()) } }
        }
    }

    // ---- loading ----

    fun refreshAll() = sendQueued { loadSpaces(); loadRecent(); open(_state.value.path); refreshSaved() }

    private fun loadSpaces() = launch { c ->
        val listing = runCatching { c.listFiles("Home") }.getOrNull()
        if (listing != null) offline.saveListing("Home", listing)
        val items = (listing ?: offline.loadListing("Home"))?.items.orEmpty()
        val shared = runCatching { c.listFiles("Volumes") }.getOrNull()  // the folders shared by the user's devices (Syncthing volumes)
        if (shared != null) offline.saveListing("Volumes", shared)
        val volumes = (shared ?: offline.loadListing("Volumes"))?.items.orEmpty()
        val kept = runCatching { c.listFiles("Collections") }.getOrNull()
        if (kept != null) offline.saveListing("Collections", kept)
        val order = listOf("Notes", "Books", "Library", "Music", "Pictures", "Photos", "Videos")
        val collections = (kept ?: offline.loadListing("Collections"))?.items.orEmpty().filter { it.isFolder }.sortedBy { order.indexOf(it.name).let { i -> if (i < 0) order.size else i } }
        val templates = if (collections.isEmpty()) emptyList() else listOf(FileItem("Templates", "Templates", "folder"))
        // With Collections on the server, Home is one folder among the others rather than the root.
        val home = if (collections.isEmpty()) emptyList() else listOf(FileItem("Home", "Home", "folder"))
        _state.update { it.copy(spaces = (home + items + templates + volumes).filter { f -> f.isFolder }, collections = collections) }
    }

    private fun loadRecent() = launch { c ->
        // The Library's own record files are the server's bookkeeping, not something just worked on.
        val found = runCatching { c.recent(60) }.getOrNull()?.filterNot { it.name.endsWith(".centry") }
        if (found != null) offline.saveListing("Recent", org.curodav.sdk.FolderListing("Recent", items = found))
        val items = found ?: offline.loadListing("Recent")?.items
        _state.update { it.copy(recent = items ?: it.recent) }
    }

    fun refreshSaved() = _state.update { it.copy(saved = offline.pinnedItems(), cacheBytes = offline.sizeBytes()) }

    fun open(path: String) = launch { c ->
        _state.update { it.copy(loading = true, error = null, path = path, selected = emptySet()) }
        val real = path.ifEmpty { "Home" }
        val listing = runCatching { c.listFiles(real) }.getOrNull()
        if (listing != null) {
            offline.saveListing(real, listing)
            raw = listing.items
            _state.update { it.copy(loading = false, offline = false, query = "", results = null, items = shown(real, raw), canAdd = listing.can_add, canFolder = listing.canAddFolder, pinned = pinnedIn(listing.items)) }
        } else {
            val cached = offline.loadListing(real) ?: throw IllegalStateException("Cannot reach the server and this folder is not saved on the device")
            raw = cached.items
            _state.update { it.copy(loading = false, offline = true, query = "", results = null, items = shown(real, raw), canAdd = cached.can_add, canFolder = cached.canAddFolder, pinned = pinnedIn(cached.items)) }
        }
    }

    fun refresh() = refreshAll()

    private fun pinnedIn(items: List<FileItem>) = items.filter { offline.isPinned(it.path) }.map { it.path }.toSet()

    // ---- navigation ----

    fun selectTab(tab: Tab) = _state.update { it.copy(tab = tab, screen = null, doc = null, selected = emptySet()) }

    /** Opens a folder in the Files tab (from an Explore card or a search result). */
    fun openFolder(path: String) {
        _state.update { it.copy(tab = Tab.Files, screen = null, doc = null, searching = false) }
        open(path)
    }

    /** Where All files opens: Collections on a server that keeps files as the truth, Home on an older one. */
    fun root(): String = if (_state.value.collections.isNotEmpty()) "Collections" else ""

    fun openRoot() = openFolder(root())

    fun startSearch() = _state.update { it.copy(tab = Tab.Files, screen = null, searching = true) }
    fun stopSearch() = _state.update { it.copy(searching = false, query = "", results = null) }

    fun showScreen(screen: Screen?) {
        _state.update { it.copy(screen = screen) }
    }

    /** Back one step; false at the top (the system then leaves the app). */
    fun back(): Boolean {
        val s = _state.value
        when {
            s.selected.isNotEmpty() -> _state.update { it.copy(selected = emptySet()) }
            s.doc != null -> _state.update { it.copy(doc = null) }
            s.screen != null -> _state.update { it.copy(screen = null) }
            s.searching -> stopSearch()
            s.tab == Tab.Files && s.path.isNotEmpty() && s.path !in TOPS -> open(s.path.substringBeforeLast('/', "").let { if (it in TOPS && root().isEmpty()) "" else it })
            s.tab != Tab.Explore -> selectTab(Tab.Explore)
            else -> return false
        }
        return true
    }

    // ---- search ----

    fun search(query: String) = _state.update { it.copy(query = query, results = if (query.isBlank()) null else it.results) }

    fun searchServer(query: String) = launch { c ->
        _state.update { it.copy(loading = true, error = null) }
        val found = c.searchFiles(query.trim())
        _state.update { it.copy(loading = false, results = found) }
    }

    // ---- thumbnails ----

    fun cachedThumbnail(item: FileItem): ImageBitmap? = thumbs.get(item.path)

    /** Read and decoded away from the main thread, at about the size shown, so scrolling past pictures stays smooth. */
    suspend fun thumbnail(item: FileItem, size: Int = 256): ImageBitmap? {
        if (item.name.substringAfterLast('.', "").lowercase() !in IMAGES) return null
        thumbs.get(item.path)?.let { return it }
        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val bytes = offline.pinnedFile(item.path)?.readBytes() ?: runCatching { client?.thumbnail(item.path, size) }.getOrNull() ?: return@withContext null
            decodeSmall(bytes, size)?.asImageBitmap()
        } ?: return null
        thumbs.put(item.path, bmp)
        return bmp
    }

    // ---- opening and editing ----

    fun openFile(item: FileItem) = launch { c ->
        _state.update { it.copy(loading = true, error = null) }
        val ext = item.name.substringAfterLast('.', "").lowercase()
        val doc = when {
            ext in IMAGES && item.size < 24L * 1024 * 1024 -> Doc.Image(item, offline.pinnedFile(item.path)?.readBytes() ?: c.readBytes(item.path))
            ext in TEXTS || item.size < 64 * 1024 && ext.isEmpty() -> Doc.Text(item, offline.pinnedFile(item.path)?.readText() ?: c.readText(item.path), item.can_change && !_state.value.offline)
            else -> { _state.update { it.copy(loading = false) }; openExternally(item); return@launch }
        }
        _state.update { it.copy(loading = false, doc = doc) }
    }

    fun saveText(item: FileItem, text: String) = launch { c ->
        c.saveText(item.path, text)
        _state.update { it.copy(message = "Saved", doc = (it.doc as? Doc.Text)?.copy(text = text)) }
    }

    fun openExternally(item: FileItem) = launch { c ->
        _state.update { it.copy(loading = true) }
        val file = offline.pinnedFile(item.path) ?: File(cacheDir, "open").apply { mkdirs() }.let { dir ->
            File(dir, item.name).also { c.download(item.path, it) }
        }
        _state.update { it.copy(loading = false, external = file) }
    }

    fun externalHandled() = _state.update { it.copy(external = null) }

    // ---- saved on this device ----

    fun togglePin(item: FileItem) = launch { c ->
        if (offline.isPinned(item.path)) offline.unpin(item.path) else offline.pin(item) { c.download(item.path, it) }
        _state.update { it.copy(pinned = pinnedIn(it.items), saved = offline.pinnedItems(), cacheBytes = offline.sizeBytes(), message = if (offline.isPinned(item.path)) "Saved on this device" else "Removed from this device") }
    }

    fun pinSelected() = launch { c ->
        val items = _state.value.items.filter { it.path in _state.value.selected && !it.isFolder }
        items.filter { !offline.isPinned(it.path) }.forEach { item -> offline.pin(item) { c.download(item.path, it) } }
        _state.update { it.copy(selected = emptySet(), pinned = pinnedIn(it.items), saved = offline.pinnedItems(), cacheBytes = offline.sizeBytes(), message = "Saved ${items.size} file(s) on this device") }
    }

    fun removeAllSaved() {
        offline.clear()
        _state.update { it.copy(saved = emptyList(), pinned = emptySet(), cacheBytes = offline.sizeBytes(), message = "Removed from this device") }
    }

    // ---- selection ----

    fun toggleSelect(path: String) = _state.update { it.copy(selected = if (path in it.selected) it.selected - path else it.selected + path) }
    fun selectAll() = _state.update { it.copy(selected = (it.results ?: it.items).map { f -> f.path }.toSet()) }
    fun clearSelection() = _state.update { it.copy(selected = emptySet()) }

    // ---- changes ----

    suspend fun folders(path: String): List<FileItem> = client?.listFiles(path)?.items?.filter { it.isFolder } ?: emptyList()

    /**
     * One change to the files. With a connection it is made at once; without one, or behind changes still waiting, it is kept
     * on the phone, shown over the folder and sent when the server can be reached. The phone's last change wins.
     */
    private fun change(done: String, ops: () -> List<FileOp>, online: suspend (CurodavClient, FilesState) -> Unit) {
        val c = client ?: return
        viewModelScope.launch {
            val s = _state.value
            if (!s.offline && queue.ops.value.none { it.problem.isEmpty() }) {
                try {
                    online(c, s)
                    val listing = c.listFiles(s.path.ifEmpty { "Home" })
                    raw = listing.items
                    _state.update { it.copy(items = shown(it.path, raw), selected = emptySet(), message = done) }
                    loadRecent(); loadSpaces()
                    return@launch
                } catch (e: java.io.IOException) {
                    _state.update { it.copy(offline = true) }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _state.update { it.copy(loading = false, error = e.message ?: e.toString()) }
                    return@launch
                }
            }
            ops().forEach { queue.add(it) }
            SendFilesWorker.schedule(getApplication())
            _state.update { it.copy(selected = emptySet(), message = "Kept on this phone, sent when the server is reachable") }
        }
    }

    fun newFolder(name: String) {
        val parent = _state.value.path.ifEmpty { "Home" }
        change("Done", { listOf(FileOp(queue.id(), FileOp.MKDIR, parent, name)) }) { c, _ -> c.newFolder(parent, name) }
    }

    fun rename(item: FileItem, name: String) = change("Done", { listOf(FileOp(queue.id(), FileOp.RENAME, item.path, name)) }) { c, _ -> c.rename(item.path, name) }
    fun move(item: FileItem, to: String) = change("Done", { listOf(FileOp(queue.id(), FileOp.MOVE, item.path, to, size = item.size, itemType = item.type)) }) { c, _ -> c.move(item.path, to) }
    fun moveSelected(to: String) {
        val picked = _state.value.items.filter { it.path in _state.value.selected }
        change("Moved", { picked.map { FileOp(queue.id(), FileOp.MOVE, it.path, to, size = it.size, itemType = it.type) } }) { c, _ -> picked.forEach { c.move(it.path, to) } }
    }

    /** Deletes to the server trash and offers Undo; without a connection the deletion waits on the phone (no Undo there). */
    fun delete(paths: Collection<String>) {
        val c = client ?: return
        viewModelScope.launch {
            if (!_state.value.offline && queue.ops.value.none { it.problem.isEmpty() }) {
                try {
                    val ids = paths.map { c.delete(it).trash_id }.filter { it.isNotEmpty() }
                    val listing = c.listFiles(_state.value.path.ifEmpty { "Home" })
                    raw = listing.items
                    _state.update { it.copy(items = shown(it.path, raw), selected = emptySet(), undoIds = ids, message = "Moved ${paths.size} to the trash") }
                    loadRecent(); loadSpaces()
                    return@launch
                } catch (e: java.io.IOException) {
                    _state.update { it.copy(offline = true) }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _state.update { it.copy(loading = false, error = e.message ?: e.toString()) }
                    return@launch
                }
            }
            paths.forEach { queue.add(FileOp(queue.id(), FileOp.DELETE, it)) }
            SendFilesWorker.schedule(getApplication())
            _state.update { it.copy(selected = emptySet(), message = "Kept on this phone, sent when the server is reachable") }
        }
    }

    fun undoDelete() = launch { c ->
        _state.value.undoIds.forEach { c.restore(it) }
        val listing = c.listFiles(_state.value.path.ifEmpty { "Home" })
        raw = listing.items
        _state.update { it.copy(items = shown(it.path, raw), undoIds = emptyList(), message = "Restored") }
        loadRecent(); loadSpaces()
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
    fun clearUndo() = _state.update { it.copy(undoIds = emptyList()) }
    fun clearError() = _state.update { it.copy(error = null) }

    // ---- trash ----

    fun loadTrash() = launch { c -> _state.update { it.copy(trash = c.trash()) } }

    fun restoreFromTrash(item: TrashItem) = launch { c ->
        c.restore(item.id)
        _state.update { it.copy(trash = c.trash(), message = "Restored ${item.name}") }
        loadRecent(); open(_state.value.path)
    }

    fun purgeFromTrash(item: TrashItem) = launch { c ->
        c.purge(item.id)
        _state.update { it.copy(trash = c.trash(), message = "Deleted for good") }
    }

    // ---- uploads with the Keep both / Replace / Skip choice ----

    fun upload(name: String, bytes: ByteArray, mime: String) = startUpload(_state.value.path.ifEmpty { "Home" }, listOf(Pending(name, bytes, mime)))

    fun startUpload(folder: String, files: List<Pending>) = launch { c ->
        val taken = try { c.listFiles(folder).items.map { it.name }.toSet() } catch (e: java.io.IOException) { keepUploads(folder, files); return@launch }
        val clashes = files.filter { it.name in taken }.map { it.name }.toSet()
        if (clashes.isEmpty()) finishUpload(c, folder, files, emptyMap()) else _state.update { it.copy(conflict = ConflictState(folder, files, clashes)) }
    }

    /** Without a connection the files are copied into the app and sent later (on Wi-Fi unless Settings says otherwise); a taken name is kept next to the other. */
    private suspend fun keepUploads(folder: String, files: List<Pending>) {
        withContext(Dispatchers.IO) { files.forEach { queue.addUpload(folder, it.name, it.bytes, it.mime) } }
        SendFilesWorker.schedule(getApplication())
        _state.update { it.copy(offline = true, shared = emptyList(), message = "Kept on this phone, sent when the server is reachable") }
    }

    /** The user chose for the next clashing name (or for all of them). */
    fun resolveConflict(choice: Conflict, applyToAll: Boolean) = launch { c ->
        val cs = _state.value.conflict ?: return@launch
        val next = cs.taken.firstOrNull { it !in cs.chosen } ?: return@launch
        val chosen = if (applyToAll) cs.taken.associateWith { choice } + cs.chosen else cs.chosen + (next to choice)
        if (cs.taken.all { it in chosen }) {
            _state.update { it.copy(conflict = null) }
            finishUpload(c, cs.folder, cs.queue, chosen)
        } else _state.update { it.copy(conflict = cs.copy(chosen = chosen)) }
    }

    fun cancelConflict() = _state.update { it.copy(conflict = null) }

    private suspend fun finishUpload(c: CurodavClient, folder: String, files: List<Pending>, chosen: Map<String, Conflict>) {
        var saved = 0
        try {
            files.forEach { f -> if (c.upload(folder, f.name, f.bytes, f.mime, chosen[f.name] ?: Conflict.KeepBoth)) saved++ }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            transferNotice("Upload stopped", "$saved of ${files.size} uploaded to ${folder.substringAfterLast('/')}; the rest did not reach the server.")
            throw e
        }
        transferNotice(if (saved == 1) "Uploaded ${files.first().name}" else "Uploaded $saved files", "To ${folder.substringAfterLast('/')}" +
            if (saved < files.size) ", ${files.size - saved} skipped" else "")
        val listing = c.listFiles(_state.value.path.ifEmpty { "Home" })
        raw = listing.items
        _state.update { it.copy(items = shown(it.path, raw), shared = emptyList(), message = if (saved == files.size) "Uploaded $saved file(s)" else "Uploaded $saved, skipped ${files.size - saved}") }
        loadRecent()
    }

    fun share(uris: List<Uri>) = _state.update { it.copy(shared = uris) }
    fun cancelShare() = _state.update { it.copy(shared = emptyList()) }

    fun uploadShared(folder: String) {
        val uris = _state.value.shared
        val resolver = getApplication<Application>().contentResolver
        _state.update { it.copy(shared = emptyList()) }
        viewModelScope.launch {
            // The other app may have withdrawn its permission, or the file may be gone.
            val files = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        val name = resolver.query(uri, null, null, null, null)?.use { q -> if (q.moveToFirst()) q.getString(q.getColumnIndexOrThrow("_display_name")) else null } ?: "shared"
                        val bytes = resolver.openInputStream(uri)!!.use { it.readBytes() }
                        Pending(name, bytes, resolver.getType(uri) ?: "application/octet-stream")
                    }.getOrNull()
                }
            }
            if (files.size < uris.size) _state.update { it.copy(message = if (files.isEmpty()) "The shared file could not be read" else "${uris.size - files.size} shared file(s) could not be read") }
            if (files.isNotEmpty()) startUpload(folder, files)
        }
    }

    fun clearDeviceCopies() = removeAllSaved()

    companion object {
        val IMAGES = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
        val TEXTS = setOf("txt", "md", "markdown", "json", "csv", "log", "yml", "yaml", "toml", "ini", "xml", "html", "css", "js", "py", "kt", "tex", "bib")
    }
}

/** A picture decoded at no more than about twice [size] on its shorter side. */
fun decodeSmall(bytes: ByteArray, size: Int): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size * 2) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** Only while the app is not on screen: there the snackbar already says it. */
private fun FilesViewModel.transferNotice(title: String, text: String) {
    val context = getApplication<android.app.Application>()
    val state = android.app.ActivityManager.RunningAppProcessInfo().also { android.app.ActivityManager.getMyMemoryState(it) }
    if (state.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) return
    org.curodav.design.CurodavNotify.channels(context, listOf(org.curodav.design.CurodavChannel("transfers", "Transfers", "When uploads finish or stop")))
    val open = android.app.PendingIntent.getActivity(context, 7, android.content.Intent(context, org.curodav.mini.MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        android.app.PendingIntent.FLAG_IMMUTABLE)
    val notification = org.curodav.design.CurodavNotify.builder(context, "transfers", org.curodav.mini.R.drawable.ic_notification, "org.curodav.mini.files.transfers")
        .setContentTitle(title).setContentText(text).setContentIntent(open).build()
    org.curodav.design.CurodavNotify.show(context, title.hashCode(), notification, "org.curodav.mini.files.transfers", org.curodav.mini.R.drawable.ic_notification, "Files")
}
