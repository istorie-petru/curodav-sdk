package org.curodav.mini.tasks.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.curodav.sdk.SpaceInfo

/** What was understood from one typed line. */
data class Parsed(val title: String, val date: LocalDate? = null, val time: LocalTime? = null, val end: LocalTime? = null, val tags: List<String> = emptyList())

enum class Part { Date, Time, Tags }

/**
 * Reads a date, a time and #tags out of an English line such as "Call dentist fri 10". Anything in `ignored` stays in
 * the title, which is how a wrong guess is taken back. With `spaces` given, only their tags are read, all from the
 * space of the first one, since the server makes no new tags; the rest stays in the title.
 */
object QuickAdd {
    private val weekdays = mapOf("mon" to 1, "monday" to 1, "tue" to 2, "tues" to 2, "tuesday" to 2, "wed" to 3, "wednesday" to 3, "thu" to 4, "thur" to 4, "thurs" to 4,
        "thursday" to 4, "fri" to 5, "friday" to 5, "sat" to 6, "saturday" to 6, "sun" to 7, "sunday" to 7)
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val MONTH = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t|tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    // "sat" and "sun" are words too; they count only after "on"/"next" or at the end of the line.
    private const val DAY = "(mon(?:day)?|tue(?:s|sday)?|wed(?:nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|saturday|sunday|sat(?=\\s*(?:$|#|\\d))|sun(?=\\s*(?:$|#|\\d)))"
    private const val EDGE = "(?<![\\w#])"
    // ".:" and not ":.": Android reads a class opening with "[:" as a named property.
    private const val CLOCK = "([01]?\\d|2[0-3])(?:[.:]([0-5]\\d))?\\s*(am|pm)?"

    private fun date(day: Int, month: Int, today: LocalDate): LocalDate? {
        val here = runCatching { LocalDate.of(today.year, month, day) }.getOrNull()
        if (here != null && here >= today) return here
        return runCatching { LocalDate.of(today.year + 1, month, day) }.getOrNull()
    }

    private fun time(hour: String, minute: String, half: String): LocalTime? {
        var h = hour.toInt()
        if (half.isNotEmpty()) { if (h !in 1..12) return null; h = h % 12 + if (half.equals("pm", true)) 12 else 0 }
        return LocalTime.of(h, minute.ifEmpty { "0" }.toInt())
    }

