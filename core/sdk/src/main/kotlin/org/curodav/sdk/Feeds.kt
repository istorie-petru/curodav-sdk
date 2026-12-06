package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A followed site. Sources are made and edited on the web; the app only reads them. `importance` is high, medium or low. */
@Serializable
data class FeedSource(
    val uid: String, val url: String = "", val site_url: String = "", val title: String = "", val keyword: String = "", val importance: String = "medium",
    val keep_limit: Int = 200, val last_fetch: String = "", val failures: Int = 0, val last_error: String = "", val unread: Int = 0,
)

/** An article: only its title and first lines are kept by the server; `link` opens the whole page. */
@Serializable
data class FeedItem(
    val uid: String, val source: String = "", val source_title: String = "", val keyword: String = "", val importance: String = "medium", val title: String = "",
    val link: String = "", val author: String = "", val published: String = "", val summary: String = "", val read: Boolean = false, val starred: Boolean = false,
)

@Serializable
data class SavedLink(val uid: String, val url: String = "", val title: String = "", val keywords: List<String> = emptyList(), val note: String = "", val summary: String = "",
                     val created_at: String = "", val updated_at: String = "")

@Serializable private data class SourceList(val items: List<FeedSource> = emptyList())
@Serializable private data class ItemPage(val items: List<FeedItem> = emptyList(), val next: String = "")
@Serializable private data class LinkList(val items: List<SavedLink> = emptyList())

suspend fun CurodavClient.feedSources(): List<FeedSource> = check(http.get(url("feeds")) { authorize(this) }).body<SourceList>().items

/** The newest articles, `pages` of 100, each page continuing after the last. */
suspend fun CurodavClient.feedItems(pages: Int = 5): List<FeedItem> {
    val all = mutableListOf<FeedItem>()
    var before = ""
    for (i in 0 until pages) {
        val page: ItemPage = check(http.get(url("feeds/items")) { authorize(this); parameter("limit", 100); if (before.isNotEmpty()) parameter("before", before) }).body()
        all += page.items
        before = page.next
        if (before.isEmpty()) break
    }
    return all
}

suspend fun CurodavClient.markFeedItem(uid: String, read: Boolean? = null, starred: Boolean? = null): FeedItem =
    check(http.patch(url("feeds/items/$uid")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(buildJsonObject { if (read != null) put("read", read); if (starred != null) put("starred", starred) }.toString())
    }).body()

suspend fun CurodavClient.markFeedsRead(source: String = "") {
    check(http.post(url("feeds/items/read")) { authorize(this); contentType(ContentType.Application.Json); setBody(buildJsonObject { if (source.isNotEmpty()) put("source", source) }.toString()) })
}

suspend fun CurodavClient.savedLinks(): List<SavedLink> = check(http.get(url("links")) { authorize(this) }).body<LinkList>().items

/** Saves an address; the server takes the page's title and first lines when none is given. */
suspend fun CurodavClient.saveLink(address: String, title: String = ""): SavedLink =
    check(http.post(url("links")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(buildJsonObject { put("url", address); if (title.isNotEmpty()) put("title", title) }.toString())
    }).body()
