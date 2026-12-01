package org.curodav.plack.reader

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ReaderTest {
    private fun epub(): File {
        val file = File.createTempFile("book", ".epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            javaClass.getResourceAsStream("/book.txt")!!.bufferedReader().readText().split("=== ").filter { it.isNotBlank() }.forEach { part ->
                zip.putNextEntry(ZipEntry(part.substringBefore('\n').trim()))
                zip.write(part.substringAfter('\n').toByteArray())
            }
        }
        return file
    }

    @Test
    fun sectionsAreNumberedAsTheWebNumbersThem() = Epub(epub()).use { book ->
        assertEquals(listOf("/6/2[one]", "/6/4"), book.sections.map { it.cfi })
        assertEquals("OPS/text/ch 2.xhtml", book.sections[1].path)
    }

    @Test
    fun everyStretchOfTextSurvivesTheRoundTripThroughACfi() = Epub(epub()).use { book ->
        for (section in book.sections) {
            val document = book.document(section)
            val text = SectionText.of(document, section.path)
            val real = text.text.indices.filter { !text.text[it].isWhitespace() && text.text[it] != '￼' }
            for (a in real) for (b in real.filter { it >= a }) {
                val cfi = text.cfiFor(section.cfi, a, b + 1)!!
                val parsed = Cfi.parse(cfi)!!
                assertEquals(section.index, parsed.spineIndex)
                assertEquals(cfi, a until b + 1, text.range(document, parsed))
            }
        }
    }

    @Test
    fun spacesCollapseAndEntitiesRead() = Epub(epub()).use { book ->
        val text = SectionText.of(book.document(book.sections[0]), book.sections[0].path).text
        assertEquals("Capitolul întâi\nȘtiința are o istorie lungă — foarte lungă.\nUna\nDouă", text.trim())
        assertNotNull(Cfi.parse("epubcfi(/6/2[one]!/4[b^]x]/2,/1:0,/3/1:4)"))
    }

    @Test
    fun comicPagesCountNumbers() {
        assertEquals(listOf("p2.jpg", "p10.jpg"), listOf("p10.jpg", "p2.jpg").sortedWith(Comic::natural))
        assertEquals(4, PageCfi.page(PageCfi.write(4)))
    }
}
