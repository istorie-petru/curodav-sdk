package org.curodav.plack.reader

import java.io.File
import java.util.Base64
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/** FictionBook (FB2): one XML file whose sections become the parts, with pictures kept inside it as base64. */
class Fb2(file: File) : Book {
    private val parts: List<Pair<String, String>>
    private val pictures: Map<String, String>
    override val sections: List<Book.Section>
    override val sharesPlaces = false

    init {
        require(file.length() <= 60L * 1024 * 1024) { "This book is too large" }
        val bytes = file.readBytes()
        val head = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
        val encoding = Regex("encoding=[\"']([A-Za-z0-9._-]+)").find(head)?.groupValues?.get(1) ?: "UTF-8"
        val root = Epub.xml(bytes.toString(charset(encoding)).toByteArray(Charsets.UTF_8)).documentElement
        pictures = Epub.elements(root, "binary").associate { it.getAttribute("id") to it.textContent }
        val found = mutableListOf<Pair<String, String>>()
        for (body in children(root).filter { it.tagName == "body" }) {
            val loose = children(body).filter { it.tagName != "section" }.joinToString("") { html(it, 1) }
            val inner = children(body).filter { it.tagName == "section" }
            if (loose.isNotBlank()) found.add(title(body) to loose)
            inner.forEach { found.add(title(it) to html(it, 1)) }
        }
        parts = found.filter { it.second.isNotBlank() }
        require(parts.isNotEmpty()) { "The book has no pages to show" }
        sections = parts.mapIndexed { i, p -> Book.Section(i, "$i", "/6/${(i + 1) * 2}", p.second.length.toLong()) }
    }

    private fun children(e: Element) = (0 until e.childNodes.length).mapNotNull { e.childNodes.item(it) as? Element }

    private fun title(e: Element) = children(e).firstOrNull { it.tagName == "title" }?.textContent?.trim()?.replace(Regex("\\s+"), " ").orEmpty()

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun html(node: Node, depth: Int): String {
        if (node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE) return escape(node.nodeValue)
        val e = node as? Element ?: return ""
        if (e.tagName == "image") {
            val href = (0 until e.attributes.length).map { e.attributes.item(it) }.firstOrNull { it.nodeName.endsWith("href") }?.nodeValue.orEmpty()
            return "<img src=\"${escape(href.removePrefix("#"))}\">"
        }
        if (e.tagName == "empty-line") return "<br>"
        val inside = if (depth > 100) "" else (0 until e.childNodes.length).joinToString("") { html(e.childNodes.item(it), depth + 1) }
        val tag = when (e.tagName) {
            "p", "v", "text-author", "subtitle" -> if (e.tagName == "subtitle") "h3" else "p"
            "title" -> return "<h2>" + children(e).joinToString("<br>") { escape(it.textContent.trim()) } + "</h2>"
            "emphasis" -> "em"; "strong" -> "strong"; "strikethrough" -> "s"; "sup" -> "sup"; "sub" -> "sub"; "code" -> "code"
            "epigraph", "cite", "poem" -> "blockquote"; "a" -> "a"; "table" -> "table"; "tr" -> "tr"; "td", "th" -> "td"
            else -> "div"
        }
        return "<$tag>$inside</$tag>"
    }

    override fun document(section: Book.Section): Document = Html.parse(parts[section.index].second)

    override fun picture(from: String, attributes: (String) -> String) = attributes("src").takeIf { it in pictures }

    override fun read(path: String): ByteArray? = pictures[path]?.let { runCatching { Base64.getMimeDecoder().decode(it) }.getOrNull() }

    override fun contents(): List<TocEntry> = parts.mapIndexedNotNull { i, p -> p.first.takeIf { it.isNotEmpty() }?.let { TocEntry(it.take(80), i) } }
        .ifEmpty { firstLines() }

    override fun close() {}
}
