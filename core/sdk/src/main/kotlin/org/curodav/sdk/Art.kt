package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

@Serializable
data class PictureVersion(val uid: String, val width: Int = 1, val height: Int = 1, val filesize: Long = 0, val label: String = "", val version: String = "")

@Serializable
data class Picture(
    val uid: String, val title: String = "", val description: String = "", val source_url: String = "", val width: Int = 1, val height: Int = 1,
    val color: String = "", val added_at: String = "", val version: String = "", val tags: List<String> = emptyList(), val filesize: Long = 0,
    /** The file this picture shows, when it has several. */
    val shown: String = "", val versions: List<PictureVersion> = emptyList(),
)

/** A board: filled by hand, a saved search of keywords, or made automatically. `sub_tags` are its tabs. */
@Serializable
data class Board(
    val uid: String, val name: String, val description: String = "", val automatic: Boolean = false, val by_hand: Boolean = false, val cover: String = "",
    val sub_tags: List<String> = emptyList(), val items: List<String> = emptyList(), val query: List<String> = emptyList(), val match_mode: String = "any",
)

/** Art's own keyword, once Pineart's tag. A sensitive one belongs to NSFW mode. */
@Serializable
data class Keyword(val name: String, val color: String = "", val category: String = "", val sensitive: Boolean = false, val link_url: String = "", val icon: String = "")

@Serializable
data class KeywordCategory(val name: String, val color: String = "", val icon: String = "", val links_enabled: Boolean = false)

/** Drops a graph edge between a `from` and a `to` keyword when the `to` one already connects to a `via` keyword. */
@Serializable
data class GraphRule(val uid: String, val name: String = "", val from_category: String, val to_category: String, val via_category: String)

@Serializable
data class ArtLink(val uid: String, val title: String = "", val url: String = "", val description: String = "", val group_name: String = "", val icon: String = "", val cover: String = "")

@Serializable
data class Binned(val uid: String, val title: String = "", val deleted_at: String = "", val version: String = "", val width: Int = 1, val height: Int = 1, val color: String = "")

@Serializable
data class ArtCollection(
    val items: List<Picture> = emptyList(), val boards: List<Board> = emptyList(), val keywords: List<Keyword> = emptyList(),
    val categories: List<KeywordCategory> = emptyList(), val rules: List<GraphRule> = emptyList(), val links: List<ArtLink> = emptyList(),
    val profile: Map<String, String> = emptyMap(), val trash: List<Binned> = emptyList(),
    /** When Pineart's synced data was last read. */
    val synced: String = "",
)

@Serializable
data class SavedPicture(val uid: String, val new: Boolean = false)

@Serializable
data class LookAlikes(val pairs: List<List<String>> = emptyList())

/** The whole collection; the app itself leaves out what NSFW mode hides. */
suspend fun CurodavClient.art(sensitive: Boolean = true): ArtCollection = check(http.get(url("media/art")) { authorize(this); parameter("sensitive", sensitive) }).body()

/** `size` 480 for walls, 1600 for the screen, 0 for the original. `version` keeps a changed file out of the cache. */
fun CurodavClient.artImageUrl(uid: String, version: String, size: Int) = url("media/art/items/$uid/image") + "?size=$size&v=$version"

fun CurodavClient.pictureUrl(picture: Picture, size: Int) = artImageUrl(picture.uid, picture.version, size)

/** The original bytes, for sharing and saving to the phone. */
suspend fun CurodavClient.artImage(uid: String): ByteArray = check(http.get(url("media/art/items/$uid/image")) { authorize(this) }).body()

/** Saving the same picture twice keeps one and adds the new keywords. */
suspend fun CurodavClient.savePicture(bytes: ByteArray, title: String, tags: String, board: String, source: String = ""): SavedPicture =
    check(http.submitFormWithBinaryData(url("media/art/items"), formData {
        append("title", title); append("tags", tags); append("board", board); append("source_url", source); picture(bytes)
    }) { authorize(this) }).body()

private fun io.ktor.client.request.forms.FormBuilder.picture(bytes: ByteArray) =
    append("file", bytes, Headers.build { append(HttpHeaders.ContentType, "image/*"); append(HttpHeaders.ContentDisposition, "filename=\"picture\"") })

/** A part of an address, such as a keyword's name. */
fun artPart(name: String) = name.encodeURLPathPart()

/** One change to Art: `path` is below media/art, with names already passed through [artPart]. The answer is the server's JSON. */
suspend fun CurodavClient.artChange(method: String, path: String, fields: JsonObject? = null): JsonObject {
    val text = check(http.request(url("media/art/$path")) {
        this.method = HttpMethod.parse(method)
        authorize(this)
        if (fields != null) { contentType(ContentType.Application.Json); setBody(fields.toString()) }
    }).bodyAsText()
    return if (text.isBlank()) JsonObject(emptyMap()) else Json.parseToJsonElement(text).jsonObject
}

/** Text, numbers, switches and lists as the server takes them. */
fun fields(vararg pairs: Pair<String, Any?>): JsonObject {
    fun json(value: Any?): JsonElement = when (value) {
        null -> JsonPrimitive("")
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is List<*> -> JsonArray(value.map(::json))
        else -> JsonPrimitive(value.toString())
    }
    return JsonObject(pairs.associate { it.first to json(it.second) })
}

suspend fun CurodavClient.addVersion(uid: String, bytes: ByteArray, label: String) {
    check(http.submitFormWithBinaryData(url("media/art/items/$uid/versions"), formData { append("label", label); picture(bytes) }) { authorize(this) })
}

suspend fun CurodavClient.setLinkCover(uid: String, bytes: ByteArray) {
    check(http.submitFormWithBinaryData(url("media/art/links/$uid/cover"), formData { picture(bytes) }) { authorize(this); method = HttpMethod.Put })
}

suspend fun CurodavClient.lookAlikes(): List<List<String>> = check(http.get(url("media/art/near-duplicates")) { authorize(this) }).body<LookAlikes>().pairs
