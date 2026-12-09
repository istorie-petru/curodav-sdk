package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.prepareGet
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.utils.io.jvm.javaio.copyTo
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/*
 * Curodav Captures (`/api/v1/captures`): the pictures and videos you take. Reading needs read:images, changing write:images.
 * The server keeps the files; the phone keeps only smaller copies in its picture cache.
 */

/** One picture or video. `taken_day` is YYYY-MM-DD; `duration` is seconds (0 for a picture). */
@Serializable
data class Capture(
    val uid: String, val kind: String = "photo", val mime: String = "", val width: Int = 0, val height: Int = 0, val duration: Double = 0.0,
    val taken_at: String = "", val taken_day: String = "", val camera: String = "", val place: String = "", val favourite: Boolean = false,
    val archived: Boolean = false, val filesize: Long = 0, val name: String = "", val raw: Boolean = false,
) {
    val video get() = kind == "video"
}

/** A page of the timeline; `next` continues it, empty at the end. `count` comes with the first page of a search. */
@Serializable
data class CapturePage(val items: List<Capture> = emptyList(), val next: String = "", val count: Int? = null)

/** An album the item is in, as the item's own information lists it. */
@Serializable
data class AlbumRef(val uid: String, val name: String = "")

/** One item with what the timeline leaves out: the albums it is in. */
@Serializable
data class CaptureInfo(
    val uid: String, val kind: String = "photo", val mime: String = "", val width: Int = 0, val height: Int = 0, val duration: Double = 0.0,
    val taken_at: String = "", val taken_day: String = "", val camera: String = "", val place: String = "", val favourite: Boolean = false,
    val archived: Boolean = false, val filesize: Long = 0, val name: String = "", val albums: List<AlbumRef> = emptyList(), val raw: Boolean = false,
)

/** An album: `manual` lists its items, `auto` gathers what its rules match. */
@Serializable
data class CaptureAlbum(
    val uid: String, val name: String = "", val description: String = "", val kind: String = "manual", val count: Int = 0, val cover: String = "",
    val sort: String = "newest", val pinned: Boolean = false, val rules: JsonObject = JsonObject(emptyMap()), val excluded: Int = 0,
) {
    val auto get() = kind == "auto"
}

@Serializable
private data class AlbumList(val albums: List<CaptureAlbum> = emptyList())

@Serializable
data class CapturePlace(val place: String, val count: Int = 0, val latest: String = "")

@Serializable
private data class PlaceList(val places: List<CapturePlace> = emptyList())

@Serializable
data class CaptureMonth(val month: String, val count: Int = 0)

@Serializable
private data class MonthList(val months: List<CaptureMonth> = emptyList())

/** One search suggestion: what it shows and the filter it becomes (`{"place": "Rome"}`). */
@Serializable
data class CaptureSuggestion(val label: String = "", val filter: Map<String, String> = emptyMap(), val count: Int? = null)

@Serializable
data class CaptureSuggestionGroup(val kind: String = "", val title: String = "", val entries: List<CaptureSuggestion> = emptyList())

@Serializable
private data class SuggestList(val groups: List<CaptureSuggestionGroup> = emptyList())

@Serializable
data class CaptureFolder(val path: String, val name: String = "", val count: Int = 0, val cover: String = "")

@Serializable
data class CaptureCrumb(val path: String, val name: String = "")

/** A real folder of the Photos folder: its breadcrumb, its subfolders and how many items it holds itself. */
@Serializable
data class CaptureFolderListing(val path: String = "", val crumbs: List<CaptureCrumb> = emptyList(), val folders: List<CaptureFolder> = emptyList(), val count: Int = 0)

/** A started upload: `received` bytes are already there. `duplicate` is the uid of the same file when it is already kept. */
@Serializable
data class CaptureUpload(val id: String = "", val received: Long = 0, val duplicate: String = "")

@Serializable
data class CaptureFinished(val uid: String, val new: Boolean = false)

@Serializable
private data class KnownList(val known: Map<String, String> = emptyMap())

