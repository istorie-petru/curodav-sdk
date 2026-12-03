package org.curodav.mini.notes.data

import java.time.LocalDate
import java.time.temporal.IsoFields
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** What can be read out of a note's blocks without the editor. */
object Blocks {
    private val tags = Regex("<[^>]*>")
    private val marker = Regex("<sup\\b[^>]*cdx-footnote-ref[^>]*>.*?</sup>", RegexOption.DOT_MATCHES_ALL)
    private val attribute = Regex("([\\w-]+)=\"([^\"]*)\"")

    fun unescape(s: String) = s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&amp;", "&")

    private fun JsonElement?.text() = (this as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun strings(element: JsonElement, out: MutableList<String>, key: String) {
        when (element) {
            is JsonObject -> element.forEach { (k, v) -> if (k !in setOf("type", "color", "style", "language", "images", "id", "meta", "align")) strings(v, out, k) }
            is JsonArray -> element.forEach { strings(it, out, key) }
            is JsonPrimitive -> if (element.isString && element.content.isNotBlank()) out.add(element.content)
        }
    }

    fun plain(html: String) = unescape(html.replace(marker, "").replace(Regex("<br\\s*/?>"), " ").replace(tags, "")).trim()

    /** The note's words, block by block, endnote texts included, for search. */
    fun text(blocks: JsonArray): String {
        val found = mutableListOf<String>()
        blocks.forEach { block -> (block as? JsonObject)?.get("data")?.let { strings(it, found, "") } }
        val notes = found.flatMap { s -> marker.findAll(s).mapNotNull { m -> attribute.findAll(m.value).firstOrNull { it.groupValues[1] == "data-note" }?.groupValues?.get(2) } }
        return (found.map(::plain) + notes.map { plain(unescape(it)) }).filter { it.isNotBlank() }.joinToString("\n")
    }

    fun firstLine(blocks: JsonArray, limit: Int = 110, title: String = ""): String {
        val lines = text(blocks).lineSequence().toList()
        // A note that opens with its own title as a heading is previewed by what follows.
        val skip = if (title.isNotBlank() && lines.firstOrNull()?.trim().equals(title.trim(), true)) 1 else 0
        return lines.drop(skip).firstOrNull { it.isNotBlank() }.orEmpty().take(limit)
    }

    /** Whether anything has been written. */
    fun isEmpty(blocks: JsonArray) = text(blocks).isBlank() && blocks.none { (it as? JsonObject)?.get("type").text() in setOf("image", "table", "delimiter") }

    private fun attributes(tag: String) = attribute.findAll(tag).associate { it.groupValues[1] to it.groupValues[2] }

    /**
     * Takes the server's written citations into the phone's text: each marker still waiting here is replaced by the
     * server's finished one with the same id. Nothing else of the phone's text changes.
     */
    fun patchCitations(local: JsonArray, server: JsonArray): JsonArray {
        val finished = HashMap<String, String>()
        fun collect(e: JsonElement) {
            when (e) {
                is JsonObject -> e.values.forEach(::collect)
                is JsonArray -> e.forEach(::collect)
                is JsonPrimitive -> if (e.isString) marker.findAll(e.content).forEach { m -> val a = attributes(m.value); if ("data-cite" !in a) a["data-note-id"]?.let { finished[it] = m.value } }
            }
        }
        collect(server)
        fun patch(e: JsonElement): JsonElement = when (e) {
            is JsonObject -> JsonObject(e.mapValues { patch(it.value) })
            is JsonArray -> JsonArray(e.map(::patch))
            is JsonPrimitive -> if (e.isString && "data-cite" in e.content) JsonPrimitive(marker.replace(e.content) { m ->
                val a = attributes(m.value)
                if ("data-cite" in a) finished[a["data-note-id"]] ?: m.value else m.value
            }) else e
        }
        return patch(local) as JsonArray
    }

    /** Paragraph blocks for text shared from another app. */
    fun paragraphs(text: String): List<JsonObject> = text.trim().split(Regex("\\n\\s*\\n")).filter { it.isNotBlank() }.map { part ->
        val html = part.trim().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace(Regex("https?://[^\\s<]+")) { "<a href=\"${it.value.replace("\"", "%22")}\">${it.value}</a>" }.replace("\n", "<br>")
        buildJsonObject { put("type", "paragraph"); put("data", buildJsonObject { put("text", html) }) }
    }

    fun picture(src: String): JsonObject = buildJsonObject {
        put("type", "image")
        put("data", buildJsonObject {
            put("images", JsonArray(listOf(buildJsonObject { put("src", src); put("alt", "") })))
            put("columns", 1); put("width", 100); put("caption", ""); put("credit", ""); put("numbered", false)
        })
    }

    /** The note as Markdown, for sharing: structure and links kept, colours and layout left out. */
    fun markdown(title: String, blocks: JsonArray): String {
        val notes = mutableListOf<String>()
        fun inline(html: String): String {
            var s = marker.replace(html) { m -> notes.add(plain(unescape(attributes(m.value)["data-note"].orEmpty()))); "[^${notes.size}]" }
            s = s.replace(Regex("<(b|strong)\\b[^>]*>(.*?)</\\1>"), "**$2**").replace(Regex("<(i|em)\\b[^>]*>(.*?)</\\1>"), "*$2*")
                .replace(Regex("<code\\b[^>]*>(.*?)</code>"), "`$1`").replace(Regex("<a\\b[^>]*?href=\"([^\"]*)\"[^>]*>(.*?)</a>"), "[$2]($1)")
                .replace(Regex("<br\\s*/?>"), "  \n")
            return unescape(s.replace(tags, ""))
        }
        val out = StringBuilder("# $title\n")
        for (block in blocks.filterIsInstance<JsonObject>()) {
            val data = block["data"] as? JsonObject ?: continue
            fun get(key: String) = data[key].text()
            fun list(items: JsonElement?, depth: Int, ordered: Boolean, check: Boolean) {
                (items as? JsonArray)?.filterIsInstance<JsonObject>()?.forEachIndexed { i, item ->
                    val box = if (check) if (((item["meta"] as? JsonObject)?.get("checked") as? JsonPrimitive)?.content == "true") "[x] " else "[ ] " else ""
                    out.append("  ".repeat(depth)).append(if (ordered) "${i + 1}. " else "- ").append(box).append(inline(item["content"].text())).append('\n')
                    list(item["items"], depth + 1, ordered, check)
                }
            }
            out.append('\n')
            when (block["type"].text()) {
                "header" -> out.append("#".repeat((get("level").toIntOrNull() ?: 2).coerceIn(1, 5) + 1)).append(' ').append(inline(get("text"))).append('\n')
                "paragraph" -> out.append(inline(get("text"))).append('\n')
                "list" -> list(data["items"], 0, get("style") == "ordered", get("style") == "checklist")
                "quote" -> { out.append("> ").append(inline(get("text"))).append('\n'); if (get("caption").isNotBlank()) out.append("> (").append(inline(get("caption"))).append(")\n") }
                "callout" -> out.append("> **").append(inline(get("title").ifBlank { get("type") })).append("**\n> ").append(inline(get("message"))).append('\n')
                "code" -> out.append("```").append(get("language")).append('\n').append(get("code")).append("\n```\n")
                "delimiter" -> out.append("---\n")
                "image" -> (data["images"] as? JsonArray)?.filterIsInstance<JsonObject>()?.forEach { out.append("![").append(it["alt"].text()).append("](").append(it["src"].text()).append(")\n") }
                "timeline" -> (data["items"] as? JsonArray)?.filterIsInstance<JsonObject>()?.forEach { out.append("- ").append(it["date"].text()).append(' ').append(inline(it["title"].text())).append(": ").append(inline(it["description"].text())).append('\n') }
                "table" -> (data["content"] as? JsonArray)?.forEachIndexed { r, row ->
                    val cells = (row as JsonArray).map { inline(it.text()).replace("|", "\\|") }
                    out.append("| ").append(cells.joinToString(" | ")).append(" |\n")
                    if (r == 0) out.append("|").append(cells.joinToString("|") { "---" }).append("|\n")
                }
                else -> out.append(inline(get("text"))).append('\n')
            }
        }
        notes.forEachIndexed { i, n -> out.append("\n[^").append(i + 1).append("]: ").append(n) }
        return out.toString().trim() + "\n"
    }
}

/** ISO weeks, named as the server names journal weeks: `2026-48`. */
object Weeks {
    fun key(day: LocalDate): String = "%d-%02d".format(day.get(IsoFields.WEEK_BASED_YEAR), day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
    fun count(year: Int): Int = LocalDate.of(year, 12, 28).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    fun monday(year: Int, week: Int): LocalDate = LocalDate.of(year, 1, 4).with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, week.toLong()).with(java.time.DayOfWeek.MONDAY)
    fun year(key: String) = key.substringBefore('-').toIntOrNull() ?: 0
    fun number(key: String) = key.substringAfter('-').toIntOrNull() ?: 0

    /** The journal card shows from Friday to Sunday. */
    fun ending(day: LocalDate) = day.dayOfWeek.value >= 5
}

/** Search that ignores case and the accents of Romanian and other languages. */
object Search {
    private val accents = Regex("\\p{Mn}+")
    fun fold(text: String) = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(accents, "")
    fun words(query: String) = fold(query).split(' ').filter { it.isNotBlank() }
    fun matches(folded: String, words: List<String>) = words.all { it in folded }
}
