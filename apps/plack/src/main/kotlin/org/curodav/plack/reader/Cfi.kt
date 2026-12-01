package org.curodav.plack.reader

import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * EPUB places written the way the web reader (foliate-js `epubcfi.js`) writes them, so a highlight or reading place made
 * here opens there and the reverse. Children are counted as [text, element, text, element, ..., text]: elements get even
 * numbers, the text between them (several nodes merged) odd ones.
 */
object Cfi {
    /** A place inside one section: the DOM text node (or an element) and the character offset in it. */
    data class Place(val node: Node, val offset: Int)

    data class Step(val index: Int, val id: String? = null)

    /** `epubcfi(<spine steps>!<start>[,end])` taken apart; `start` and `end` are paths from the section's root element. */
    data class Parsed(val spineIndex: Int, val start: Path, val end: Path?)

    data class Path(val steps: List<Step>, val offset: Int)

    private fun isText(n: Node) = n.nodeType == Node.TEXT_NODE || n.nodeType == Node.CDATA_SECTION_NODE
    private fun isElement(n: Node) = n.nodeType == Node.ELEMENT_NODE

    /** The numbered children of `parent`: slot i holds an element, a run of text nodes, or nothing. */
    fun slots(parent: Node): List<List<Node>> {
        val out = mutableListOf<MutableList<Node>>()
        var lastWasElement = true
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (isElement(child)) {
                if (lastWasElement) out.add(mutableListOf())
                out.add(mutableListOf(child))
                lastWasElement = true
            } else if (isText(child)) {
                if (lastWasElement) out.add(mutableListOf(child)) else out.last().add(child)
                lastWasElement = false
            }
        }
        if (lastWasElement) out.add(mutableListOf())
        // Slot 0 is the virtual place before the first child.
        return listOf(emptyList<Node>()) + out
    }

    private fun id(n: Node) = (n as? Element)?.getAttribute("id")?.takeIf { it.isNotEmpty() }

    private fun escape(id: String) = id.replace(Regex("[\\^\\[\\](),;=]"), "^$0")

    private fun pathOf(place: Place): Path {
        val root = place.node.ownerDocument.documentElement
        val steps = ArrayDeque<Step>()
        var node = place.node
        var offset = place.offset
        while (node !== root) {
            val parent = node.parentNode ?: break
            val slots = slots(parent)
            val index = slots.indexOfFirst { slot -> slot.any { it === node } }
            if (isText(node) && node === place.node) offset += slots[index].takeWhile { it !== node }.sumOf { it.nodeValue.length }
            steps.addFirst(Step(index, id(node)))
            node = parent
        }
        return Path(steps.toList(), offset)
    }

    private fun write(steps: List<Step>) = steps.joinToString("") { "/${it.index}" + (it.id?.let { i -> "[${escape(i)}]" } ?: "") }

    private fun write(path: Path) = write(path.steps) + ":${path.offset}"

    /** The CFI of a point, or of a range when `end` is given. `spine` is the section's own part, such as `/6/4[ch1]`. */
    fun write(spine: String, start: Place, end: Place? = null): String {
        val a = pathOf(start)
        if (end == null) return "epubcfi($spine!${write(a)})"
        val b = pathOf(end)
        var shared = 0
        while (shared < a.steps.size - 1 && shared < b.steps.size - 1 && a.steps[shared].index == b.steps[shared].index) shared++
        val tail = { p: Path -> write(Path(p.steps.drop(shared), p.offset)) }
        return "epubcfi($spine!${write(a.steps.take(shared))},${tail(a)},${tail(b)})"
    }

    private data class Segment(val steps: MutableList<Step> = mutableListOf(), var offset: Int = 0)

    fun parse(cfi: String): Parsed? {
        if (!cfi.startsWith("epubcfi(") || !cfi.endsWith(")")) return null
        val body = cfi.substring(8, cfi.length - 1)
        // parts[comma][indirection]
        val parts = mutableListOf(mutableListOf(Segment()))
        var i = 0
        fun number(): Int {
            val from = i
            while (i < body.length && body[i].isDigit()) i++
            return body.substring(from, i).toIntOrNull() ?: 0
        }
        while (i < body.length) {
            val segment = parts.last().last()
            when (body[i++]) {
                '/' -> segment.steps.add(Step(number()))
                ':' -> segment.offset = number()
                '!' -> parts.last().add(Segment())
                ',' -> parts.add(mutableListOf(Segment()))
                '[' -> {
                    val text = StringBuilder()
                    while (i < body.length && body[i] != ']') { if (body[i] == '^') i++; if (i < body.length) text.append(body[i++]) }
                    i++
                    val last = segment.steps.lastOrNull()
                    if (last != null) segment.steps[segment.steps.lastIndex] = last.copy(id = text.toString().substringBefore(';'))
                }
                '~', '@' -> while (i < body.length && (body[i].isDigit() || body[i] == '.' || body[i] == ':')) i++
            }
        }
        val parent = parts[0]
        val spine = parent[0].steps.lastOrNull() ?: return null
        val spineIndex = spine.index / 2 - 1
        fun full(tail: List<Segment>?): Path {
            // Everything after "!" is the path in the section; a range's tail continues the shared parent.
            val head = if (parent.size > 1) parent.last() else Segment()
            if (tail == null) return Path(head.steps, head.offset)
            val rest = tail.last()
            return if (tail.size > 1) Path(rest.steps, rest.offset) else Path(head.steps + rest.steps, rest.offset)
        }
        if (spineIndex < 0) return null
        return if (parts.size >= 3) Parsed(spineIndex, full(parts[1]), full(parts[2])) else Parsed(spineIndex, full(null), null)
    }

    /** The DOM place a path names in `root`'s document, or null when the document does not have it. */
    fun resolve(root: Element, path: Path): Place? {
        var node: Node = root
        for ((n, step) in path.steps.withIndex()) {
            val slots = slots(node)
            val slot = slots.getOrNull(step.index) ?: return null
            if (n == path.steps.lastIndex && step.index % 2 == 1) {
                var left = path.offset
                for (text in slot) {
                    if (left <= text.nodeValue.length) return Place(text, left)
                    left -= text.nodeValue.length
                }
                return Place(node, 0)
            }
            node = slot.firstOrNull() ?: return Place(node, 0)
        }
        return Place(node, path.offset)
    }
}
