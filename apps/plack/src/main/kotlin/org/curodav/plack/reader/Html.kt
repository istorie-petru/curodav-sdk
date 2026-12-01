package org.curodav.plack.reader

import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * A forgiving reader for the loose HTML inside Kindle books and broken EPUB pages: it never fails, ignores closing tags
 * that match nothing, and treats `</body>` and `</html>` as nothing, so text that follows them stays on the page.
 */
object Html {
    private val void = setOf("br", "img", "hr", "meta", "link", "input", "area", "base", "col", "embed", "source", "wbr", "image-void", "mbp:pagebreak")
    private val blocks = setOf("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "table", "blockquote", "pre", "section", "hr")
    private val name = Regex("[A-Za-z_][A-Za-z0-9_.:-]*")
    private val attribute = Regex("([^\\s=/>\"']+)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+)))?")
    private val entity = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[A-Za-z]{2,8});")
    private val named = mapOf("amp" to 38, "lt" to 60, "gt" to 62, "quot" to 34, "apos" to 39)

    fun decode(text: String): String = if ('&' !in text) text else entity.replace(text) { m ->
        val body = m.groupValues[1]
        val code = when {
            body.startsWith("#x") || body.startsWith("#X") -> body.substring(2).toIntOrNull(16)
            body.startsWith("#") -> body.substring(1).toIntOrNull()
            else -> named[body] ?: Epub.named[body]
        }
        if (code != null && Character.isValidCodePoint(code) && code > 0) String(Character.toChars(code)) else m.value
    }

    fun parse(source: String): Document {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val html = document.createElement("html")
        document.appendChild(html)
        val body = document.createElement("body")
        html.appendChild(body)
        val open = ArrayList<Element>().apply { add(body) }
        var i = 0
        fun text(raw: String) { if (raw.isNotEmpty()) open.last().appendChild(document.createTextNode(decode(raw))) }
        fun skipTo(end: String, from: Int) = source.indexOf(end, from).let { if (it < 0) source.length else it + end.length }
        while (i < source.length) {
            val lt = source.indexOf('<', i)
            if (lt < 0) { text(source.substring(i)); break }
            text(source.substring(i, lt))
            val next = source.getOrNull(lt + 1)
            if (source.startsWith("<!--", lt)) { i = skipTo("-->", lt + 4); continue }
            if (next == '!' || next == '?') { i = skipTo(">", lt + 2); continue }
            if (next == null || !(next.isLetter() || next == '/')) { text("<"); i = lt + 1; continue }
            var end = lt + 1
            var quote: Char? = null
            while (end < source.length) {
                val c = source[end]
                if (quote != null) { if (c == quote) quote = null }
                else if (c == '>') break
                else if ((c == '"' || c == '\'') && source[end - 1] == '=') quote = c
                else if (c == '<') break
                end++
            }
            val inside = source.substring(lt + 1, end)
            i = if (end < source.length && source[end] == '>') end + 1 else end
            if (inside.startsWith("/")) {
                val tag = inside.substring(1).trim().lowercase()
                if (tag == "body" || tag == "html" || tag == "head") continue
                val at = open.indexOfLast { it.tagName == tag }
                if (at > 0) while (open.size > at) open.removeAt(open.lastIndex)
                continue
            }
            val tag = name.find(inside)?.takeIf { it.range.first == 0 }?.value?.lowercase() ?: continue
            if (tag == "html" || tag == "body") continue
            if (tag == "head" || tag == "script" || tag == "style") {
                if (!inside.endsWith("/")) i = source.indexOf("</$tag", i, ignoreCase = true).let { if (it < 0) i else skipTo(">", it) }
                continue
            }
            if (tag in blocks && open.last().tagName == "p") open.removeAt(open.lastIndex)
            if (tag == "li" && open.last().tagName == "li") open.removeAt(open.lastIndex)
            val element = document.createElement(tag)
            for (m in attribute.findAll(inside.substring(tag.length))) {
                val key = m.groupValues[1].lowercase()
                if (name.matches(key)) element.setAttribute(key, decode(m.groupValues[2] + m.groupValues[3] + m.groupValues[4]))
            }
            open.last().appendChild(element)
            // Very deep nesting only comes from broken files; stop going deeper so later steps cannot overflow.
            if (tag !in void && !inside.endsWith("/") && open.size < 200) open.add(element)
        }
        return document
    }

    fun firstElement(node: Node, tag: String): Element? = (node as? Document)?.documentElement?.getElementsByTagName(tag)?.item(0) as? Element
}
