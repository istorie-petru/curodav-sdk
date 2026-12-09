package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** A followed site, made on the web or in the Feeds app. `importance` is high, medium or low. */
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
suspend fun CurodavClient.saveLink(address: String, title: String = "", keywords: List<String>? = null, note: String? = null): SavedLink =
    check(http.post(url("links")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(linkBody(address, title, keywords, note))
    }).body()

/** Changes what is given and keeps the rest. */
suspend fun CurodavClient.changeLink(uid: String, address: String? = null, title: String? = null, keywords: List<String>? = null, note: String? = null): SavedLink =
    check(http.patch(url("links/$uid")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(buildJsonObject {
            address?.let { put("url", it) }; title?.let { put("title", it) }; note?.let { put("note", it) }
            keywords?.let { k -> putJsonArray("keywords") { k.forEach { add(it) } } }
        }.toString())
    }).body()

suspend fun CurodavClient.deleteLink(uid: String) { check(http.delete(url("links/$uid")) { authorize(this) }) }

private fun linkBody(address: String, title: String, keywords: List<String>?, note: String?): String = buildJsonObject {
    put("url", address); if (title.isNotEmpty()) put("title", title); note?.let { put("note", it) }
    keywords?.let { k -> putJsonArray("keywords") { k.forEach { add(it) } } }
}.toString()

/** Follows a feed, or the feed a page points to; the server answers 409 when it is already followed and 422 when no feed is found. */
suspend fun CurodavClient.addFeedSource(address: String, keyword: String = "", importance: String = "medium", title: String = ""): FeedSource =
    check(http.post(url("feeds")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(buildJsonObject { put("url", address); put("keyword", keyword); put("importance", importance); if (title.isNotBlank()) put("title", title) }.toString())
    }).body()

suspend fun CurodavClient.changeFeedSource(uid: String, title: String? = null, keyword: String? = null, importance: String? = null): FeedSource =
    check(http.patch(url("feeds/$uid")) {
        authorize(this); contentType(ContentType.Application.Json)
        setBody(buildJsonObject { title?.let { put("title", it) }; keyword?.let { put("keyword", it) }; importance?.let { put("importance", it) } }.toString())
    }).body()

/** Stops following; starred articles stay. */
suspend fun CurodavClient.deleteFeedSource(uid: String) { check(http.delete(url("feeds/$uid")) { authorize(this) }) }
