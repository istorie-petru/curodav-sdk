package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class BookFile(val edition: String, val format: String)

/** One library entry of any kind, as `/api/v1/media/items` sends it. */
@Serializable
data class MediaItem(
    val uid: String,
    val type: String,
    val title: String,
    val kind_name: String = "",
    val verb: String = "read",
    val unit: String = "none",
    val progress: Int = 0,
    val progress_total: Int = 0,
    val score: Double? = null,
    val added_at: String = "",
    val tags: List<String> = emptyList(),
    val authors: List<String> = emptyList(),
    val year: String = "",
    val series: String = "",
    val volume: String = "",
    val status: String = "",
    val cover: String = "",
    val updated_at: String = "",
    val files: List<BookFile> = emptyList(),
    val read_fraction: Double? = null,
    val read_at: String? = null,
)

@Serializable
data class MediaCatalogue(val items: List<MediaItem> = emptyList())

@Serializable
data class ReadingPlace(val cfi: String = "", val fraction: Double = 0.0, val updated_at: String = "")

/** A highlight shared with the web reader: `cfi` places it in an EPUB; in a PDF `section` is the page and `quote` finds it. */
@Serializable
data class Highlight(val uid: String, val section: Int = 0, val cfi: String = "", val quote: String = "", val note: String = "", val color: String = "yellow")

@Serializable
data class Bookmark(val uid: String, val section: Int = 0, val cfi: String = "", val label: String = "", val fraction: Double = 0.0)

@Serializable
data class Reading(val position: ReadingPlace? = null, val highlights: List<Highlight> = emptyList(), val bookmarks: List<Bookmark> = emptyList())

@Serializable
data class PositionResult(val saved: Boolean = false, val position: ReadingPlace = ReadingPlace())

suspend fun CurodavClient.mediaItems(): List<MediaItem> = check(http.get(url("media/items")) { authorize(this) }).body<MediaCatalogue>().items

suspend fun CurodavClient.reading(uid: String): Reading = check(http.get(url("media/items/$uid/reading")) { authorize(this) }).body()

/** Streams one book file into `target`; the file appears only when it arrived whole. */
suspend fun CurodavClient.downloadBook(uid: String, file: BookFile, target: File) {
    http.prepareGet(url("media/items/$uid/file")) { authorize(this); parameter("edition", file.edition); parameter("format", file.format) }.execute { response ->
        check(response)
        withContext(Dispatchers.IO) {
            target.parentFile?.mkdirs()
            val part = File(target.path + ".part")
            response.bodyAsChannel().toInputStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            if (!part.renameTo(target)) throw java.io.IOException("Could not keep the book file")
        }
    }
}

/** `at` is when the place was read (ISO, UTC); the server keeps a newer one it already has. */
suspend fun CurodavClient.savePosition(uid: String, cfi: String, fraction: Double, at: String): PositionResult =
    check(http.put(url("media/items/$uid/position")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(buildJsonObject { put("cfi", cfi); put("fraction", fraction); put("at", at) }.toString())
    }).body()

/** Sending the same highlight twice makes one. */
suspend fun CurodavClient.addHighlight(uid: String, h: Highlight) {
    check(http.post(url("media/items/$uid/highlights")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(buildJsonObject { put("uid", h.uid); put("section", h.section); put("cfi", h.cfi); put("quote", h.quote); put("note", h.note); put("color", h.color) }.toString())
    })
}

suspend fun CurodavClient.removeHighlight(uid: String, highlight: String) {
    check(http.delete(url("media/items/$uid/highlights/$highlight")) { authorize(this) })
}

/** Sending the same bookmark twice makes one. */
suspend fun CurodavClient.addBookmark(uid: String, b: Bookmark) {
    check(http.post(url("media/items/$uid/bookmarks")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(buildJsonObject { put("uid", b.uid); put("section", b.section); put("cfi", b.cfi); put("label", b.label); put("fraction", b.fraction) }.toString())
    })
}

suspend fun CurodavClient.removeBookmark(uid: String, bookmark: String) {
    check(http.delete(url("media/items/$uid/bookmarks/$bookmark")) { authorize(this) })
}