/** The server's place in an upload did not match the chunk sent: carry on from [received]. */
class UploadOffset(val received: Long) : Exception("The server holds $received bytes")

private val captureJson = Json { ignoreUnknownKeys = true }

private fun CurodavClient.captures(path: String = "") = url("captures" + if (path.isEmpty()) "" else "/$path")

/**
 * A page of the timeline, newest first. [filters] are the search's (q, kind, place, camera, album, folder, name, favourites, shape,
 * from, to); [state] is "" for the timeline, "archive" or "bin".
 */
suspend fun CurodavClient.captureTimeline(cursor: String = "", limit: Int = 120, filters: Map<String, String> = emptyMap(), state: String = "",
                                          inside: String? = null, until: String = ""): CapturePage =
    check(http.get(captures()) {
        authorize(this); parameter("cursor", cursor); parameter("limit", limit)
        // `until` (YYYY-MM-DD) reaches back to that day in one page of up to 5000, for the scrubber's jump.
        if (until.isNotEmpty()) parameter("until", until)
        filters.forEach { (k, v) -> if (v.isNotEmpty()) parameter(k, v) }
        if (state.isNotEmpty()) parameter("state", state)
        if (inside != null) parameter("inside", inside)
    }).body()

suspend fun CurodavClient.captureSuggest(q: String): List<CaptureSuggestionGroup> =
    check(http.get(captures("suggest")) { authorize(this); parameter("q", q) }).body<SuggestList>().groups

suspend fun CurodavClient.captureFolders(path: String = ""): CaptureFolderListing =
    check(http.get(captures("folders")) { authorize(this); parameter("path", path) }).body()

suspend fun CurodavClient.captureMonths(): List<CaptureMonth> = check(http.get(captures("months")) { authorize(this) }).body<MonthList>().months

suspend fun CurodavClient.capturePlaces(): List<CapturePlace> = check(http.get(captures("places")) { authorize(this) }).body<PlaceList>().places

suspend fun CurodavClient.captureAlbums(): List<CaptureAlbum> = check(http.get(captures("albums")) { authorize(this) }).body<AlbumList>().albums

suspend fun CurodavClient.captureInfo(uid: String): CaptureInfo = check(http.get(captures(uid)) { authorize(this) }).body()

private suspend fun CurodavClient.sendJson(method: String, path: String, body: JsonObject): String =
    check(when (method) {
        "PATCH" -> http.patch(captures(path)) { authorize(this); contentType(ContentType.Application.Json); setBody(body.toString()) }
        else -> http.post(captures(path)) { authorize(this); contentType(ContentType.Application.Json); setBody(body.toString()) }
    }).bodyAsText()

/** A manual album, or an empty auto album whose rules are set on the web. */
suspend fun CurodavClient.newCaptureAlbum(name: String, auto: Boolean = false): CaptureAlbum =
    captureJson.decodeFromString(CaptureAlbum.serializer(), sendJson("POST", "albums", fields("name" to name, "kind" to if (auto) "auto" else "manual")))

suspend fun CurodavClient.renameCaptureAlbum(uid: String, name: String) { sendJson("PATCH", "albums/$uid", fields("name" to name)) }

suspend fun CurodavClient.setCaptureAlbumCover(uid: String, item: String) { sendJson("PATCH", "albums/$uid", fields("cover" to item)) }

/** The album goes; its pictures stay. */
suspend fun CurodavClient.deleteCaptureAlbum(uid: String) { check(http.delete(captures("albums/$uid")) { authorize(this) }) }

suspend fun CurodavClient.changeCaptureAlbum(uid: String, add: List<String> = emptyList(), remove: List<String> = emptyList()) {
    sendJson("POST", "albums/$uid/items", fields("add" to add, "remove" to remove))
}

/**
 * Marks a selection: favourite or not, archived or not, into the bin or back out of it. Only what is given changes.
 * The answer is how many items changed.
 */
