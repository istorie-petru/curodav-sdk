package org.curodav.mini.notes

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.curodav.mini.notes.data.Blocks
import org.curodav.mini.notes.data.Note
import org.curodav.mini.notes.data.Snapshot
import org.curodav.mini.notes.data.Weeks
import org.curodav.sdk.notebookNames
import org.curodav.sdk.ApiException
import org.curodav.sdk.Citation
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.NoteMeta
import org.curodav.sdk.NotebookLibrary
import org.curodav.sdk.notebookIndex
import org.curodav.sdk.noteImage
import org.curodav.sdk.sourceCitation

sealed interface Screen {
    data class Editor(val uid: String, val editing: Boolean = false) : Screen
    /** The notes of a space, optionally of one of its tags; an empty space is "Unfiled". */
    data class Folder(val space: String, val tag: String = "") : Screen
    data class SourceView(val uid: String) : Screen
    data class SourceEdit(val uid: String) : Screen
    data class EntryView(val uid: String) : Screen
    data class EntryEdit(val uid: String) : Screen
    data object Templates : Screen
}

/** `Notes` is the list of every note, reached from All; the others are the chips. */
enum class Tab { Explore, Journal, Citations, Entries, Notes }

/** Text or pictures another app shared, waiting to be put in a note. */
data class Shared(val text: String = "", val pictures: List<Uri> = emptyList())

data class UiState(
    val connection: Connection? = null,
    val tab: Tab = Tab.Explore,
    val screens: List<Screen> = emptyList(),
    val syncing: Boolean = false,
    val progress: Pair<Int, Int>? = null,
    val offline: Boolean = false,
    val message: String? = null,
    val shared: Shared? = null,
    /** Open the New note sheet, with this space and tag chosen. */
    val creating: Pair<String, String>? = null,
    val citation: Pair<String, Citation>? = null,
)

class NotesViewModel(app: Application) : AndroidViewModel(app) {
    private val connections = ConnectionStore(app)
    val store = Notes.store(app)
    val settings = SettingsStore(app)
    private var client: CurodavClient? = null
    private val _state = MutableStateFlow(UiState(connection = connections.load()))
    val state = _state.asStateFlow()
    private var sendJob: Job? = null
    private val namesFile = File(app.filesDir, "names.json")
    /** The names the Markdown text writes by, kept for writing offline (JSON as the server sends it). */
    val names = MutableStateFlow(runCatching { namesFile.readText() }.getOrDefault("{}"))

    init {
        _state.value.connection?.let { client = CurodavClient(it) }
        if (client != null) { refresh(); ReminderWorker.schedule(app, androidx.work.ExistingWorkPolicy.KEEP) }
    }

    override fun onCleared() { client?.close() }

    /** The shell has checked the connection and kept it. */
    fun connected(connection: Connection) {
        // Another server's notes never mix with the ones kept.
        if (_state.value.connection?.baseUrl?.let { it != connection.baseUrl } == true) store.clear()
        client?.close(); client = CurodavClient(connection)
        _state.update { it.copy(connection = connection, message = null) }
        ReminderWorker.schedule(getApplication())
        refresh()
    }

    fun disconnect() {
        client?.close(); client = null
        store.clear(); File(getApplication<Application>().filesDir, "names.json").delete(); Notes.pictures(getApplication()).deleteRecursively()
        androidx.work.WorkManager.getInstance(getApplication()).cancelAllWork()
        Widget.refresh(getApplication())
        _state.value = UiState()
    }

