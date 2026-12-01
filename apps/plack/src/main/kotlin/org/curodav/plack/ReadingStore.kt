package org.curodav.plack

import java.io.File
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.curodav.sdk.ApiException
import org.curodav.sdk.Bookmark
import org.curodav.sdk.Highlight
import org.curodav.sdk.Reading
import org.curodav.sdk.ReadingPlace

/** What the phone keeps for one book: the place and highlights, plus what the server has not received yet. */
@Serializable
data class LocalReading(
    val place: ReadingPlace? = null,
    val placeUnsent: Boolean = false,
    val highlights: List<Highlight> = emptyList(),
    val toAdd: List<String> = emptyList(),
    val toRemove: List<String> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val marksToAdd: List<String> = emptyList(),
    val marksToRemove: List<String> = emptyList(),
    /** Seconds read and not yet sent, by day. */
    val seconds: Map<String, Int> = emptyMap(),
) {
    fun timed(day: String, more: Int) = copy(seconds = seconds + (day to (seconds[day] ?: 0) + more))
    fun moved(cfi: String, fraction: Double, at: Instant = Instant.now()) = copy(place = ReadingPlace(cfi, fraction, at.toString()), placeUnsent = true)

    fun added(h: Highlight) = copy(highlights = highlights + h, toAdd = toAdd + h.uid)

    fun removed(uid: String) = copy(highlights = highlights.filterNot { it.uid == uid }, toAdd = toAdd - uid, toRemove = toRemove + uid)

    /** A highlight with another colour or note replaces the old one, under a new id. */
    fun replaced(old: String, next: Highlight) = removed(old).added(next)

    fun marked(b: Bookmark) = copy(bookmarks = bookmarks + b, marksToAdd = marksToAdd + b.uid)

    fun unmarked(uid: String) = copy(bookmarks = bookmarks.filterNot { it.uid == uid }, marksToAdd = marksToAdd - uid, marksToRemove = marksToRemove + uid)

    /** The server's copy taken in, keeping what is still unsent. A place read elsewhere is only offered, see [elsewhere]. */
    fun merged(server: Reading) = copy(
        highlights = server.highlights.filterNot { it.uid in toRemove } + highlights.filter { h -> h.uid in toAdd && server.highlights.none { it.uid == h.uid } },
        bookmarks = server.bookmarks.filterNot { it.uid in marksToRemove } + bookmarks.filter { b -> b.uid in marksToAdd && server.bookmarks.none { it.uid == b.uid } },
        place = place ?: server.position,
    )

    /** The server's place, when it was read after ours and is somewhere else. */
    fun elsewhere(server: Reading): ReadingPlace? {
        val theirs = server.position ?: return null
        val ours = place ?: return null
        val later = runCatching { time(theirs.updated_at).isAfter(time(ours.updated_at).plusSeconds(5)) }.getOrDefault(false)
        return theirs.takeIf { later && kotlin.math.abs(it.fraction - ours.fraction) > 0.01 }
    }

    private fun time(text: String) = java.time.OffsetDateTime.parse(text).toInstant()
}

/** Sends what a book has not sent yet; an interrupted run is simply run again. */
interface ReadingServer {
    suspend fun add(uid: String, h: Highlight)
    suspend fun remove(uid: String, highlight: String)
    suspend fun position(uid: String, place: ReadingPlace)
    suspend fun time(uid: String, day: String, seconds: Int) {}
    suspend fun mark(uid: String, bookmark: Bookmark) {}
    suspend fun unmark(uid: String, bookmark: String) {}
}

class ReadingStore(private val folder: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private fun file(uid: String) = File(folder, "${uid.filter { it.isLetterOrDigit() || it == '-' }}.json")

    @Synchronized
    fun load(uid: String): LocalReading = runCatching { json.decodeFromString<LocalReading>(file(uid).readText()) }.getOrDefault(LocalReading())

    @Synchronized
    fun update(uid: String, change: (LocalReading) -> LocalReading): LocalReading {
        val next = change(load(uid))
        folder.mkdirs()
        val part = File(file(uid).path + ".part")
        part.writeText(json.encodeToString(LocalReading.serializer(), next))
        part.renameTo(file(uid))
        return next
    }

    /** The books with something still to send. */
    fun pending(): List<String> = folder.listFiles { f -> f.name.endsWith(".json") }.orEmpty().map { it.name.removeSuffix(".json") }
        .filter { load(it).let { r -> r.placeUnsent || r.toAdd.isNotEmpty() || r.toRemove.isNotEmpty() || r.marksToAdd.isNotEmpty() || r.marksToRemove.isNotEmpty() || r.seconds.isNotEmpty() } }

    /** A book no longer in the library takes nothing more, so what was waiting for it is let go. */
    private suspend fun unlessGone(call: suspend () -> Unit) {
        try { call() } catch (e: ApiException) { if (e.status != 404) throw e }
    }

    suspend fun send(uid: String, server: ReadingServer) {
        val now = load(uid)
        for (id in now.toAdd) {
            val h = now.highlights.firstOrNull { it.uid == id } ?: continue
            unlessGone { server.add(uid, h) }
            update(uid) { it.copy(toAdd = it.toAdd - id) }
        }
        for (id in now.toRemove) {
            unlessGone { server.remove(uid, id) }
            update(uid) { it.copy(toRemove = it.toRemove - id) }
        }
        for ((day, total) in now.seconds) {
            // The server takes at most two minutes at a time.
            var left = total
            while (left > 0) {
                val part = minOf(left, 120)
                unlessGone { server.time(uid, day, part) }
                left -= part
                update(uid) { it.timed(day, -part) }
            }
            update(uid) { if ((it.seconds[day] ?: 0) <= 0) it.copy(seconds = it.seconds - day) else it }
        }
        for (id in now.marksToAdd) {
            val b = now.bookmarks.firstOrNull { it.uid == id } ?: continue
            unlessGone { server.mark(uid, b) }
            update(uid) { it.copy(marksToAdd = it.marksToAdd - id) }
        }
        for (id in now.marksToRemove) {
            unlessGone { server.unmark(uid, id) }
            update(uid) { it.copy(marksToRemove = it.marksToRemove - id) }
        }
        val place = now.place
        if (now.placeUnsent && place != null) {
            unlessGone { server.position(uid, place) }
            update(uid) { if (it.place == place) it.copy(placeUnsent = false) else it }
        }
    }
}
