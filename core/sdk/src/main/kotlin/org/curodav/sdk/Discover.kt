/** Finding something new to add to the library: browse lists, search and adding, over `/api/v1/media`. */
package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

@Serializable
data class Person(val family: String = "", val given: String = "") {
    val name get() = listOf(given, family).filter { it.isNotBlank() }.joinToString(" ")
}

/** A result from a lookup source. `in_library` is the uid of the entry already held, if any. */
@Serializable
data class Found(
    val provider: String = "", val id: String = "", val type: String = "", val title: String = "", val authors: List<Person> = emptyList(),
    val year: String = "", val publisher: String = "", val isbn: String = "", val url: String = "", val total: Int = 0, val summary: String = "",
    val cover_url: String = "", val genres: List<String> = emptyList(), val in_library: String = "",
)

@Serializable
data class FoundList(val key: String, val title: String, val items: List<Found> = emptyList())

@Serializable
data class Browse(val sections: List<FoundList> = emptyList(), val note: String = "", val genres: List<String> = emptyList())

@Serializable
data class FoundResults(val items: List<Found> = emptyList(), val note: String = "")

@Serializable
private data class Added(val uid: String)

suspend fun CurodavClient.browse(kind: String, genre: String = "", year: Int = 0): Browse = check(http.get(url("media/browse")) {
    authorize(this); parameter("kind", kind); parameter("genre", genre); parameter("year", year)
}).body()

suspend fun CurodavClient.findNew(kind: String, words: String): FoundResults =
    check(http.get(url("media/search")) { authorize(this); parameter("kind", kind); parameter("q", words) }).body()

/** A result's picture, fetched through the server. */
fun CurodavClient.foundCoverUrl(item: Found) = url("media/browse/cover") + "?u=" + java.net.URLEncoder.encode(item.cover_url, "UTF-8")

/** Adds a result to the library with its status and rating (one to five stars); answers the new entry's uid. */
suspend fun CurodavClient.addFound(item: Found, status: String, stars: Int): String {
    val fields = Json.encodeToJsonElement(Found.serializer(), item).jsonObject.filterKeys { it != "in_library" } +
        mapOf("status" to JsonPrimitive(status)) + if (stars > 0) mapOf("stars" to JsonPrimitive(stars)) else emptyMap()
    return check(http.post(url("media/items")) { authorize(this); contentType(ContentType.Application.Json); setBody(JsonObject(fields).toString()) }).body<Added>().uid
}