    fun refresh() {
        val c = client ?: return
        if (_state.value.syncing) return
        viewModelScope.launch {
            _state.update { it.copy(syncing = true) }
            try {
                withContext(Dispatchers.IO) { Notes.sync(getApplication()).run(server(c)) { done, all -> _state.update { it.copy(progress = done to all) } } }
                _state.update { it.copy(syncing = false, offline = false, progress = null) }
                Widget.refresh(getApplication())
                fetchNames(c)
                fetchPictures()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(syncing = false, progress = null, offline = e is java.io.IOException, message = if (e is java.io.IOException) null else explain(e)) }
                SendWorker.schedule(getApplication())
            }
        }
    }

    /** Sends a little after the last change, and later by itself if there is no connection now. */
    fun sendSoon(wait: Long = 2500) {
        sendJob?.cancel()
        SendWorker.schedule(getApplication())
        val c = client ?: return
        sendJob = viewModelScope.launch {
            delay(wait)
            try {
                withContext(Dispatchers.IO) { Notes.sync(getApplication()).send(server(c)) }
                _state.update { it.copy(offline = false) }
                Widget.refresh(getApplication())
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(offline = e is java.io.IOException) }
            }
        }
    }

    private suspend fun fetchNames(c: CurodavClient) {
        runCatching { c.notebookNames() }.onSuccess { text ->
            names.value = text
            withContext(Dispatchers.IO) { namesFile.writeText(text) }
        }.onFailure { if (it is CancellationException) throw it }
    }

    /** Keeps every note's pictures on the phone, on Wi-Fi unless mobile data is allowed. */
    private suspend fun fetchPictures() {
        val c = client ?: return
        val metered = getApplication<Application>().getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        if (metered && !settings.flow.value.picturesOnMobile) return
        withContext(Dispatchers.IO) {
            val folder = Notes.pictures(getApplication())
            val wanted = store.snapshot.value.notes.values.asSequence().flatMap { n -> Regex("/notebook/images/([A-Za-z0-9-]+)").findAll(n.blocks.toString()).map { it.groupValues[1] } }
                .filter { !File(folder, it).exists() && !it.startsWith("local-") }.distinct().toList()
            for (id in wanted) {
                try {
                    val part = File(folder, "$id.part")
                    part.writeBytes(c.noteImage(id).first); part.renameTo(File(folder, id))
                } catch (e: ApiException) { continue }
            }
        }
    }

    /** One picture for the editor, from the phone or else the server. Called off the main thread. */
    fun picture(id: String): File? {
        if (!id.matches(Regex("[A-Za-z0-9-]+"))) return null
        val file = File(Notes.pictures(getApplication()), id)
        if (file.exists()) return file
        val c = client ?: return null
        return runCatching { kotlinx.coroutines.runBlocking { file.writeBytes(c.noteImage(id).first) }; file }.getOrNull()
    }

    // ---- Navigation ----

    fun tab(tab: Tab) = _state.update { it.copy(tab = tab, screens = emptyList()) }
    fun show(screen: Screen) = _state.update { it.copy(screens = it.screens + screen) }
    fun replace(screen: Screen) = _state.update { it.copy(screens = it.screens.dropLast(1) + screen) }
    fun back() = _state.update { if (it.screens.isNotEmpty()) it.copy(screens = it.screens.dropLast(1)) else it.copy(tab = Tab.Explore) }
    fun say(message: String) = _state.update { it.copy(message = message) }
    fun clearMessage() = _state.update { it.copy(message = null) }
    fun creating(space: String = "", tag: String = "") = _state.update { it.copy(creating = space to tag) }
    fun stopCreating() = _state.update { it.copy(creating = null) }

    // ---- Notes ----

    fun createNote(title: String, template: String, tag: String, type: String, blocks: List<JsonObject> = emptyList()): String {
        val from = store.note(template)
        val space = store.snapshot.value.index.spaces.firstOrNull { tag in it.tags }?.name.orEmpty()
        val now = Instant.now().toString()
        val note = store.create(NoteMeta("", title.ifBlank { "Untitled" }, type.ifBlank { from?.meta?.note_type.orEmpty() }, tags = if (tag.isEmpty()) emptyList() else listOf(tag),
            space = space, created_at = now, updated_at = now), JsonArray((from?.blocks ?: emptyList()) + blocks), from?.properties.orEmpty())
        sendSoon()
        return note.uid
    }

    /** Opens a week's journal note, starting it from the journal template when there is none. */
    fun openWeek(week: String = Weeks.key(LocalDate.now())) {
        val snapshot = store.snapshot.value
        val existing = snapshot.notes.values.firstOrNull { it.meta.journal_week == week && !it.meta.template }
        val uid = existing?.uid ?: run {
            val template = snapshot.notes[snapshot.index.journal_template]
            val now = Instant.now().toString()
            store.create(NoteMeta("", week, template?.meta?.note_type.orEmpty(), journal_week = week, created_at = now, updated_at = now),
                template?.blocks ?: JsonArray(emptyList()), template?.properties.orEmpty()).uid.also { sendSoon() }
        }
        show(Screen.Editor(uid, editing = existing == null || Blocks.isEmpty(existing.blocks)))
    }

    private fun change(uid: String, vararg fields: String, wait: Long = 2500, edit: Note.() -> Note) {
        store.update(uid) { note -> note.change(*fields) { edit().let { it.copy(meta = it.meta.copy(updated_at = Instant.now().toString())) } } }
        sendSoon(wait)
    }

    /** The editor's text; the same text again is not a change. */
    fun write(uid: String, blocks: JsonArray) {
        val note = store.note(uid) ?: return
        if (!note.loaded || note.blocks == blocks) return
        change(uid, "blocks") { copy(blocks = blocks) }
    }

    fun rename(uid: String, title: String) {
        if (store.note(uid)?.meta?.title == title) return
        change(uid, "title") { copy(meta = meta.copy(title = title)) }
    }

    fun pin(uid: String, on: Boolean) { store.update(uid) { it.change("pinned") { copy(meta = meta.copy(pinned = on)) } }; sendSoon(200); Widget.refresh(getApplication()) }

    fun setTags(uid: String, tags: List<String>) {
        val space = store.snapshot.value.index.spaces.firstOrNull { s -> tags.any { it in s.tags } }?.name.orEmpty()
        change(uid, "tags") { copy(meta = meta.copy(tags = tags, space = space)) }
    }

    fun setType(uid: String, type: String) = change(uid, "note_type") { copy(meta = meta.copy(note_type = type)) }
    fun setProperties(uid: String, properties: Map<String, String>) = change(uid, "properties") { copy(properties = properties) }
    fun setSources(uid: String, sources: List<String>) = change(uid, "sources", wait = 200) { copy(sources = sources) }

    /** Keeps a picked picture on the phone, scaled as the web does, and answers with the path the note names it by. */
    suspend fun addPicture(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            require(uri.scheme == "content")
            val resolver = getApplication<Application>().contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
            var bitmap = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }!!
            val longest = maxOf(bitmap.width, bitmap.height)
            if (longest > 1600) bitmap = Bitmap.createScaledBitmap(bitmap, bitmap.width * 1600 / longest, bitmap.height * 1600 / longest, true)
            val rotation = resolver.openInputStream(uri)!!.use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }
            val turn = when (rotation) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
            if (turn != 0f) bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, android.graphics.Matrix().apply { postRotate(turn) }, true)
            val id = "local-" + UUID.randomUUID()
            File(Notes.pictures(getApplication()), id).outputStream().use { bitmap.compress(if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 85, it) }
            "/notebook/images/$id"
        }.getOrNull()
    }

    /** Puts shared text and pictures at the end of a note, or in a new one. */
    fun addShared(uid: String?, title: String, text: String, pictures: List<Uri>) {
        viewModelScope.launch {
            val blocks = Blocks.paragraphs(text) + pictures.mapNotNull { addPicture(it) }.map { Blocks.picture(it) }
            val target = if (uid == null) createNote(title.ifBlank { text.lineSequence().map { it.replace(Regex("https?://\\S+"), "").trim() }.firstOrNull { it.isNotEmpty() }.orEmpty().take(60) }, "", settings.flow.value.defaultTag, "", blocks)
            else uid.also { id -> change(id, "blocks") { copy(blocks = JsonArray(this.blocks + blocks)) } }
            _state.update { it.copy(shared = null, message = "Added", screens = listOf(Screen.Editor(target))) }
        }
    }

    fun receive(shared: Shared) = _state.update { it.copy(shared = shared) }
    fun dismissShared() = _state.update { it.copy(shared = null) }

    // ---- Library ----

    fun saveSource(uid: String, fields: JsonObject) { store.edit("source", uid, fields); sendThenReadLibrary() }
    fun saveEntry(uid: String, fields: JsonObject) { store.edit("entry", uid, fields); sendThenReadLibrary() }

    private fun sendThenReadLibrary() {
        val c = client ?: return sendSoon()
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Notes.sync(getApplication()).send(server(c))
                    store.takeLibrary(server(c).library())
                }
                _state.update { it.copy(offline = false) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(offline = e is java.io.IOException) }
                SendWorker.schedule(getApplication())
            }
        }
    }

    fun keepBoth(uid: String) {
        val edit = store.snapshot.value.edits.firstOrNull { it.uid == uid } ?: return
        store.discard(edit); store.edit(edit.kind, edit.uid, edit.fields, allowDuplicate = true); sendThenReadLibrary()
    }

    fun discardEdit(uid: String) { store.snapshot.value.edits.firstOrNull { it.uid == uid }?.let(store::discard) }

    private fun citationFile(uid: String) = File(getApplication<Application>().filesDir, "citations/${uid.filter { it.isLetterOrDigit() || it == '-' }}.json")

    /** The kept footnote and reference at once, then the server's. */
    fun loadCitation(uid: String) {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val file = citationFile(uid)
        _state.update { s -> s.copy(citation = runCatching { uid to json.decodeFromString(Citation.serializer(), file.readText()) }.getOrNull()) }
        val c = client ?: return
        viewModelScope.launch {
            runCatching { c.sourceCitation(uid) }.onSuccess { found ->
                withContext(Dispatchers.IO) { file.parentFile?.mkdirs(); file.writeText(json.encodeToString(Citation.serializer(), found)) }
                _state.update { it.copy(citation = uid to found) }
            }.onFailure { if (it is CancellationException) throw it }
        }
    }

    private fun explain(e: Exception): String = when {
        e is ApiException && e.status == 401 -> "The server did not accept the token"
        e is ApiException && e.status == 403 -> "The token may not do this: pair the phone again with a Curodav Mini code"
        e is ApiException && e.status == 404 -> "The server has the Notebook switched off, or is older than the app"
        e is java.io.IOException -> "The server cannot be reached"
        else -> e.message ?: "Something went wrong"
    }
}