/** An entry's reference and footnote in the user's citation style; the templates hold `{page}` and `{locator}`. */
@Serializable
data class Citation(
    val style: String = "", val reference: String = "", val reference_html: String = "", val footnote: String = "", val footnote_html: String = "",
    val page_template: String = "", val page_template_html: String = "", val chapter_template: String = "", val chapter_template_html: String = "",
    val chapter_prefix: String = "chap.",
)

@Serializable
data class DaySeconds(val day: String = "", val seconds: Int = 0)

@Serializable
data class TopBook(val uid: String = "", val title: String = "", val seconds: Int = 0)

@Serializable
data class Finished(val total: Int = 0)

@Serializable
data class Streak(val current: Int = 0, val longest: Int = 0)

@Serializable
data class ReadingStats(
    val seconds: Int = 0, val days_read: Int = 0, val books_read: Int = 0, val started: Int = 0, val finished: Finished = Finished(),
    val top_books: List<TopBook> = emptyList(), val streak: Streak = Streak(),
)

suspend fun CurodavClient.citation(uid: String, edition: String = ""): Citation =
    check(http.get(url("media/items/$uid/citation")) { authorize(this); parameter("edition", edition) }).body()

suspend fun CurodavClient.readingStats(range: String): ReadingStats =
    check(http.get(url("media/stats")) { authorize(this); parameter("range", range) }).body()

/** Where a cover is read from; the request needs [authorization]. */
fun CurodavClient.coverUrl(uid: String, version: String, size: Int = 400): String =
    url("media/items/$uid/cover") + "?size=$size&v=" + java.net.URLEncoder.encode(version, "UTF-8")

suspend fun CurodavClient.setStatus(uid: String, status: String) {
    check(http.patch(url("media/items/$uid/tracking")) { authorize(this); contentType(ContentType.Application.Json); setBody(buildJsonObject { put("status", status) }.toString()) })
}

suspend fun CurodavClient.addReadingTime(uid: String, day: String, seconds: Int) {
    check(http.post(url("media/items/$uid/time")) { authorize(this); contentType(ContentType.Application.Json); setBody(buildJsonObject { put("day", day); put("seconds", seconds) }.toString()) })
}

@Serializable
data class RatingScale(val key: String = "", val label: String = "", val top: Double = 5.0, val step: Double = 1.0)

@Serializable
data class Criterion(val name: String, val value: Double? = null)

/** An entry's rating in the user's own scale: `rating` is the one set by hand, `overall` what the criteria make of it. */
@Serializable
data class Rating(val scale: RatingScale = RatingScale(), val rating: Double? = null, val overall: Double? = null, val criteria: List<Criterion> = emptyList())

/** A place a word can be looked up; `%s` in the address takes the word. */
@Serializable
data class Lookup(val name: String, val url: String) {
    fun address(word: String) = url.replace("%s", java.net.URLEncoder.encode(word.trim(), "UTF-8").replace("+", "%20"))
}

@Serializable
data class Lookups(val items: List<Lookup> = emptyList())

suspend fun CurodavClient.rating(uid: String): Rating = check(http.get(url("media/items/$uid/rating")) { authorize(this) }).body()

/** Sets the rating and the criteria named; 0 clears one. */
suspend fun CurodavClient.setRating(uid: String, rating: Double?, criteria: Map<String, Double>) {
    check(http.patch(url("media/items/$uid/tracking")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(buildJsonObject {
            if (rating != null) put("rating", rating)
            if (criteria.isNotEmpty()) put("criteria", kotlinx.serialization.json.JsonObject(criteria.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) }))
        }.toString())
    })
}

suspend fun CurodavClient.lookups(): List<Lookup> = check(http.get(url("media/lookups")) { authorize(this) }).body<Lookups>().items

@Serializable
data class Meaning(val pos: String = "", val defs: List<String> = emptyList())

@Serializable
data class Definition(val title: String = "", val source: String = "", val url: String = "", val entries: List<Meaning> = emptyList(), val summary: String = "")

/** The web reader's dictionary for selected words; a server older than 5.2.3 answers 404. */
suspend fun CurodavClient.define(words: String, lang: String): Definition =
    check(http.get(url("media/define")) { authorize(this); parameter("q", words); parameter("lang", lang) }).body()
