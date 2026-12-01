package org.curodav.plack.reader

import java.io.File
import org.w3c.dom.Document

/** One entry of a book's contents: a title, the part it opens and the element id inside it. */
data class TocEntry(val title: String, val section: Int, val anchor: String = "", val depth: Int = 0)

/**
 * A book as parts of XHTML-like pages, whatever file it came from. Nothing in a book is ever run.
 * `sharesPlaces` says the part numbers and CFIs are the web reader's own (EPUB); otherwise places travel as a fraction of
 * the book and highlights are found by their words.
 */
interface Book : AutoCloseable {
    /** `cfi` is the part's piece of a CFI (`/6/4[id]`); `path` is where its links and pictures start from. */
    data class Section(val index: Int, val path: String, val cfi: String, val size: Long, val linear: Boolean = true)

    val sections: List<Section>
    val sharesPlaces: Boolean
    fun document(section: Section): Document
    /** The bytes of a picture a page refers to, or null. */
    fun read(path: String): ByteArray?
    /** A picture's reference on a page, turned into a path for [read]; null when the element refers to nothing in the book. */
    fun picture(from: String, attributes: (String) -> String): String? {
        val src = attributes("src").ifEmpty { attributes("xlink:href").ifEmpty { attributes("href") } }
        return if (src.isEmpty() || src.contains(':')) null else Epub.resolve(from, src)
    }
    fun contents(): List<TocEntry>

    /** The whole-book fraction of a place `within` (0..1) a part, counted by size as the web reader does. */
    fun fraction(index: Int, within: Double): Double {
        val sizes = sections.map { if (it.linear) it.size else 0L }
        val total = sizes.sum().takeIf { it > 0 } ?: return 0.0
        return ((sizes.take(index).sum() + within * sizes[index]) / total).coerceIn(0.0, 1.0)
    }

    /** The part and the fraction inside it that a whole-book fraction falls on. */
    fun locate(fraction: Double): Pair<Int, Double> {
        val sizes = sections.map { if (it.linear) it.size else 0L }
        var left = fraction.coerceIn(0.0, 1.0) * sizes.sum()
        for ((i, size) in sizes.withIndex()) {
            if (size > 0 && left < size) return i to left / size
            left -= size
        }
        return sections.lastIndex to 1.0
    }

    /** Contents made from the first line of each part, for books that carry none. */
    fun firstLines(): List<TocEntry> = sections.mapNotNull { s ->
        val line = runCatching { SectionText.of(document(s), s.path, this).text.lineSequence().map { it.replace("\uFFFC", "").trim() }.firstOrNull { it.isNotEmpty() } }.getOrNull()
        line?.let { TocEntry(it.take(80), s.index) }
    }

    companion object {
        val FORMATS = listOf("EPUB", "AZW3", "MOBI", "AZW", "FB2")

        fun open(file: File, format: String): Book = when (format.uppercase()) {
            "EPUB" -> Epub(file)
            "MOBI", "AZW3", "AZW" -> Mobi(file)
            "FB2" -> Fb2(file)
            else -> error("This format cannot be read here")
        }
    }
}
