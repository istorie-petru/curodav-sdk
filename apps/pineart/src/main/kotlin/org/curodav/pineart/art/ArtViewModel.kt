package org.curodav.pineart.art

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.pineart.data.Logic
import org.curodav.pineart.data.Search
import org.curodav.sdk.ApiException
import org.curodav.sdk.ArtCollection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.Picture
import org.curodav.sdk.addVersion
import org.curodav.sdk.art
import org.curodav.sdk.artChange
import org.curodav.sdk.artImage
import org.curodav.sdk.artPart
import org.curodav.sdk.fields
import org.curodav.sdk.lookAlikes
import org.curodav.sdk.savePicture
import org.curodav.sdk.setLinkCover

data class ArtState(
    val art: ArtCollection = ArtCollection(),
    val nsfw: Boolean = false,
    /** NSFW mode asks for the screen lock and does not outlast a longer absence. */
    val locked: Boolean = true,
    val search: Search = Search(seed = (System.currentTimeMillis() / 1000).toInt()),
    /** Pictures another app shared, waiting to be saved. */
    val incoming: List<Uri> = emptyList(),
    val busy: Boolean = false,
    val offline: Boolean = false,
    val message: String? = null,
    val lookAlikes: List<List<String>>? = null,
    /** A file ready to be handed to another app. */
    val share: File? = null,
    /** Pictures just moved to the bin, which can be brought back. */
    val binned: List<String> = emptyList(),
)

class ArtViewModel(app: Application) : AndroidViewModel(app) {
    private val connections = ConnectionStore(app)
    private val prefs = app.getSharedPreferences("art", Application.MODE_PRIVATE)
    private val cache = File(app.filesDir, "art.json")
    private val json = Json { ignoreUnknownKeys = true }
    private var client: CurodavClient? = null
    private var address: String? = null
    private val _state = MutableStateFlow(ArtState(
        runCatching { Logic.keepable(json.decodeFromString(ArtCollection.serializer(), cache.readText())) }.getOrDefault(ArtCollection()),
        prefs.getBoolean("nsfw", false) && !prefs.getBoolean("lock", true), locked = prefs.getBoolean("lock", true)))
    val state = _state.asStateFlow()

    init {
        // Before 2026-12-16 pictures seen in NSFW mode were kept in the picture cache like any other; it is emptied once.
        if (!prefs.getBoolean("nsfw_cache_emptied", false)) {
            viewModelScope.launch(Dispatchers.IO) { File(app.cacheDir, "covers").deleteRecursively(); prefs.edit().putBoolean("nsfw_cache_emptied", true).apply() }
        }
    }

    override fun onCleared() { client?.close() }

    fun connected() {
        val connection = connections.load() ?: return
        if (address == connection.baseUrl + connection.token) return
        address = connection.baseUrl + connection.token
        client?.close(); client = CurodavClient(connection)
        refresh()
    }

    fun signedOut() {
        cache.delete(); prefs.edit().clear().apply(); client?.close(); client = null; address = null
        org.curodav.pineart.refreshWidgets(getApplication())
        _state.update { ArtState(incoming = it.incoming) }
    }

    private var readAt = 0L

    private suspend fun read(c: CurodavClient) {
        // A large collection is unpacked away from the screen, and written down only when it differs. Sensitive pictures are asked
        // for only in NSFW mode, and never written down: the phone's storage holds none of them.
        val found = withContext(Dispatchers.Default) { c.art(sensitive = _state.value.nsfw) }
        val changed = withContext(Dispatchers.Default) { found != _state.value.art }
        if (changed) withContext(Dispatchers.IO) { cache.writeText(json.encodeToString(ArtCollection.serializer(), Logic.keepable(found))); org.curodav.pineart.refreshWidgets(getApplication()) }
        readAt = System.currentTimeMillis()
        _state.update { it.copy(art = if (changed) found else it.art, offline = false) }
    }

    /** Reads again only when what is shown is a few minutes old, so moving between pages costs nothing. */
    fun refreshIfOld() { if (System.currentTimeMillis() - readAt > 3 * 60_000L) refresh() }

