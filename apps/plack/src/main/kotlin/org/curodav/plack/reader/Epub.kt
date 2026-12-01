package org.curodav.plack.reader

import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element

/** An EPUB opened from a file: its sections in reading order. Nothing in the book is ever run. */
class Epub(file: File) : Book {
    private val zip = ZipFile(file)
    override val sections: List<Book.Section>
    override val sharesPlaces = true
    val title: String
    private val navPath: String?
    private val ncxPath: String?

    init {
        val container = xml(read("META-INF/container.xml") ?: error("This is not an EPUB file"))
        val opfPath = elements(container.documentElement, "rootfile").first().getAttribute("full-path")
        val opf = xml(read(opfPath) ?: error("The book has no package file"))
        val root = opf.documentElement
        title = elements(root, "title").firstOrNull()?.textContent?.trim().orEmpty()
        val items = elements(root, "item")
        val manifest = items.associate { it.getAttribute("id") to it.getAttribute("href") }
        navPath = items.firstOrNull { "nav" in it.getAttribute("properties").split(' ') }?.let { resolve(opfPath, it.getAttribute("href")) }
        ncxPath = items.firstOrNull { it.getAttribute("media-type") == "application/x-dtbncx+xml" }?.let { resolve(opfPath, it.getAttribute("href")) }
        val spine = elements(root, "spine").first()
        val spineStep = Cfi.slots(root).indexOfFirst { slot -> slot.any { it === spine } }
        val found = mutableListOf<Book.Section>()
        for (ref in elements(spine, "itemref")) {
            val href = manifest[ref.getAttribute("idref")] ?: continue
            val path = resolve(opfPath, href)
            val entry = zip.getEntry(path) ?: continue
            val step = Cfi.slots(spine).indexOfFirst { slot -> slot.any { it === ref } }
            val id = ref.getAttribute("id").takeIf { it.isNotEmpty() }?.let { "[$it]" }.orEmpty()
            found.add(Book.Section(found.size, path, "/$spineStep/$step$id", entry.size.coerceAtLeast(0), ref.getAttribute("linear") != "no"))
        }
        sections = found
        require(sections.isNotEmpty()) { "The book has no pages to show" }
    }

    /** A damaged or missing file inside the book gives null, so one broken picture never closes the book. */
    override fun read(path: String): ByteArray? = zip.getEntry(path)?.let { entry ->
        require(entry.size <= MAX_ENTRY) { "A file inside the book is too large" }
        try { zip.getInputStream(entry).use { it.readBytes() } } catch (_: java.util.zip.ZipException) { null }
    }

    /** Strict XML as the web reads it; a broken page is read forgivingly instead. */
    override fun document(section: Book.Section): Document {
        val bytes = read(section.path) ?: error("A page is missing from the book")
        return runCatching { xml(bytes) }.getOrElse { Html.parse(bytes.toString(Charsets.UTF_8)) }
    }

    override fun contents(): List<TocEntry> {
        val byPath = sections.associate { it.path to it.index }
        fun entry(from: String, href: String, title: String, depth: Int): TocEntry? {
            val section = byPath[resolve(from, href).ifEmpty { from }] ?: return null
            val clean = title.trim().replace(Regex("\\s+"), " ")
            return if (clean.isEmpty()) null else TocEntry(clean, section, href.substringAfter('#', ""), depth.coerceIn(0, 4))
        }
        val nav = navPath?.let { path -> runCatching {
            val root = xml(read(path)!!).documentElement
            val toc = elements(root, "nav").let { all -> all.firstOrNull { "toc" in it.getAttribute("epub:type") } ?: all.firstOrNull() }
            elements(toc!!, "a").mapNotNull { a ->
                var depth = -1
                var parent = a.parentNode
                while (parent != null && parent !== toc) { if (parent.nodeName == "ol") depth++; parent = parent.parentNode }
                entry(path, a.getAttribute("href"), a.textContent, depth)
            }
        }.getOrNull() }
        if (!nav.isNullOrEmpty()) return nav
        val ncx = ncxPath?.let { path -> runCatching {
            elements(xml(read(path)!!).documentElement, "navPoint").mapNotNull { point ->
                var depth = 0
                var parent = point.parentNode
                while (parent != null && parent.nodeName == point.nodeName) { depth++; parent = parent.parentNode }
                val label = elements(point, "text").firstOrNull()?.textContent.orEmpty()
                val src = elements(point, "content").firstOrNull()?.getAttribute("src").orEmpty()
                entry(path, src, label, depth)
            }
        }.getOrNull() }
        return ncx?.takeIf { it.isNotEmpty() } ?: firstLines()
    }

    override fun close() = zip.close()

    companion object {
        private const val MAX_ENTRY = 40L * 1024 * 1024

        /** A link inside the book, relative to the file `from`. */
        fun resolve(from: String, href: String): String {
            val clean = URLDecoder.decode(href.substringBefore('#').replace("+", "%2B"), "UTF-8")
            val parts = from.split('/').dropLast(1).toMutableList()
            for (part in clean.split('/')) when (part) { "", "." -> Unit; ".." -> parts.removeLastOrNull(); else -> parts.add(part) }
            return parts.joinToString("/")
        }

        fun elements(root: Element, name: String): List<Element> {
            val all = root.getElementsByTagName("*")
            return (0 until all.length).map { all.item(it) as Element }.filter { it.tagName.substringAfter(':') == name }
        }

        internal val named = mapOf("nbsp" to 160, "mdash" to 8212, "ndash" to 8211, "hellip" to 8230, "rsquo" to 8217, "lsquo" to 8216,
            "ldquo" to 8220, "rdquo" to 8221, "shy" to 173, "copy" to 169, "reg" to 174, "deg" to 176, "times" to 215, "laquo" to 171,
            "raquo" to 187, "thinsp" to 8201, "ensp" to 8194, "emsp" to 8195, "bull" to 8226, "middot" to 183, "sect" to 167, "para" to 182,
            "agrave" to 224, "aacute" to 225, "acirc" to 226, "egrave" to 232, "eacute" to 233, "icirc" to 238, "ouml" to 246, "uuml" to 252)

        /**
         * Strict XML. The document type line is dropped (so nothing outside the file is ever fetched or expanded) and the
         * named characters XHTML takes from it are written out, which leaves every character position as a browser counts it.
         */
        fun xml(bytes: ByteArray): Document {
            var text = bytes.toString(Charsets.UTF_8).removePrefix("﻿")
            text = text.replace(Regex("<!DOCTYPE[^>\\[]*(\\[[^\\]]*])?[^>]*>"), "")
            text = text.replace(Regex("&([a-zA-Z]+);")) { m -> named[m.groupValues[1]]?.let { "&#$it;" } ?: m.value }
            text = text.replaceFirst(Regex("^\\s*<\\?xml[^>]*\\?>"), "")
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = false
            return factory.newDocumentBuilder().parse(text.trimStart().byteInputStream(Charsets.UTF_8))
        }
    }
}