    fun parse(line: String, today: LocalDate = LocalDate.now(), ignored: Set<Part> = emptySet(), spaces: List<SpaceInfo>? = null): Parsed {
        var rest = line
        var date: LocalDate? = null
        var time: LocalTime? = null
        var end: LocalTime? = null
        var tags = emptyList<String>()
        // Where the date stood, so a bare hour right after it reads as the time.
        var after = -1

        fun take(pattern: String, use: (MatchResult) -> Boolean): Boolean {
            val match = Regex(pattern, RegexOption.IGNORE_CASE).findAll(rest).firstOrNull { use(it) } ?: return false
            after = match.range.first
            rest = rest.removeRange(match.range).let { it.substring(0, match.range.first) + " " + it.substring(match.range.first) }
            return true
        }

        if (Part.Tags !in ignored) {
            val found = Regex("(?<!\\S)#([\\p{L}\\d_/-]+)").findAll(rest).toList()
            var space: SpaceInfo? = null
            val taken = found.mapNotNull { match ->
                val typed = match.groupValues[1]
                if (spaces == null) return@mapNotNull match to typed
                val home = (space?.let { listOf(it) } ?: spaces).firstOrNull { s -> s.tags.any { it.equals(typed, true) } } ?: return@mapNotNull null
                space = home
                match to home.tags.first { it.equals(typed, true) }
            }
            tags = taken.map { it.second }.distinct()
            taken.reversed().forEach { rest = rest.removeRange(it.first.range) }
        }
        if (Part.Date !in ignored) {
            take("$EDGE(?:on |due )?(\\d{4})-(\\d{2})-(\\d{2})\\b") { m -> runCatching { date = LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.isSuccess } ||
                take("$EDGE(?:on |due )?(today|tonight|tomorrow|tmr)\\b") { m ->
                    date = if (m.groupValues[1].lowercase() in setOf("today", "tonight")) today else today.plusDays(1)
                    if (m.groupValues[1].equals("tonight", true) && Part.Time !in ignored) time = LocalTime.of(20, 0)
                    true
                } ||
                take("$EDGE(?:on |due )?(?:next )?week\\b") { date = today.plusWeeks(1); true } ||
                take("${EDGE}in (\\d{1,3}) (day|week|month)s?\\b") { m ->
                    val n = m.groupValues[1].toLong()
                    date = when (m.groupValues[2].lowercase()) { "day" -> today.plusDays(n); "week" -> today.plusWeeks(n); else -> today.plusMonths(n) }
                    true
                } ||
                take("$EDGE(?:on |due )?(\\d{1,2})(?:st|nd|rd|th)? $MONTH\\b") { m -> date = date(m.groupValues[1].toInt(), months.indexOf(m.groupValues[2].take(3).lowercase()) + 1, today); date != null } ||
                take("$EDGE(?:on |due )?$MONTH (\\d{1,2})(?:st|nd|rd|th)?\\b") { m -> date = date(m.groupValues[2].toInt(), months.indexOf(m.groupValues[1].take(3).lowercase()) + 1, today); date != null } ||
                take("$EDGE(?:on |due )?(\\d{1,2})/(\\d{1,2})(?![\\d/])") { m -> date = date(m.groupValues[1].toInt(), m.groupValues[2].toInt(), today); date != null } ||
                take("$EDGE(?:on |due |next )?$DAY\\b") { m ->
                    val wanted = DayOfWeek.of(weekdays.getValue(m.groupValues[1].lowercase()))
                    date = today.plusDays(((wanted.value - today.dayOfWeek.value + 6) % 7 + 1).toLong())
                    true
                }
        }
        if (Part.Time !in ignored) {
            val dateAt = if (date != null) after else -1
            val found = take("$EDGE(?:at |from )?$CLOCK\\s*(?:-|–|to )\\s*$CLOCK(?![\\w:])") { m ->
                val g = m.groupValues
                val clear = g[2].isNotEmpty() || g[3].isNotEmpty() || g[5].isNotEmpty() || g[6].isNotEmpty() || m.value.trim().startsWith("at ", true) || m.value.trim().startsWith("from ", true) ||
                    dateAt in 0..m.range.first && rest.substring(dateAt, m.range.first).isBlank()
                if (!clear) false else {
                    val from = time(g[1], g[2], g[3].ifEmpty { if (g[1].toInt() in 1..(g[4].toInt())) g[6] else "" }); val to = time(g[4], g[5], g[6])
                    if (from != null && to != null && to > from) { time = from; end = to; true } else false
                }
            } || take("${EDGE}at $CLOCK(?![\\w:])") { m -> time = time(m.groupValues[1], m.groupValues[2], m.groupValues[3]); time != null } ||
                take("$EDGE([01]?\\d|2[0-3]):([0-5]\\d)\\s*(am|pm)?(?!\\w)") { m -> time = time(m.groupValues[1], m.groupValues[2], m.groupValues[3]); time != null } ||
                take("$EDGE(1[0-2]|[1-9])\\s*(am|pm)\\b") { m -> time = time(m.groupValues[1], "", m.groupValues[2]); time != null }
            if (!found && dateAt >= 0) {
                val tail = rest.substring(dateAt.coerceAtMost(rest.length))
                Regex("^\\s+([01]?\\d|2[0-3])(?=\\s*$|\\s+#)").find(tail)?.let { m ->
                    time = LocalTime.of(m.groupValues[1].toInt(), 0)
                    rest = rest.substring(0, dateAt) + tail.removeRange(m.range)
                }
            }
        }
        if (time != null && date == null && Part.Date !in ignored) date = today
        return Parsed(rest.replace(Regex("\\s+"), " ").trim(), date, time, end, tags)
    }
}
