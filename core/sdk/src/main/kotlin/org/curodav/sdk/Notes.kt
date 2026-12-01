package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Serializable
data class NoteMeta(
    val uid: String, val title: String = "", val note_type: String = "", val template: Boolean = false, val journal_week: String = "",
    val pinned: Boolean = false, val tags: List<String> = emptyList(), val space: String = "", val created_at: String = "", val updated_at: String = "",
)

@Serializable
data class SpaceInfo(val name: String, val tags: List<String> = emptyList(), val color: String? = null)

@Serializable
data class NotebookIndex(
    val notes: List<NoteMeta> = emptyList(), val spaces: List<SpaceInfo> = emptyList(), val tag_colors: Map<String, String?> = emptyMap(),
    val note_types: List<String> = emptyList(), val journal_template: String = "", val citation_style: String = "",
)

/** A note's text as the server stores it. */
@Serializable
data class NoteBody(
    val uid: String, val revision: String = "", val blocks: JsonArray = JsonArray(emptyList()), val properties: Map<String, String> = emptyMap(),
    val sources: List<String> = emptyList(), val merged_into: String? = null,
)

@Serializable
data class NoteBodies(val notes: List<NoteBody> = emptyList())

@Serializable
data class Author(val family: String = "", val given: String = "") {
    val name get() = listOf(given, family).filter { it.isNotBlank() }.joinToString(" ")
}

/** A source of the library. `fields` hold the text fields by their server names. */
@Serializable
data class Source(
    val uid: String, val type: String = "book", val title: String = "", val authors: List<Author> = emptyList(), val keywords: List<String> = emptyList(),
    val updated_at: String = "", val subtitle: String = "", val year: String = "", val container_title: String = "", val publisher: String = "",
    val place: String = "", val edition: String = "", val volume: String = "", val issue: String = "", val pages: String = "", val doi: String = "",
    val isbn: String = "", val issn: String = "", val url: String = "", val accessed: String = "", val institution: String = "", val degree: String = "",
    val editors: String = "", val note: String = "", val summary: String = "",
)

@Serializable
data class EntrySection(val title: String = "", val text: String = "")

@Serializable
data class Entry(
    val uid: String, val name: String = "", val kind: String = "", val subject: String = "", val aliases: List<String> = emptyList(),
    val definition: String = "", val sections: List<EntrySection> = emptyList(), val updated_at: String = "",
)

@Serializable
data class NotebookLibrary(
    val style: String = "", val sources: List<Source> = emptyList(), val types: Map<String, String> = emptyMap(), val entries: List<Entry> = emptyList(),
    val entry_kinds: List<String> = emptyList(), val entry_subjects: List<String> = emptyList(),
)

/** A source the server says already exists. */
class DuplicateSource(val existing: String) : Exception("A source like this is already in the library")

private val lenient = Json { ignoreUnknownKeys = true }

private fun io.ktor.client.request.HttpRequestBuilder.body(value: JsonObject) { contentType(ContentType.Application.Json); setBody(value.toString()) }

suspend fun CurodavClient.notebookIndex(): NotebookIndex = check(http.get(url("notebook/index")) { authorize(this) }).body()

suspend fun CurodavClient.noteBodies(uids: List<String>): List<NoteBody> =
    check(http.post(url("notebook/bodies")) { authorize(this); body(buildJsonObject { put("uids", buildJsonArray { uids.forEach { add(it) } }) }) }).body<NoteBodies>().notes

/** The names Curodav Markdown writes (note titles, entries, contacts, tasks, events, citation handles), each by id, as the server sends them. */
suspend fun CurodavClient.notebookNames(): String = check(http.get(url("notebook/names")) { authorize(this) }).bodyAsText()

suspend fun CurodavClient.notebookLibrary(): NotebookLibrary = check(http.get(url("notebook/library")) { authorize(this) }).body()

/** Creates or changes a note; `changes` hold only what is new. Safe to send twice. */
suspend fun CurodavClient.saveNote(uid: String, changes: JsonObject): NoteBody = check(http.put(url("notebook/notes/$uid")) { authorize(this); body(changes) }).body()

suspend fun CurodavClient.setNoteSources(uid: String, sources: List<String>) {
    check(http.put(url("notebook/notes/$uid/sources")) { authorize(this); body(buildJsonObject { put("sources", buildJsonArray { sources.forEach { add(it) } }) }) })
}

suspend fun CurodavClient.saveSource(uid: String, fields: JsonObject, allowDuplicate: Boolean) {
    val response = http.put(url("notebook/sources/$uid")) { authorize(this); body(buildJsonObject { put("fields", fields); put("allow_duplicate", allowDuplicate) }) }
    if (response.status.value == 409) {
        val twin = runCatching { lenient.parseToJsonElement(response.bodyAsText()).jsonObject["detail"]!!.jsonObject["message"]!!.jsonPrimitive.content }.getOrDefault("")
        throw DuplicateSource(twin)
    }
    check(response)
}

suspend fun CurodavClient.saveEntry(uid: String, changes: JsonObject) { check(http.put(url("notebook/entries/$uid")) { authorize(this); body(changes) }) }

suspend fun CurodavClient.sourceCitation(uid: String): Citation = check(http.get(url("notebook/sources/$uid/citation")) { authorize(this) }).body()

@Serializable
data class UploadedImage(val id: String, val url: String)

suspend fun CurodavClient.uploadNoteImage(bytes: ByteArray): UploadedImage =
    check(http.post(url("notebook/images")) { authorize(this); contentType(ContentType.Application.OctetStream); setBody(bytes) }).body()

/** `src` is the path a note refers to a picture by, such as `/notebook/images/<id>`. */
suspend fun CurodavClient.noteImage(id: String): Pair<ByteArray, String> {
    val response = check(http.get(url("notebook/images/$id")) { authorize(this) })
    return response.body<ByteArray>() to (response.headers["Content-Type"] ?: "image/jpeg")
}
