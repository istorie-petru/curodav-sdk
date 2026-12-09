package org.curodav.feeds

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.curodav.feeds.data.FeedsStore
import org.curodav.sdk.ApiException
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.addFeedSource
import org.curodav.sdk.changeFeedSource
import org.curodav.sdk.changeLink
import org.curodav.sdk.deleteFeedSource
import org.curodav.sdk.deleteLink
import org.curodav.sdk.feedSources
import org.curodav.sdk.saveLink

enum class Tab { Articles, Feeds, Links }
enum class Show { Unread, Starred, All }

sealed interface Screen {
    /** An article open in the reader. */
    data class Reader(val uid: String) : Screen
    data object Settings : Screen
    data object About : Screen
}

data class Shell(val connection: Connection? = null, val tab: Tab = Tab.Articles, val screens: List<Screen> = emptyList(), val show: Show = Show.Unread,
                 /** Only the articles of this source, or of this keyword group when `group` is set. */
                 val source: String = "", val group: String = "", val query: String = "", val connecting: Boolean = false, val message: String? = null,
                 /** A source or link change is on its way to the server. */
                 val working: Boolean = false)

class FeedsViewModel(app: Application) : AndroidViewModel(app) {
    private val connections = ConnectionStore(app)
    val settings = Settings.get(app)
    val store = FeedsStore.get(app)
    private val _shell = MutableStateFlow(Shell(connection = connections.load()))
    val shell = _shell.asStateFlow()
    val state = store.state

    init { if (_shell.value.connection != null) DigestWorker.start(app) }

    /** The server is asked before the connection is kept, so a wrong token says so at once. */
    fun connect(connection: Connection) {
        if (_shell.value.connecting) return
        val client = CurodavClient(connection)
        viewModelScope.launch {
            _shell.update { it.copy(connecting = true, message = null) }
            try {
                client.feedSources()
                connections.save(connection)
                _shell.update { it.copy(connection = connection, connecting = false) }
                DigestWorker.start(getApplication())
                refresh()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _shell.update { it.copy(connecting = false, message = explain(e)) }
            } finally { client.close() }
        }
    }

    /** Also picks up a connection another Curodav app passed on while this one was closed. */
    fun came() {
        val kept = connections.load()
        if (kept != _shell.value.connection) _shell.update { it.copy(connection = kept) }
        if (kept != null) { DigestWorker.start(getApplication()); refresh() }
    }

    fun refresh() {
        val c = connections.load() ?: return
        viewModelScope.launch {
            val client = CurodavClient(c)
            try { store.sync(client) } catch (e: Exception) {
                if (e is CancellationException) throw e
                say(explain(e))
            } finally { client.close() }
        }
    }

    /** The article opens and is read; reading it again later is the user's own choice. */
    fun open(uid: String) {
        store.mark(uid, read = true)
        _shell.update { it.copy(screens = it.screens + Screen.Reader(uid)) }
        pushMarks()
    }

    fun mark(uid: String, read: Boolean? = null, starred: Boolean? = null) { store.mark(uid, read, starred); pushMarks() }

    private fun pushMarks() {
        val c = connections.load() ?: return
        viewModelScope.launch {
            val client = CurodavClient(c)
            try { store.sync(client) } catch (_: Exception) {} finally { client.close() }
        }
    }

    fun markAllRead() {
        val c = connections.load() ?: return
        val s = _shell.value
        viewModelScope.launch {
            val client = CurodavClient(c)
            try {
                store.sync(client)
                if (s.group.isEmpty()) store.markAllRead(client, s.source)
                else state.value.kept.sources.filter { it.keyword == s.group }.forEach { store.markAllRead(client, it.uid) }
                say("Marked read")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                say(if (e is IOException) "Marking everything read needs the server" else explain(e))
            } finally { client.close() }
        }
    }

    /** A page shared from the browser. */
    fun share(text: String) {
        val url = Regex("https?://\\S+").find(text)?.value ?: return say("That is not a web address")
        store.share(url)
        say("Saving the link")
        refresh()
    }

