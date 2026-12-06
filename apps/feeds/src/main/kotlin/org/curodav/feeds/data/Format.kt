package org.curodav.feeds.data

import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import org.curodav.sdk.FeedItem

object Format {
    /** `5 min`, `3 h`, `yesterday`, or the date, from the server's UTC text. */
    fun ago(published: String, now: LocalDateTime = LocalDateTime.now(ZoneOffset.UTC)): String {
        val at = runCatching { LocalDateTime.parse(published.take(19)) }.getOrNull() ?: return ""
        val gap = Duration.between(at, now)
        return when {
            gap.isNegative || gap.toMinutes() < 1 -> "now"
            gap.toMinutes() < 60 -> "${gap.toMinutes()} min"
            gap.toHours() < 24 -> "${gap.toHours()} h"
            gap.toDays() == 1L -> "yesterday"
            gap.toDays() < 7 -> "${gap.toDays()} days"
            else -> at.atZone(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM"))
        }
    }

    /** The head of a row: `Tech - Nvidia CEO returns`, as the digest says it. */
    fun head(item: FeedItem) = Digests.line(item)

    /** The articles of the current view, newest first, filtered by state, source or keyword group and the words searched. */
    fun visible(items: List<FeedItem>, sources: List<org.curodav.sdk.FeedSource>, show: String, source: String, group: String, query: String): List<FeedItem> {
        val inGroup = if (group.isEmpty()) emptySet() else sources.filter { it.keyword == group }.map { it.uid }.toSet()
        val words = query.lowercase().split(" ").filter { it.isNotBlank() }
        return items.filter { i ->
            (show == "All" || (show == "Unread" && !i.read) || (show == "Starred" && i.starred)) &&
                (source.isEmpty() || i.source == source) && (group.isEmpty() || i.source in inGroup) &&
                words.all { w -> i.title.lowercase().contains(w) || i.summary.lowercase().contains(w) || i.keyword.lowercase().contains(w) || i.source_title.lowercase().contains(w) }
        }.sortedByDescending { it.published }
    }
}