suspend fun CurodavClient.changeCaptures(uids: List<String>, favourite: Boolean? = null, archived: Boolean? = null, bin: Boolean = false, restore: Boolean = false): Int {
    val pairs = buildList<Pair<String, Any?>> {
        add("uids" to uids)
        favourite?.let { add("favourite" to it) }
        archived?.let { add("archived" to it) }
        if (bin) add("bin" to true)
        if (restore) add("restore" to true)
    }
    val text = sendJson("POST", "items", fields(*pairs.toTypedArray()))
    return runCatching { Json.parseToJsonElement(text).jsonObject["changed"]!!.jsonPrimitive.int }.getOrDefault(uids.size)
}

/** Which of these SHA-256 hashes the server already keeps: hash to uid. At most 5000 at once. */
suspend fun CurodavClient.knownCaptures(hashes: List<String>): Map<String, String> =
    check(http.post(captures("known")) { authorize(this); contentType(ContentType.Application.Json); setBody(fields("hashes" to hashes).toString()) }).body<KnownList>().known

/** Starts an upload, or finds the one already started for the same file, so an interrupted one carries on. */
suspend fun CurodavClient.startCaptureUpload(name: String, size: Long, sha256: String): CaptureUpload =
    check(http.post(captures("uploads")) {
        authorize(this); contentType(ContentType.Application.Json); setBody(fields("name" to name, "size" to size, "sha256" to sha256).toString())
    }).body()

/** Sends one chunk at [offset]; the answer is how many bytes the server now holds. A mismatch throws [UploadOffset]. */
suspend fun CurodavClient.sendCaptureChunk(id: String, offset: Long, bytes: ByteArray): Long {
    val response = http.put(captures("uploads/$id")) { authorize(this); parameter("offset", offset); contentType(ContentType.Application.OctetStream); setBody(bytes) }
    if (response.status.value == 409) {
        val held = runCatching { Json.parseToJsonElement(response.bodyAsText()).jsonObject["received"]!!.jsonPrimitive.longOrNull }.getOrNull()
        if (held != null) throw UploadOffset(held)
    }
    val text = check(response).bodyAsText()
    return Json.parseToJsonElement(text).jsonObject["received"]!!.jsonPrimitive.longOrNull ?: (offset + bytes.size)
}

/**
 * Ends an upload. With [replaces], the file takes the place of that item's (an edit made on the phone): the server keeps its date,
 * place, albums and favourite and moves the old file to Photos/.edits, never deleting it. 404 or 422 mean it cannot; keep both instead.
 */
suspend fun CurodavClient.finishCaptureUpload(id: String, replaces: String = ""): CaptureFinished =
    check(http.post(captures("uploads/$id/finish")) {
        authorize(this)
        if (replaces.isNotEmpty()) { contentType(ContentType.Application.Json); setBody(fields("replaces" to replaces).toString()) }
    }).body()

/** A smaller copy as WebP (a video's poster frame), at the next step of 160, 480, 960, 1600 or 2400 at or above [width]. */
fun CurodavClient.captureImageUrl(uid: String, width: Int, version: String = "") = captures("$uid/rendition") + "?w=$width" + if (version.isNotEmpty()) "&v=$version" else ""

/** The file as stored; a video streams from here and can seek. */
fun CurodavClient.captureFileUrl(uid: String) = captures("$uid/file")

/** Streams the original to [target], for sharing or saving on the phone; a broken transfer leaves no file. */
suspend fun CurodavClient.downloadCapture(uid: String, target: java.io.File) {
    val part = java.io.File(target.path + ".part")
    try {
        http.prepareGet(captureFileUrl(uid)) { authorize(this) }.execute { response ->
            check(response)
            part.outputStream().use { out -> response.bodyAsChannel().copyTo(out) }
        }
        if (!part.renameTo(target)) { target.delete(); part.renameTo(target) }
    } finally { part.delete() }
}

/** Look-alike pictures taken the same day, for review; `waiting` pictures are not compared yet, so asking again finds more. */
@Serializable
data class SimilarGroup(val day: String = "", val items: List<Capture> = emptyList())

@Serializable
data class SimilarPictures(val groups: List<SimilarGroup> = emptyList(), val waiting: Int = 0)

suspend fun CurodavClient.similarCaptures(): SimilarPictures = check(http.get(captures("similar")) { authorize(this) }).body()

