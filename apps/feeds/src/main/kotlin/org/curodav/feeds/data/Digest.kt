package org.curodav.feeds.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.curodav.sdk.FeedItem

/** When the quiet digests are sent and how many articles each holds. Both are the user's to change. */
data class DigestPlan(val morning: LocalTime = LocalTime.of(8, 0), val evening: LocalTime = LocalTime.of(18, 0), val count: Int = 2, val on: Boolean = true)

/** What a digest says: a title and one line per article, `Keyword - Title`. */
data class Digest(val title: String, val lines: List<String>, val ids: List<String>)

/** The pure rules of the quiet notifications (features/rss-reader.md): only important feeds, one notification, two slots a day. */
object Digests {
    /** The slot that is due now: "morning" or "evening", or null. A slot is due from its time until the next one, once per day. */
    fun due(plan: DigestPlan, now: LocalDateTime, sent: Set<String>): String? {
        if (!plan.on) return null
        val today = now.toLocalDate()
        val time = now.toLocalTime()
        val slot = when {
            time >= plan.evening -> "evening"
            time >= plan.morning -> "morning"
            else -> return null
        }
        return slot.takeIf { slotKey(today, it) !in sent }
    }

    fun slotKey(day: LocalDate, slot: String) = "$day/$slot"

    /** `Tech - Nvidia CEO returns…`: the keyword when the source has one, else the source's own name. */
    fun line(item: FeedItem): String {
        val label = item.keyword.ifBlank { item.source_title }
        val title = item.title.trim()
        return if (label.isBlank()) title else "$label - $title"
    }

    /**
     * The unread articles that came after `since` (text such as 2026-12-06T08:00:00) from high-importance feeds, newest first;
     * only when there are none, from medium ones. Low never notifies. At most `count`; `more` says how many were left out.
     */
    fun pick(items: List<FeedItem>, plan: DigestPlan, since: String, name: String): Pair<Digest, Int>? {
        val fresh = items.filter { !it.read && it.published > since }.sortedByDescending { it.published }
        for (level in listOf("high", "medium")) {
            val ofLevel = fresh.filter { it.importance == level }
            if (ofLevel.isEmpty()) continue
            val shown = ofLevel.take(plan.count.coerceAtLeast(1))
            val title = if (shown.size == 1) line(shown[0]) else "${ofLevel.size} new articles"
            return Digest(title, shown.map(::line), shown.map { it.uid }) to ofLevel.size - shown.size
        }
        return null
    }
}