    fun refresh() {
        val c = client ?: return
        viewModelScope.launch {
            try { read(c) } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(offline = e is IOException, message = if (e is IOException) it.message else explain(e)) }
            }
        }
    }

    /** Turning NSFW mode off forgets the sensitive pictures at once; either way the collection is read again for the mode. */
    fun nsfw(on: Boolean) {
        prefs.edit().putBoolean("nsfw", on).apply()
        _state.update { it.copy(nsfw = on, art = if (on) it.art else Logic.keepable(it.art)) }
        readAt = 0L; refresh()
    }
    fun lock(on: Boolean) { prefs.edit().putBoolean("lock", on).apply(); _state.update { it.copy(locked = on) } }

    private var leftAt = 0L
    fun left() { leftAt = android.os.SystemClock.elapsedRealtime() }
    /** A minute away is enough for share sheets and the picker; after longer, a locked NSFW mode is off again. */
    fun came() { if (leftAt > 0 && _state.value.locked && _state.value.nsfw && android.os.SystemClock.elapsedRealtime() - leftAt > 60_000) nsfw(false); leftAt = 0 }
    fun search(change: (Search) -> Search) = _state.update { it.copy(search = change(it.search)) }
    fun reshuffle() { search { it.copy(seed = it.seed + 1) }; refresh() }
    fun say(message: String) = _state.update { it.copy(message = message) }
    fun clearMessage() = _state.update { it.copy(message = null) }

    private fun explain(e: Exception): String = when {
        e is IOException -> "This needs a connection to the server"
        e is ApiException && e.status == 403 -> "The token may not change media: pair the phone again"
        e is ApiException && e.status == 404 -> "Not found on the server; it may be older than the app"
        e is ApiException -> Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(e.message.orEmpty())?.groupValues?.get(1) ?: "The server refused the change"
        else -> e.message ?: "Something went wrong"
    }

    /** One change on the server, after which the collection is read again. */
    fun act(done: String? = null, then: () -> Unit = {}, call: suspend (CurodavClient) -> Unit) {
        val c = client ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                call(c)
                _state.update { it.copy(message = done) }
                then()
                runCatching { read(c) }.onFailure { if (it is CancellationException) throw it }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(message = explain(e)) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    private fun change(method: String, path: String, body: JsonObject? = null, done: String? = null, then: () -> Unit = {}) =
        act(done, then) { it.artChange(method, path, body) }

    // ---- pictures ----

    fun edit(uid: String, title: String, description: String, source: String, keywords: List<String>) =
        change("PATCH", "items/$uid", fields("title" to title, "description" to description, "source_url" to source, "tags" to keywords), "Saved")

    fun addKeyword(uids: List<String>, keyword: String) = change("POST", "bulk", fields("uids" to uids, "add" to listOf(keyword)), "Keyword added")
    fun addToBoard(uids: List<String>, board: String) = change("PUT", "boards/$board/items", fields("add" to uids), "Added to the board")
    fun removeFromBoard(uids: List<String>, board: String) = change("PUT", "boards/$board/items", fields("remove" to uids), "Removed from the board")
    fun order(board: String, uids: List<String>) = change("PUT", "boards/$board/items", fields("order" to uids))
    fun bin(uids: List<String>) = change("POST", "bulk", fields("uids" to uids, "delete" to true)) { _state.update { it.copy(binned = uids) } }
    fun undoBin() { val uids = _state.value.binned; _state.update { it.copy(binned = emptyList()) }; act { c -> uids.forEach { c.artChange("POST", "items/$it/restore") } } }
    fun forgetBinned() = _state.update { it.copy(binned = emptyList()) }
    fun restore(uid: String) = change("POST", "items/$uid/restore", done = "Restored")
    fun purge(uids: List<String>) = act("Deleted for good") { c -> uids.forEach { c.artChange("DELETE", "items/$it?forever=true") } }

    fun showVersion(uid: String, version: String) = change("PUT", "items/$uid/shown", fields("version" to version))
    fun detach(uid: String, version: String) = change("DELETE", "items/$uid/versions/$version", done = "Now a picture of its own")
    fun addVersion(uid: String, picked: Uri, label: String) = act("Version added") { it.addVersion(uid, bytes(picked), label) }
    fun crop(uid: String, box: List<Float>, target: String, board: String, then: () -> Unit) =
        change("POST", "items/$uid/crop", fields("box" to box, "target" to target, "board" to board), "Cropped", then)

    fun share(picture: Picture) = act { c ->
        val data = c.artImage(picture.uid)
        val file = withContext(Dispatchers.IO) {
            val folder = File(getApplication<Application>().cacheDir, "share").apply { deleteRecursively(); mkdirs() }
            File(folder, name(picture, data)).apply { writeBytes(data) }
        }
        _state.update { it.copy(share = file) }
    }

    fun shared() = _state.update { it.copy(share = null) }

    private fun name(picture: Picture, data: ByteArray): String {
        val ext = when { data.size > 3 && data[0] == 0x89.toByte() -> "png"; data.size > 3 && data[0] == 0x47.toByte() -> "gif"; data.size > 12 && data[8] == 0x57.toByte() -> "webp"; else -> "jpg" }
        return picture.title.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().take(60).ifEmpty { "picture-" + picture.uid.take(8) } + ".$ext"
    }

    /** Keeps the original in the phone's Pictures, where the gallery shows it. */
    fun download(picture: Picture) = act("Saved to Pictures/Pineart") { c ->
        val data = c.artImage(picture.uid)
        withContext(Dispatchers.IO) {
            val app = getApplication<Application>()
            val name = name(picture, data)
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/" + name.substringAfterLast('.').replace("jpg", "jpeg"))
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Pineart")
                }
                val target = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IllegalStateException("The picture could not be saved")
                app.contentResolver.openOutputStream(target)?.use { it.write(data) } ?: throw IllegalStateException("The picture could not be saved")
            } else File(app.getExternalFilesDir(Environment.DIRECTORY_PICTURES), name).writeBytes(data)
        }
    }

    private suspend fun bytes(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        // Only content another app hands over is read, never a path into this app.
        require(uri.scheme == "content") { "This picture cannot be read" }
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("This picture cannot be read")
    }

    // ---- keywords, categories, rules ----

    fun saveKeyword(name: String, newName: String, category: String, sensitive: Boolean, link: String) =
        change("PUT", "keywords/${artPart(name)}", fields("name" to newName, "category" to category, "sensitive" to sensitive, "link_url" to link), "Saved")
    fun mergeKeyword(name: String, into: String) = change("POST", "keywords/${artPart(name)}/merge", fields("into" to into), "Joined with $into")
    fun deleteKeywords(names: List<String>) = act("Deleted") { c -> names.forEach { c.artChange("DELETE", "keywords/${artPart(it)}") } }
    fun saveCategory(name: String, newName: String, links: Boolean) = change("PUT", "categories/${artPart(name)}", fields("name" to newName, "links_enabled" to links), "Saved")
    fun deleteCategory(name: String) = change("DELETE", "categories/${artPart(name)}", done = "Deleted")
    fun addRule(name: String, from: String, to: String, via: String) = change("POST", "rules", fields("name" to name, "from_category" to from, "to_category" to to, "via_category" to via), "Rule added")
    fun deleteRule(uid: String) = change("DELETE", "rules/$uid", done = "Deleted")
    fun findLookAlikes() = act { c -> val found = c.lookAlikes(); _state.update { it.copy(lookAlikes = found) } }

    // ---- boards, links, profile ----

    fun saveBoard(uid: String, name: String, description: String, dynamic: Boolean, all: Boolean, query: List<String>, tabs: List<String>, add: List<String> = emptyList()) {
        val body = fields("name" to name, "description" to description, "dynamic" to dynamic, "match_mode" to if (all) "all" else "any", "query" to query, "sub_tags" to tabs)
        act("Saved") { c ->
            val made = c.artChange(if (uid.isEmpty()) "POST" else "PATCH", if (uid.isEmpty()) "boards" else "boards/$uid", body)
            if (add.isNotEmpty()) c.artChange("PUT", "boards/${(made["uid"] as JsonPrimitive).content}/items", fields("add" to add))
        }
    }

    fun deleteBoard(uid: String, then: () -> Unit) = change("DELETE", "boards/$uid", done = "Board deleted", then = then)

    fun saveLink(uid: String, title: String, url: String, description: String, group: String, cover: Uri?) = act("Saved") { c ->
        val body = fields("title" to title, "url" to url, "description" to description, "group_name" to group)
        val made = c.artChange(if (uid.isEmpty()) "POST" else "PATCH", if (uid.isEmpty()) "links" else "links/$uid", body)
        if (cover != null) c.setLinkCover((made["uid"] as JsonPrimitive).content, bytes(cover))
    }

    fun deleteLink(uid: String) = change("DELETE", "links/$uid", done = "Deleted")
    /** Writes Curodav's own profile, the one every app shows. */
    fun profile(name: String, description: String) = change("PUT", "profile", fields("display_name" to name, "description" to description), "Saved")

    // ---- saving shared pictures ----

    fun receive(pictures: List<Uri>) = _state.update { it.copy(incoming = pictures.take(50)) }
    fun dismissIncoming() = _state.update { it.copy(incoming = emptyList()) }

    fun save(title: String, keywords: String, board: String) {
        val c = client ?: return say("Connect to your server first")
        val pictures = _state.value.incoming
        if (pictures.isEmpty() || _state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            var done = 0
            try {
                for (uri in pictures) { c.savePicture(bytes(uri), if (pictures.size == 1) title else "", keywords, board); done++ }
                _state.update { it.copy(busy = false, incoming = emptyList(), message = if (done == 1) "Picture saved" else "$done pictures saved") }
                refresh()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // What was saved leaves the list, so trying again sends only the rest.
                _state.update { it.copy(busy = false, incoming = pictures.drop(done), message = "Not saved: ${explain(e)}") }
            }
        }
    }
}
