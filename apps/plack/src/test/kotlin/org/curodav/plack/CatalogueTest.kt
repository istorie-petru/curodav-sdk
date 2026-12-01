package org.curodav.plack

import org.curodav.sdk.Citation
import org.curodav.sdk.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogueTest {
    private val book = MediaItem("b", "book", "Știința veche", authors = listOf("Ana Pop"), read_fraction = 0.3, read_at = "2")
    private val film = MediaItem("f", "film", "A film", verb = "watch", status = "planned")
    private val article = MediaItem("a", "article-journal", "An article")

    @Test
    fun wallsAndSearch() {
        val all = listOf(book, film, article)
        assertEquals(listOf("b"), all.filter { Catalogue.inWall(it, Catalogue.Wall.Books) }.map { it.uid })
        assertEquals(listOf("f"), all.filter { Catalogue.inWall(it, Catalogue.Wall.Movies) }.map { it.uid })
        assertEquals(listOf("b"), all.filter { Catalogue.matches(it, "stiinta pop") }.map { it.uid })
        assertEquals(listOf("b"), Catalogue.continuing(all + book.copy(uid = "done", read_fraction = 1.0)).map { it.uid })
    }

    @Test
    fun aPageWinsOverAChapterAndNothingIsInvented() {
        val c = Citation(footnote = "Pop, T.", footnote_html = "Pop, <i>T</i>.", page_template = "Pop, T, {page}.", page_template_html = "Pop, <i>T</i>, {page}.",
            chapter_template = "Pop, T, {locator}.", chapter_template_html = "Pop, <i>T</i>, {locator}.", chapter_prefix = "cap.")
        assertEquals("“two words” Pop, T, 45.", Citing.note(c, "two\n words", "45", "Chapter 3").text)
        assertEquals("Pop, T, cap. 3.", Citing.note(c, chapter = "Chapter 3").text)
        assertEquals("Pop, T, cap. “Orașe”.", Citing.note(c, chapter = "Orașe").text)
        assertEquals("Pop, T.", Citing.note(c).text)
        assertEquals("“a &lt; b” Pop, <i>T</i>, 1&amp;2.", Citing.note(c, "a < b", "1&2").html)
    }
}