/** Keeps every one of these: a group made only of kept items is not offered again. Nothing is ever deleted here. */
suspend fun CurodavClient.keepSimilar(uids: List<String>) { sendJson("POST", "similar/keep", fields("uids" to uids)) }

/**
 * Moves items to another day (each keeps its own time unless [time] "HH:MM" is given). The answer is each item's date before,
 * uid to taken_at, which [restoreCaptureDates] puts back (Undo).
 */
suspend fun CurodavClient.redateCaptures(uids: List<String>, day: String, time: String = ""): Map<String, String> =
    before(sendJson("POST", "items/date", fields(*buildList<Pair<String, Any?>> { add("uids" to uids); add("day" to day); if (time.isNotEmpty()) add("time" to time) }.toTypedArray())))

/** Moves the dates by [minutes], earlier when negative: a camera whose clock was wrong. Answers the dates before. */
suspend fun CurodavClient.shiftCaptureDates(uids: List<String>, minutes: Int): Map<String, String> =
    before(sendJson("POST", "items/date", fields("uids" to uids, "shift_minutes" to minutes)))

suspend fun CurodavClient.restoreCaptureDates(exact: Map<String, String>) {
    sendJson("POST", "items/date", buildJsonObject { put("exact", buildJsonObject { exact.forEach { (k, v) -> put(k, v) } }) })
}

private fun before(text: String): Map<String, String> = runCatching {
    Json.parseToJsonElement(text).jsonObject["before"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
}.getOrDefault(emptyMap())

/** Pins an album to the top of Albums (and the web sidebar), or unpins it. */
suspend fun CurodavClient.pinCaptureAlbum(uid: String, pinned: Boolean) { sendJson("POST", "albums/$uid/pin", fields("pinned" to pinned)) }

/** Puts back every item taken out of an auto album; answers how many. */
suspend fun CurodavClient.restoreCaptureAlbum(uid: String): Int =
    runCatching { Json.parseToJsonElement(sendJson("POST", "albums/$uid/restore", JsonObject(emptyMap()))).jsonObject["restored"]!!.jsonPrimitive.int }.getOrDefault(0)

/** What an auto album's rules can pick from. */
@Serializable
data class AlbumChoices(val years: List<Int> = emptyList(), val places: List<String> = emptyList(), val countries: List<String> = emptyList(),
                        val cameras: List<String> = emptyList())

suspend fun CurodavClient.captureAlbumChoices(): AlbumChoices = captureJson.decodeFromString(AlbumChoices.serializer(),
    check(http.get(captures("albums/choices")) { authorize(this) }).bodyAsText())

/** How many items [rules] match, for the live count while an auto album is being set up. */
suspend fun CurodavClient.previewCaptureAlbum(rules: Map<String, String>): Int =
    runCatching { Json.parseToJsonElement(sendJson("POST", "albums/preview", buildJsonObject { put("rules", rulesJson(rules)) })).jsonObject["count"]!!.jsonPrimitive.int }
        .getOrDefault(0)

/** An album's name, order and (for an auto album) rules; only what is given changes. */
suspend fun CurodavClient.saveCaptureAlbum(uid: String, name: String? = null, sort: String? = null, rules: Map<String, String>? = null): CaptureAlbum =
    captureJson.decodeFromString(CaptureAlbum.serializer(), sendJson("PATCH", "albums/$uid", buildJsonObject {
        name?.let { put("name", it) }; sort?.let { put("sort", it) }; rules?.let { put("rules", rulesJson(it)) }
    }))

/** Rules as the phone keeps them (text values) to the server's JSON: numbers and `favourite` as their own types. */
private fun rulesJson(rules: Map<String, String>) = buildJsonObject {
    rules.filterValues { it.isNotEmpty() }.forEach { (k, v) ->
        when {
            k == "favourite" -> put(k, v == "true")
            k in setOf("year", "month", "duration_min", "duration_max") && v.toIntOrNull() != null -> put(k, v.toInt())
            else -> put(k, v)
        }
    }
}
