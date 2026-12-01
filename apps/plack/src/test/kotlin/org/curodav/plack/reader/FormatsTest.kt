package org.curodav.plack.reader

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class FormatsTest {
    @Test
    fun looseHtmlNeverFailsAndKeepsEveryWord() {
        val page = Html.parse("<html><head><title>x</title></head><body><p>One<p>Two &amp; three</div></body></html><div>after <b>the end</div> 5 < 6")
        assertEquals("One\nTwo & three\nafter the end\n5 < 6", SectionText.of(page, "0").text.trim())
    }

    @Test
    fun wordsAreFoundHoweverTheyWereSpaced() {
        val text = SectionText.of(Html.parse("<p>Orașele  de pe</p><p>Dunăre</p>"), "0")
        assertEquals("de pe\nDunăre", text.find("de   pe Dunăre")!!.let { text.text.substring(it.first, it.last + 1) })
        assertNotNull(text.find("orasele de", ignoreAccents = true))
    }

    @Test
    fun palmDocUnpacks() {
        // "abcabcabc": three literals, then a copy of six from three back.
        val packed = byteArrayOf('a'.code.toByte(), 'b'.code.toByte(), 'c'.code.toByte(), 0x80.toByte(), ((3 shl 3) or 3).toByte())
        assertEquals("abcabcabc", String(Mobi.palmDoc(packed)))
    }

    @Test
    fun fb2OpensWithContentsAndPictures() {
        val file = File.createTempFile("book", ".fb2")
        file.writeText("""<?xml version="1.0" encoding="UTF-8"?><FictionBook xmlns:l="http://www.w3.org/1999/xlink"><body><section><title><p>One</p></title><p>First <emphasis>words</emphasis></p><image l:href="#p"/></section><section><title><p>Two</p></title><p>More</p></section></body><binary id="p" content-type="image/png">aGVsbG8=</binary></FictionBook>""")
        Book.open(file, "FB2").use { book ->
            assertEquals(listOf("One", "Two"), book.contents().map { it.title })
            val text = SectionText.of(book.document(book.sections[0]), book.sections[0].path, book)
            assertTrue(text.text.contains("First words"))
            assertEquals("hello", String(book.read(text.pictures.single().path)!!))
        }
    }

    @Test
    fun aPlainBorderIsCutButNeverMoreThanAQuarter() {
        val w = 40; val h = 40
        fun colour(x: Int, y: Int) = if (x in 6..33 && y in 14..30) 0 else 0xffffff
        val box = Trim.content(w, h, { y -> IntArray(w) { colour(it, y) } }, { x -> IntArray(h) { colour(x, it) } })
        assertEquals(Trim.Box(6, 10, 28, 21), box)
    }

    /** Opens every book in the folder named by CURODAV_BOOKS (copies of real books); skipped when it is not set. */
    @Test
    fun everyBookInTheTrialFolderOpens() {
        val folder = System.getenv("CURODAV_BOOKS")?.let(::File)
        assumeTrue(folder?.isDirectory == true)
        val report = StringBuilder()
        var failed = 0
        for (file in folder!!.listFiles()!!.filter { it.extension.uppercase() in Book.FORMATS }.sortedBy { it.name }) {
            runCatching {
                Book.open(file, file.extension).use { book ->
                    var characters = 0L; var pictures = 0; var missing = 0
                    for (s in book.sections) {
                        val text = SectionText.of(book.document(s), s.path, book)
                        characters += text.text.length
                        pictures += text.pictures.size
                        missing += text.pictures.count { book.read(it.path) == null }
                    }
                    check(characters > 200 || pictures > 0) { "almost no text" }
                    val contents = book.contents()
                    File(folder, file.nameWithoutExtension + "." + file.extension + ".out").writeText(
                        book.sections.joinToString("\n") { SectionText.of(book.document(it), it.path, book).text })
                    report.appendLine("ok   ${file.name} parts=${book.sections.size} chars=$characters pictures=$pictures missing=$missing contents=${contents.size}")
                }
            }.onFailure { failed++; report.appendLine("FAIL ${file.name} $it") }
        }
        File(folder, "report.txt").writeText(report.toString())
        assertEquals(report.lines().filter { it.startsWith("FAIL") }.joinToString("\n"), 0, failed)
    }
}
