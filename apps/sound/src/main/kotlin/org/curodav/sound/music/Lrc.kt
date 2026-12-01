package org.curodav.sound.music

/** Synced lyrics in the LRC form, with word times (`<mm:ss.xx>`) when the file has them, and the simple TTML form. */
object Lrc {
    data class Word(val at: Long, val text: String)
    data class Line(val at: Long, val text: String, val words: List<Word> = emptyList())

    private val stamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val inner = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")
    private val offsetTag = Regex("\\[offset:\\s*([+-]?\\d+)]", RegexOption.IGNORE_CASE)

    private fun time(m: MatchResult) = m.groupValues[1].toLong() * 60_000 + m.groupValues[2].toLong() * 1000 +
        m.groupValues[3].let { if (it.isEmpty()) 0L else it.padEnd(3, '0').toLong() }

    fun parse(text: String): List<Line> {
        if (text.trimStart().startsWith("<")) return ttml(text)
        // A positive offset in the file means the words come sooner.
        val shift = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        return text.lineSequence().flatMap { raw ->
            val stamps = mutableListOf<MatchResult>()
            var at = 0
            while (true) { val m = stamp.find(raw, at)?.takeIf { it.range.first == at } ?: break; stamps.add(m); at = m.range.last + 1 }
            if (stamps.isEmpty()) return@flatMap emptySequence<Line>()
            val rest = raw.substring(at)
            val marks = inner.findAll(rest).toList()
            val words = marks.mapIndexedNotNull { i, m ->
                val word = rest.substring(m.range.last + 1, marks.getOrNull(i + 1)?.range?.first ?: rest.length)
                if (word.isBlank()) null else Word(time(m) - shift, word)
            }
            val plain = inner.replace(rest, "").replace(Regex(" {2,}"), " ").trim()
            stamps.asSequence().map { Line((time(it) - shift).coerceAtLeast(0), plain, if (stamps.size == 1) words else emptyList()) }
        }.sortedBy { it.at }.toList()
    }

    private val element = Regex("(?s)<(p|span)\\b[^>]*?\\bbegin=\"([^\"]+)\"[^>]*>(.*?)</\\1>")

    private fun clock(value: String): Long = value.removeSuffix("s").split(':').fold(0.0) { all, part -> all * 60 + (part.toDoubleOrNull() ?: 0.0) }.let { (it * 1000).toLong() }

    private fun clean(s: String) = s.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&apos;", "'").replace("&quot;", "\"")

    private fun ttml(text: String): List<Line> = Regex("(?s)<p\\b[^>]*?\\bbegin=\"([^\"]+)\"[^>]*>(.*?)</p>").findAll(text).map { p ->
        val words = element.findAll(p.groupValues[2]).filter { it.groupValues[1] == "span" }.map { Word(clock(it.groupValues[2]), clean(it.groupValues[3]) + " ") }.toList()
        Line(clock(p.groupValues[1]), clean(p.groupValues[2]).trim().replace(Regex("\\s+"), " "), words)
    }.toList().sortedBy { it.at }

    /** The line being sung at `at`, or -1 before the first. */
    fun current(lines: List<Line>, at: Long): Int = lines.indexOfLast { it.at <= at }
}
