package org.curodav.plack

import java.io.File
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.curodav.sdk.Highlight
import org.curodav.sdk.Reading
import org.curodav.sdk.ReadingPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingStoreTest {
    private val folder = File.createTempFile("reading", "").also { it.delete() }

    @Test
    fun whatCouldNotBeSentIsSentAgain() = runTest {
        val store = ReadingStore(folder)
        store.update("b") { it.added(Highlight("h", quote = "q")).moved("c", 0.5) }
        val sent = mutableListOf<String>()
        var online = false
        val server = object : ReadingServer {
            override suspend fun add(uid: String, h: Highlight) { if (!online) throw java.io.IOException(); sent.add("add ${h.uid}") }
            override suspend fun remove(uid: String, highlight: String) { sent.add("remove $highlight") }
            override suspend fun position(uid: String, place: ReadingPlace) { sent.add("place ${place.cfi}") }
        }
        runCatching { store.send("b", server) }
        assertEquals(listOf("h"), ReadingStore(folder).load("b").toAdd)
        online = true
        store.send("b", server)
        store.send("b", server)
        assertEquals(listOf("add h", "place c"), sent)
    }

    @Test
    fun theServerCopyKeepsUnsentChangesAndOffersALaterPlace() {
        val local = LocalReading(highlights = listOf(Highlight("old"), Highlight("gone"))).removed("gone").added(Highlight("new"))
            .moved("a", 0.1, Instant.parse("2026-10-01T10:00:00Z"))
        val server = Reading(ReadingPlace("b", 0.6, "2026-10-02T10:00:00+00:00"), listOf(Highlight("web"), Highlight("gone")))
        val merged = local.merged(server)
        assertEquals(listOf("web", "new"), merged.highlights.map { it.uid })
        assertEquals("a", merged.place?.cfi)
        assertEquals("b", local.elsewhere(server)?.cfi)
        assertNull(local.moved("c", 0.9).elsewhere(server))
    }

    @Test
    fun bookmarksAndChangedHighlightsAreQueued() {
        val local = LocalReading().marked(org.curodav.sdk.Bookmark("m")).added(Highlight("h")).replaced("h", Highlight("h2", color = "pink"))
        assertEquals(listOf("m"), local.marksToAdd)
        assertEquals(listOf("h2") to listOf("h"), local.toAdd to local.toRemove)
        assertEquals(listOf("m"), local.merged(Reading()).bookmarks.map { it.uid })
        assertEquals(emptyList<String>(), local.unmarked("m").merged(Reading(bookmarks = listOf(org.curodav.sdk.Bookmark("m")))).bookmarks.map { it.uid })
    }
}
