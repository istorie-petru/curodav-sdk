package org.curodav.plack.reader

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

enum class Mark { Bold, Italic, Underline, Strike, Sup, Sub, Mono, Link, Heading1, Heading2, Heading3, Quote, ListItem }

data class Span(val start: Int, val end: Int, val mark: Mark, val href: String = "")
data class Picture(val at: Int, val path: String, val alt: String)

/**
 * One section flattened into the text the screen shows. Every shown character remembers the DOM text node and offset it
 * came from, which is how a selection becomes a CFI and a CFI becomes a stretch of text.
 */
class SectionText(val text: String, private val nodes: Array<Node?>, private val offsets: IntArray, val spans: List<Span>,
                  val pictures: List<Picture>, private val order: Map<Node, Int>,
                  val anchors: Map<String, Int> = emptyMap()) {

    /** The place before the character at `at`; spacing the reader added moves to the next real character. */
    private fun startAt(at: Int): Cfi.Place? {
        var i = at.coerceAtLeast(0)
        while (i < text.length && nodes[i] == null) i++
        return if (i < text.length) Cfi.Place(nodes[i]!!, offsets[i]) else endAt(text.length)
    }

    /** The place after the character before `at`. */
    private fun endAt(at: Int): Cfi.Place? {
        var i = at.coerceAtMost(text.length) - 1
        while (i >= 0 && nodes[i] == null) i--
        return if (i >= 0) Cfi.Place(nodes[i]!!, offsets[i] + 1) else null
    }

    fun cfiAt(spine: String, at: Int): String? = startAt(at)?.let { Cfi.write(spine, it) }

    fun cfiFor(spine: String, start: Int, end: Int): String? {
        val a = startAt(start) ?: return null
        val b = endAt(end) ?: return null
        return Cfi.write(spine, a, b)
    }

    /** The shown index of a DOM place: the first character at or after it, or with `end` the one after the last character before it. */
    private fun indexOf(place: Cfi.Place, end: Boolean = false): Int {
        var node = place.node
        var offset = place.offset
        var position = order[node]
        if (node.nodeType == Node.ELEMENT_NODE) offset = 0
        while (position == null) { node = node.firstChild ?: node.nextSibling ?: node.parentNode?.nextSibling ?: return text.length; position = order[node]; offset = 0 }
        var after = 0
        for (i in text.indices) {
            val n = nodes[i] ?: continue
            val p = order.getValue(n)
            if (p > position || (p == position && offsets[i] >= offset)) return if (end) after else i
            after = i + 1
        }
        return if (end) after else text.length
    }

    /** Where `words` are written here, ignoring how the spacing is broken; null when they are not. */
    fun find(words: String, ignoreAccents: Boolean = false, from: Int = 0): IntRange? {
        val wanted = flat(words, ignoreAccents).first.trim()
        if (wanted.isEmpty()) return null
        val (mine, places) = flat(text, ignoreAccents)
        val start = places.indexOfFirst { it >= from }.takeIf { it >= 0 } ?: return null
        val at = mine.indexOf(wanted, start)
        return if (at < 0) null else places[at]..places[at + wanted.length - 1]
    }

    /** The stretch of shown text a parsed CFI names, as start and end (end excluded). */
    fun range(document: Document, cfi: Cfi.Parsed): IntRange? {
        val root = document.documentElement
        val start = Cfi.resolve(root, cfi.start)?.let { indexOf(it) } ?: return null
        val end = cfi.end?.let { e -> Cfi.resolve(root, e)?.let { indexOf(it, end = true) } } ?: start
        return start until maxOf(start, end)
    }

    companion object {
        private val blocks = setOf("p", "div", "section", "article", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "ul", "ol", "li", "pre",
            "table", "tr", "figure", "figcaption", "header", "footer", "aside", "nav", "dl", "dt", "dd", "hr", "body")
        private val skipped = setOf("head", "script", "style", "template", "svg:title")

        private fun fold(c: Char) = when (c) { 'ă', 'â' -> 'a'; 'î' -> 'i'; 'ș', 'ş' -> 's'; 'ț', 'ţ' -> 't'; else -> c }

        /** The text with each run of spacing as one space, and where each kept character was; `loose` also ignores case and accents. */
        private fun flat(source: String, loose: Boolean): Pair<String, IntArray> {
            val out = StringBuilder()
            val places = IntArray(source.length)
            for ((i, c) in source.withIndex()) {
                if (c.isWhitespace() || c == '\u00a0' || c == '\uFFFC') { if (out.isNotEmpty() && out.last() != ' ') { places[out.length] = i; out.append(' ') } }
                else { places[out.length] = i; out.append(if (loose) fold(c.lowercaseChar()) else c) }
            }
            return out.toString() to places.copyOf(out.length)
        }

        fun of(document: Document, path: String, book: Book? = null): SectionText {
            val out = StringBuilder()
            val nodes = ArrayList<Node?>()
            val offsets = ArrayList<Int>()
            val spans = mutableListOf<Span>()
            val pictures = mutableListOf<Picture>()
            val anchors = HashMap<String, Int>()
            val order = java.util.IdentityHashMap<Node, Int>()
            var space = false

            fun emit(c: Char, node: Node?, offset: Int) { out.append(c); nodes.add(node); offsets.add(offset) }
            fun newLine() { space = false; if (out.isNotEmpty() && out.last() != '\n') emit('\n', null, 0) }

            fun walk(node: Node, pre: Boolean) {
                if (node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE) {
                    order[node] = order.size
                    val value = node.nodeValue
                    var pending = -1
                    for ((i, c) in value.withIndex()) {
                        if (!pre && (c == ' ' || c == '\n' || c == '\t' || c == '\r')) {
                            if (!space) pending = i
                            space = true
                        } else {
                            if (space && out.isNotEmpty() && out.last() != '\n' && out.last() != ' ') emit(' ', if (pending >= 0) node else null, pending.coerceAtLeast(0))
                            space = false; pending = -1
                            emit(c, node, i)
                        }
                    }
                    if (pending >= 0 && out.isNotEmpty() && out.last() != '\n' && out.last() != ' ') emit(' ', node, pending)
                    return
                }
                val element = node as? Element ?: return
                val name = element.tagName.lowercase()
                if (name in skipped) return
                order[element] = order.size
                if (name == "br") { space = false; emit('\n', null, 0); return }
                val id = element.getAttribute("id")
                if (id.isNotEmpty()) anchors[id] = out.length
                if (name == "img" || name == "image") {
                    val attributes = { key: String -> element.getAttribute(key) }
                    val found = if (book != null) book.picture(path, attributes) else attributes("src").ifEmpty { attributes("xlink:href") }.takeIf { it.isNotEmpty() && !it.contains(':') }?.let { Epub.resolve(path, it) }
                    if (found != null) { newLine(); pictures.add(Picture(out.length, found, element.getAttribute("alt"))); emit('\uFFFC', null, 0); newLine() }
                    // Anything written inside the element (a Kindle book may leave it open) still shows.
                    var inner = element.firstChild
                    while (inner != null) { walk(inner, pre); inner = inner.nextSibling }
                    return
                }
                val block = name in blocks
                if (block) newLine()
                val from = out.length
                val inPre = pre || name == "pre"
                var child = element.firstChild
                while (child != null) { walk(child, inPre); child = child.nextSibling }
                val mark = when (name) {
                    "b", "strong" -> Mark.Bold; "i", "em", "cite" -> Mark.Italic; "u" -> Mark.Underline; "s", "del" -> Mark.Strike
                    "sup" -> Mark.Sup; "sub" -> Mark.Sub; "code", "pre", "tt" -> Mark.Mono; "a" -> Mark.Link; "h1" -> Mark.Heading1; "h2" -> Mark.Heading2
                    "h3", "h4", "h5", "h6" -> Mark.Heading3; "blockquote" -> Mark.Quote; "li" -> Mark.ListItem; else -> null
                }
                if (mark != null && out.length > from) spans.add(Span(from, out.length, mark, element.getAttribute("href")))
                if (name == "td" || name == "th") space = true
                if (block) newLine()
            }
            walk(document.documentElement, false)
            return SectionText(out.toString(), nodes.toTypedArray(), offsets.toIntArray(), spans, pictures, order, anchors)
        }
    }
}
