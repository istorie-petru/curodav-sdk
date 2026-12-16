package org.curodav.sdk

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.jvm.javaio.copyTo
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Server address plus the Bearer token (`cdv_...`) issued in Settings > Connections. */
data class Connection(val baseUrl: String, val token: String)

/** The connection in a pairing link, `curodav://pair?url=...&token=...` as Settings > Connections writes it, or null. */
fun pairingConnection(link: String): Connection? {
    val text = link.trim()
    if (!text.startsWith("curodav://pair?")) return null
    val values = text.substringAfter('?').split('&').mapNotNull { part ->
        val value = runCatching { java.net.URLDecoder.decode(part.substringAfter('=', ""), "UTF-8") }.getOrNull() ?: return@mapNotNull null
        part.substringBefore('=') to value
    }.toMap()
    val url = values["url"].orEmpty()
    val token = values["token"].orEmpty()
    return if ((url.startsWith("https://") || url.startsWith("http://")) && token.startsWith("cdv_")) Connection(url, token) else null
}

class ApiException(val status: Int, message: String) : Exception(message)

/** Entry point of the Curodav SDK. Apps talk to the server only through this class. */
class CurodavClient(private val connection: Connection, engine: io.ktor.client.engine.HttpClientEngine = OkHttp.create()) {
    internal val http = HttpClient(engine) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }

    internal fun url(path: String): String {
        addressProblem(connection.baseUrl)?.let { throw AddressRefused(it) }
        return connection.baseUrl.trimEnd('/') + "/api/v1/" + path.trimStart('/')
    }

    internal suspend fun check(response: HttpResponse): HttpResponse {
        if (!response.status.isSuccess()) throw ApiException(response.status.value, response.bodyAsText())
        return response
    }

    /** Raw JSON of GET /api/v1/<path>. */
    suspend fun get(path: String): String = check(http.get(url(path)) { auth() }).bodyAsText()

    /** The header a request for this server's pictures and streams must carry. */
    val authorization get() = "Bearer ${connection.token}"

    internal fun authorize(request: io.ktor.client.request.HttpRequestBuilder) { request.header(HttpHeaders.Authorization, "Bearer ${connection.token}") }

    private fun io.ktor.client.request.HttpRequestBuilder.auth() = authorize(this)

    suspend fun listFiles(path: String = ""): FolderListing =
        check(http.get(url("files")) { auth(); parameter("path", path) }).body()

    suspend fun searchFiles(query: String): List<FileItem> =
        check(http.get(url("files/search")) { auth(); parameter("q", query) }).body<FolderListing>().items

    suspend fun recent(limit: Int = 50): List<FileItem> =
        check(http.get(url("files/recent")) { auth(); parameter("limit", limit) }).body<FolderListing>().items

    /** A small JPEG or PNG of a picture, at most `size` pixels on the longer side. */
    suspend fun thumbnail(path: String, size: Int = 256): ByteArray =
        check(http.get(url("files/thumbnail")) { auth(); parameter("path", path); parameter("size", size) }).body()

    suspend fun readText(path: String): String =
        check(http.get(url("files/content")) { auth(); parameter("path", path) }).bodyAsText()

    suspend fun saveText(path: String, text: String) {
        check(http.put(url("files/content")) {
            auth(); parameter("path", path)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("text", text) }.toString())
        })
    }

    private suspend fun postJson(path: String, body: kotlinx.serialization.json.JsonObject): FileItem =
        check(http.post(url(path)) { auth(); contentType(ContentType.Application.Json); setBody(body.toString()) }).body()

    suspend fun newFolder(parent: String, name: String): FileItem =
        postJson("files/folder", buildJsonObject { put("path", parent); put("name", name) })

    suspend fun rename(path: String, name: String): FileItem =
        postJson("files/rename", buildJsonObject { put("path", path); put("name", name) })

    suspend fun move(path: String, to: String): FileItem =
        postJson("files/move", buildJsonObject { put("path", path); put("to", to) })

    /** Moves to the server trash; the returned id restores it. */
    suspend fun delete(path: String): DeleteResult =
        check(http.delete(url("files")) { auth(); parameter("path", path) }).body()

    suspend fun trash(): List<TrashItem> = check(http.get(url("files/trash")) { auth() }).body<TrashListing>().items

    suspend fun restore(trashId: String): FileItem = postJson("files/trash/restore", buildJsonObject { put("id", trashId) })

    suspend fun purge(trashId: String) {
        check(http.delete(url("files/trash")) { auth(); parameter("id", trashId) })
    }

    /** Uploads one file; returns false when it was skipped because the name was taken and `conflict` is Skip. */
    suspend fun upload(folder: String, name: String, bytes: ByteArray, mime: String = "application/octet-stream", conflict: Conflict = Conflict.KeepBoth): Boolean {
        val text = check(http.submitFormWithBinaryData(url("files/upload"), formData {
            append("path", folder)
            append("conflict", conflict.wire)
            append("file", bytes, Headers.build {
                append(HttpHeaders.ContentType, mime)
                append(HttpHeaders.ContentDisposition, "filename=\"$name\"")
            })
        }) { auth() }).bodyAsText()
        return !text.contains("\"skipped\"")
    }

    /** The file's bytes, for images and small files; anything else goes through [download]. */
    suspend fun readBytes(path: String): ByteArray =
        check(http.get(url("files/content")) { auth(); parameter("path", path) }).body()

    /** Streams the file to [target] in pieces, so a large file never sits in memory; a broken transfer leaves no file. */
    suspend fun download(path: String, target: java.io.File) {
        val part = java.io.File(target.path + ".part")
        try {
            http.prepareGet(url("files/content")) { auth(); parameter("path", path) }.execute { response ->
                check(response)
                part.outputStream().use { out -> response.bodyAsChannel().copyTo(out) }
            }
            if (!part.renameTo(target)) { target.delete(); part.renameTo(target) }
        } finally { part.delete() }
    }

    fun close() = http.close()
}
