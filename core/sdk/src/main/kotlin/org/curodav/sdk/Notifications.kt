package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One stored notification: `kind` is "reminder" or "problem"; `url` is a page of the web app. */
@Serializable
data class BellItem(val id: Long, val kind: String = "", val title: String = "", val body: String = "", val url: String = "",
                    val created_at: String = "", val read_at: String? = null)

/** One run of a background job on the server; `state` is running, done or failed, `total` 0 when its size is unknown. */
@Serializable
data class BellProcess(val id: Long, val kind: String = "", val title: String = "", val state: String = "running", val done: Long = 0,
                       val total: Long = 0, val note: String = "", val message: String = "", val started_at: String = "",
                       val finished_at: String? = null)

@Serializable
data class BellSummary(val unread: Int = 0, val running: Int = 0)

/** What the bell shows, the same as the web's: any paired app may read it. */
@Serializable
data class Bell(val summary: BellSummary = BellSummary(), val items: List<BellItem> = emptyList(), val processes: List<BellProcess> = emptyList())

suspend fun CurodavClient.bell(): Bell = check(http.get(url("notifications")) { authorize(this) }).body()

/** All read, or the one with `id`. */
suspend fun CurodavClient.bellRead(id: Long? = null) {
    check(http.post(url("notifications/read")) {
        authorize(this); contentType(ContentType.Application.Json); setBody(buildJsonObject { if (id != null) put("id", id) }.toString())
    })
}

suspend fun CurodavClient.bellClearRead() { check(http.post(url("notifications/clear")) { authorize(this) }) }

suspend fun CurodavClient.bellClearFinished() { check(http.post(url("notifications/processes/clear")) { authorize(this) }) }
