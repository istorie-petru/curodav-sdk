package org.curodav.feeds

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.curodav.feeds.data.DigestPlan
import org.curodav.feeds.data.Digests
import org.curodav.feeds.data.Format
import org.curodav.feeds.data.Mark
import org.curodav.feeds.data.Marks
import org.curodav.feeds.data.Readable
import org.curodav.sdk.FeedItem
import org.curodav.sdk.FeedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedsLogicTest {
    private fun item(uid: String, importance: String, published: String, keyword: String = "Tech", title: String = "Title $uid", read: Boolean = false) =
        FeedItem(uid, source = "s-$importance", source_title = "Site", keyword = keyword, importance = importance, title = title, published = published, read = read)

    @Test fun onlyImportantFeedsNotifyAndMediumOnlyWhenNoneAre() {
        val plan = DigestPlan()
        val items = listOf(item("a", "high", "2026-12-06T07:00:00"), item("b", "medium", "2026-12-06T07:30:00"), item("c", "low", "2026-12-06T07:40:00"))
        val (digest, more) = Digests.pick(items, plan, "2026-12-06T00:00:00", "Feeds")!!
        assertEquals(listOf("a"), digest.ids)
        assertEquals(0, more)
        val withoutHigh = Digests.pick(items.drop(1), plan, "2026-12-06T00:00:00", "Feeds")!!.first
        assertEquals(listOf("b"), withoutHigh.ids)
        assertNull(Digests.pick(listOf(items[2]), plan, "2026-12-06T00:00:00", "Feeds"))
    }

    @Test fun oneNotificationHoldsTheLimitAndCountsTheRest() {
        val items = (1..5).map { item("h$it", "high", "2026-12-06T0$it:00:00") }
        val (digest, more) = Digests.pick(items, DigestPlan(count = 2), "2026-12-06T00:00:00", "Feeds")!!
        assertEquals(listOf("h5", "h4"), digest.ids)
        assertEquals("5 new articles", digest.title)
        assertEquals(3, more)
        assertEquals(listOf("Tech - Title h5", "Tech - Title h4"), digest.lines)
    }

    @Test fun readAndOldArticlesAreLeftOut() {
        val items = listOf(item("a", "high", "2026-12-05T07:00:00"), item("b", "high", "2026-12-06T07:00:00", read = true))
        assertNull(Digests.pick(items, DigestPlan(), "2026-12-06T00:00:00", "Feeds"))
    }

    @Test fun aSlotIsDueOncePerDayFromItsTime() {
        val plan = DigestPlan(LocalTime.of(8, 0), LocalTime.of(18, 0))
        val day = LocalDate.of(2026, 12, 6)
        assertNull(Digests.due(plan, day.atTime(7, 59), emptySet()))
        assertEquals("morning", Digests.due(plan, day.atTime(8, 5), emptySet()))
        assertNull(Digests.due(plan, day.atTime(9, 0), setOf(Digests.slotKey(day, "morning"))))
        assertEquals("evening", Digests.due(plan, day.atTime(18, 1), setOf(Digests.slotKey(day, "morning"))))
        assertNull(Digests.due(plan.copy(on = false), day.atTime(8, 5), emptySet()))
    }

    @Test fun aSingleArticleIsTheTitleAndTheKeywordLeadsTheLine() {
        val one = Digests.pick(listOf(item("a", "high", "2026-12-06T07:00:00", title = "Nvidia CEO returns")), DigestPlan(), "2026-12-06T00:00:00", "Feeds")!!.first
        assertEquals("Tech - Nvidia CEO returns", one.title)
        assertEquals("Site - Hello", Digests.line(item("x", "high", "", keyword = "", title = "Hello")))
    }

    @Test fun waitingMarksJoinAndShowOverTheArticles() {
        val marks = Marks.add(Marks.add(emptyList(), Mark("a", read = true)), Mark("a", starred = true))
        assertEquals(listOf(Mark("a", read = true, starred = true)), marks)
        val shown = Marks.apply(listOf(item("a", "high", "2026-12-06T07:00:00"), item("b", "high", "2026-12-06T07:00:00")), marks)
        assertTrue(shown[0].read && shown[0].starred && !shown[1].read)
        assertEquals(mapOf("s-high" to 1), Marks.unread(shown))
    }

    @Test fun theListFiltersByStateGroupAndWords() {
        val sources = listOf(FeedSource("s-high", keyword = "Tech"), FeedSource("s-low", keyword = "News"))
        val items = listOf(item("a", "high", "2026-12-06T07:00:00", title = "Chips rise"), item("b", "low", "2026-12-06T08:00:00", keyword = "News", title = "Rain", read = true))
        assertEquals(listOf("a"), Format.visible(items, sources, "Unread", "", "", "").map { it.uid })
        assertEquals(listOf("b", "a"), Format.visible(items, sources, "All", "", "", "").map { it.uid })
        assertEquals(listOf("b"), Format.visible(items, sources, "All", "", "News", "").map { it.uid })
        assertEquals(listOf("a"), Format.visible(items, sources, "All", "", "", "chips").map { it.uid })
    }

    @Test fun agoReadsInHumanTerms() {
        val now = LocalDateTime.of(2026, 12, 6, 12, 0)
        assertEquals("30 min", Format.ago("2026-12-06T11:30:00", now))
        assertEquals("3 h", Format.ago("2026-12-06T09:00:00", now))
        assertEquals("yesterday", Format.ago("2026-12-05T10:00:00", now))
    }

    @Test fun readableTakesTheArticleAndDropsTheFurniture() {
        val html = "<html><nav><p>Menu menu menu menu menu menu menu menu menu menu</p></nav><article><h1>The Title</h1><p>This is a long enough paragraph of the article &amp; more.</p>" +
            "<p>short</p><script>var x = '<p>not text not text not text not text not text</p>';</script><p>Another paragraph that is long enough to be kept as text.</p></article><footer><p>Footer footer footer footer footer footer footer</p></footer></html>"
        assertEquals(listOf("The Title", "This is a long enough paragraph of the article & more.", "Another paragraph that is long enough to be kept as text."), Readable.extract(html))
    }

    @Test
    fun addressesAndKeywordsTypedOnThePhone() {
        assertEquals("https://example.org/feed", Format.webAddress("  https://example.org/feed "))
        assertNull(Format.webAddress("https://"))
        assertNull(Format.webAddress("example.org"))
        assertEquals(listOf("Tech", "news"), Format.keywords("Tech, news ,, News, tech"))
        assertEquals("Tech, Art", Format.addKeyword("Tech", "Art"))
        assertEquals("Tech", Format.addKeyword("Tech", "tech"))
    }

    @Test
    fun aRefusalSaysTheServersSentence() {
        assertEquals("That feed is already followed", serverSays("""{"detail":{"error":"conflict","message":"That feed is already followed"}}"""))
        assertNull(serverSays("Bad gateway"))
    }
}
