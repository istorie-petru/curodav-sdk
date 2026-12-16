package org.curodav.feeds.data

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.curodav.sdk.ApiException
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.FeedItem
import org.curodav.sdk.FeedSource
import org.curodav.sdk.SavedLink
import org.curodav.sdk.feedItems
import org.curodav.sdk.feedSources
import org.curodav.sdk.markFeedItem
import org.curodav.sdk.markFeedsRead
import org.curodav.sdk.saveLink
import org.curodav.sdk.savedLinks

/** A read or star change made here that the server has not heard yet. */
@Serializable
data class Mark(val uid: String, val read: Boolean? = null, val starred: Boolean? = null)

/** What was last read, and the changes waiting. The server stays the truth; this is a copy for reading offline. */
@Serializable
data class Kept(val sources: List<FeedSource> = emptyList(), val items: List<FeedItem> = emptyList(), val links: List<SavedLink> = emptyList(),
                val marks: List<Mark> = emptyList(), val read: Long = 0, val sharedLinks: List<String> = emptyList())

data class FeedsState(val kept: Kept = Kept(), val syncing: Boolean = false, val offline: Boolean = false, val needsPairing: Boolean = false) {
    /** The articles with the waiting changes shown over them. */
    val items: List<FeedItem> by lazy { Marks.apply(kept.items, kept.marks) }
    val waiting get() = kept.marks.size + kept.sharedLinks.size
}

object Marks {
    /** A change to an article that already waits joins it. */
    fun add(marks: List<Mark>, mark: Mark): List<Mark> {
        val old = marks.firstOrNull { it.uid == mark.uid } ?: return marks + mark
        return marks.map { if (it.uid == mark.uid) old.copy(read = mark.read ?: old.read, starred = mark.starred ?: old.starred) else it }
    }

    fun apply(items: List<FeedItem>, marks: List<Mark>): List<FeedItem> {
        if (marks.isEmpty()) return items
        val by = marks.associateBy { it.uid }
        return items.map { i -> by[i.uid]?.let { m -> i.copy(read = m.read ?: i.read, starred = m.starred ?: i.starred) } ?: i }
    }

    /** What each source shows as unread once the waiting changes are counted. */
    fun unread(items: List<FeedItem>): Map<String, Int> = items.filter { !it.read }.groupingBy { it.source }.eachCount()
}

class FeedsStore private constructor(context: Context) {
    private val app = context.applicationContext
    private val file = File(app.filesDir, "feeds.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val writing = Mutex()
    private val syncing = Mutex()
    private val _state = MutableStateFlow(FeedsState(kept = runCatching { json.decodeFromString(Kept.serializer(), file.readText()) }.getOrDefault(Kept())))
    val state = _state.asStateFlow()

    private fun keep(change: (Kept) -> Kept) {
        _state.update { it.copy(kept = change(it.kept)) }
        val data = _state.value.kept
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(json.encodeToString(Kept.serializer(), data))
        part.renameTo(file)
        // Every change, read here or on the server, is drawn again on the home screen.
        org.curodav.feeds.FeedsWidget.refresh(app)
    }

    fun clear() { file.delete(); _state.value = FeedsState() }

    fun mark(uid: String, read: Boolean? = null, starred: Boolean? = null) = keep { it.copy(marks = Marks.add(it.marks, Mark(uid, read, starred))) }

    /** Everything on the server read at the time of the call; the waiting changes go first. */
    suspend fun sync(client: CurodavClient) {
        if (!syncing.tryLock()) return
        _state.update { it.copy(syncing = true) }
        try {
            send(client)
            val sources = client.feedSources()
            val items = client.feedItems()
            // NSFW links belong to Pineart's NSFW mode only; the server leaves them out too, this covers an older server.
            val links = client.savedLinks().filterNot { l -> l.keywords.any { it.equals("NSFW", ignoreCase = true) } }
            // A change made while reading stays waiting and shows over what was read.
            writing.withLock { keep { it.copy(sources = sources, items = items, links = links, read = System.currentTimeMillis()) } }
            _state.update { it.copy(syncing = false, offline = false, needsPairing = false) }
        } catch (e: Exception) {
            _state.update { it.copy(syncing = false, offline = e is IOException, needsPairing = e is ApiException && e.status == 403) }
            if (e !is IOException && !(e is ApiException && e.status == 403)) throw e
        } finally { syncing.unlock() }
    }

    /** One change at a time; an article the server no longer has is forgotten. */
    private suspend fun send(client: CurodavClient) {
        for (m in _state.value.kept.marks) {
            try { client.markFeedItem(m.uid, m.read, m.starred) } catch (e: ApiException) { if (e.status != 404) throw e }
            keep { it.copy(marks = it.marks.filterNot { x -> x == m }) }
        }
        for (url in _state.value.kept.sharedLinks) {
            try { client.saveLink(url) } catch (e: ApiException) { if (e.status !in 400..499) throw e }
            keep { it.copy(sharedLinks = it.sharedLinks - url) }
        }
    }

    /** A page shared from the browser; saved at once when the server is there, kept until it is when not. */
    fun share(url: String) = keep { it.copy(sharedLinks = (it.sharedLinks + url).distinct()) }

    suspend fun markAllRead(client: CurodavClient, source: String) {
        client.markFeedsRead(source)
        keep { k -> k.copy(items = k.items.map { if (source.isEmpty() || it.source == source) it.copy(read = true) else it }) }
    }

    companion object {
        @Volatile private var one: FeedsStore? = null
        fun get(context: Context): FeedsStore = one ?: synchronized(this) { one ?: FeedsStore(context.applicationContext).also { one = it } }
        fun client(context: Context): CurodavClient? = ConnectionStore(context).load()?.let { CurodavClient(it) }
    }
}