    /** Follows a feed, or the feed a page points to. */
    fun addSource(address: String, keyword: String, importance: String, done: () -> Unit) =
        change("Following", done) { it.addFeedSource(address.trim(), keyword.trim(), importance) }

    fun changeSource(uid: String, title: String, keyword: String, importance: String, done: () -> Unit) =
        change("Saved", done) { it.changeFeedSource(uid, title.trim(), keyword.trim(), importance) }

    fun deleteSource(uid: String, done: () -> Unit) = change("No longer followed", done) {
        it.deleteFeedSource(uid)
        if (_shell.value.source == uid) _shell.update { s -> s.copy(source = "") }
    }

    /** A new link; without the server only its address waits on the phone, like a shared page. */
    fun addLink(address: String, title: String, keywords: List<String>, note: String, done: () -> Unit) =
        change("Saved", done, offline = { store.share(address.trim()); done(); say("Saved on this phone, sent when the server answers") }) {
            it.saveLink(address.trim(), title.trim(), keywords, note.trim())
        }

    fun changeLink(uid: String, address: String, title: String, keywords: List<String>, note: String, done: () -> Unit) =
        change("Saved", done) { it.changeLink(uid, address.trim(), title.trim(), keywords, note.trim()) }

    fun deleteLink(uid: String, done: () -> Unit) = change("Deleted", done) { it.deleteLink(uid) }

    /** One change to sources or links: it needs the server, and the lists are read again after it. */
    private fun change(said: String, done: () -> Unit, offline: (() -> Unit)? = null, run: suspend (CurodavClient) -> Unit) {
        val c = connections.load() ?: return
        if (_shell.value.working) return
        _shell.update { it.copy(working = true) }
        viewModelScope.launch {
            val client = CurodavClient(c)
            try {
                run(client)
                done()
                say(said)
                store.sync(client)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (e is IOException && offline != null) offline() else say(if (e is IOException) "Changing feeds and links needs the server" else explain(e))
            } finally { client.close(); _shell.update { it.copy(working = false) } }
        }
    }

    fun disconnect() { DigestWorker.stop(getApplication()); connections.clear(); store.clear(); _shell.value = Shell() }
    fun tab(tab: Tab) = _shell.update { it.copy(tab = tab, screens = emptyList()) }
    fun show(show: Show) = _shell.update { it.copy(show = show) }
    fun search(query: String) = _shell.update { it.copy(query = query) }
    /** Opens the articles of one source, or of one keyword group. */
    fun filter(source: String = "", group: String = "") = _shell.update { it.copy(tab = Tab.Articles, screens = emptyList(), source = source, group = group, show = Show.All) }
    fun push(screen: Screen) = _shell.update { it.copy(screens = it.screens + screen) }
    fun back() = _shell.update { if (it.screens.isNotEmpty()) it.copy(screens = it.screens.dropLast(1)) else if (it.source.isNotEmpty() || it.group.isNotEmpty()) it.copy(source = "", group = "") else it.copy(tab = Tab.Articles) }
    fun say(message: String) = _shell.update { it.copy(message = message) }
    fun clearMessage() = _shell.update { it.copy(message = null) }

    private fun explain(e: Exception): String = when {
        e is ApiException && e.status == 401 -> "The server did not accept the token"
        e is ApiException && e.status == 403 -> "This token is not for Feeds: make a new code in Curodav, Settings, Connections"
        e is ApiException && e.status in setOf(409, 422) -> serverSays(e.message.orEmpty()) ?: "The server refused that"
        e is ApiException && e.status == 404 -> "The server is older than the app"
        e is IOException -> "The server cannot be reached"
        else -> e.message ?: "Something went wrong"
    }
}

/** The sentence in a refusal's `{"detail": {"message": …}}`. */
internal fun serverSays(body: String): String? = Regex("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(body)?.groupValues?.get(1)?.replace("\\\"", "\"")
