package org.curodav.mini.tasks.data

import org.curodav.sdk.ReminderSettings
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What a reminder is about; each kind is its own notification channel on the phone. */
enum class ReminderKind { Event, Task, Digest, Habit, Overdue, Block }

/** One reminder to show at `at`. The key is stable, so planning again never shows the same one twice. */
data class Planned(val key: String, val at: LocalDateTime, val kind: ReminderKind, val title: String, val body: String, val uid: String = "",
                   val lines: List<String> = emptyList(), val place: String = "")

/**
 * The phone's own reminders, worked out from the data it keeps offline and the web's reminder settings: events at
 * their reminder offsets (or `lead` minutes before), timed tasks when due, a morning digest, habits at their own
 * time, one evening line about overdue tasks, and the start of sleep and leisure time. Nothing falls in the quiet hours.
 */
object Reminders {
    const val OVERDUE_HOUR = 19

    fun plan(data: Data, settings: ReminderSettings, now: LocalDateTime, lead: Int = 10, hours: Long = 48): List<Planned> {
        val until = now.plusHours(hours)
        val on = settings.types.toSet()
        val out = mutableListOf<Planned>()
        val today = now.toLocalDate()
        val openTasks = data.tasks.filter { !it.finished }
        if ("events" in on) data.events.filter { !it.all_day }.forEach { e ->
            val day = Dates.date(e.start_at) ?: return@forEach
            val time = Dates.time(e.start_at) ?: return@forEach
            val start = day.atTime(time)
            val end = Dates.time(e.end_at)
            (e.reminders.filter { it in 0..7 * 24 * 60 }.ifEmpty { listOf(lead) }).forEach { minutes ->
                val at = start.minusMinutes(minutes.toLong())
                val body = buildString {
                    append(if (minutes == 0) "Now" else if (minutes < 60) "In $minutes min, at ${Dates.clock(time)}" else "At ${Dates.clock(time)}, ${Dates.day(day, at.toLocalDate())}")
                    if (end != null && minutes == 0) append(", until ${Dates.clock(end)}")
                    if (e.location.isNotBlank()) append(" · ${e.location}")
                }
                out += Planned("event:${e.uid}:$start:$minutes", at, ReminderKind.Event, e.title.ifBlank { "Event" }, body, e.uid, place = e.location)
            }
        }
        if ("tasks" in on) openTasks.forEach { t ->
            val day = Dates.date(t.due_at) ?: return@forEach
            val time = Dates.time(t.due_at) ?: return@forEach
            out += Planned("task:${t.uid}:${t.due_at}", day.atTime(time), ReminderKind.Task, t.title.ifBlank { "Task" }, "Due at ${Dates.clock(time)}", t.uid)
        }
        if ("tasks" in on || "habits" in on) {
            val digest = Dates.time("2000-01-01T" + settings.digest_time.take(5)) ?: LocalTime.of(8, 0)
            listOf(today, today.plusDays(1)).forEach { day ->
                val events = Agenda.eventsOn(data.events, day)
                val tasks = if ("tasks" in on) Agenda.tasksOn(openTasks, day) else emptyList()
                val habits = if ("habits" in on && day == today) data.habits.filter { it.due_today && !it.done_today && !it.paused_today && !it.is_avoid } else emptyList()
                val parts = listOfNotNull(events.size.takeIf { it > 0 }?.let { counted(it, "event") }, tasks.size.takeIf { it > 0 }?.let { counted(it, "task") },
                    habits.size.takeIf { it > 0 }?.let { counted(it, "habit") })
                if (parts.isNotEmpty()) out += Planned("digest:$day", day.atTime(digest), ReminderKind.Digest, "Today: " + parts.joinToString(", "), "Tap to open the agenda",
                    lines = events.map { e -> (Dates.time(e.start_at)?.let { Dates.clock(it) + "  " } ?: "") + e.title } + tasks.map { "☐  " + it.title } + habits.map { "↻  " + it.title })
            }
        }
        if ("habits" in on) data.habits.filter { it.due_today && !it.done_today && !it.paused_today && !it.is_avoid }.forEach { h ->
            val time = Dates.time("2000-01-01T" + (h.reminder_time ?: return@forEach).take(5)) ?: return@forEach
            val day = Dates.date(h.today) ?: today
            out += Planned("habit:${h.uid}:$day", day.atTime(time), ReminderKind.Habit, h.title.ifBlank { "Habit" },
                if (h.is_quantity) "Today: ${fmt(h.today_value)} of ${fmt(h.target)} ${h.unit}".trim() else "Not done yet today", h.uid)
        }
        if ("tasks" in on) {
            val late = Agenda.overdue(openTasks, today)
            if (late.isNotEmpty()) out += Planned("overdue:$today", today.atTime(OVERDUE_HOUR, 0), ReminderKind.Overdue,
                if (late.size == 1) "1 overdue task" else "${late.size} overdue tasks", late.take(3).joinToString(", ") { it.title }, lines = late.map { it.title })
        }
        if ("blocks" in on) listOf(today, today.plusDays(1)).forEach { day ->
            val weekday = day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
            data.blocks.filter { weekday in it.days && it.start_time.isNotBlank() && it.start_time != "00:00" }.forEach { b ->
                val start = Dates.time("2000-01-01T" + b.start_time.take(5)) ?: return@forEach
                val sleep = b.kind == "sleep"
                out += Planned("block:${b.uid}:$day", day.atTime(start), ReminderKind.Block, b.label.trim().ifBlank { if (sleep) "Wind-down time" else "Leisure time" },
                    (if (sleep) "Sleep time starts now. Rest well." else "Your leisure time starts now. Enjoy it.") +
                        (Dates.time("2000-01-01T" + b.end_time.take(5))?.let { " Until ${Dates.clock(it)}." } ?: ""), b.uid)
            }
        }
        return out.filter { it.at > now && it.at <= until && !quiet(it.at.toLocalTime(), settings) }.sortedBy { it.at }
    }

    fun quiet(time: LocalTime, settings: ReminderSettings): Boolean {
        val start = Dates.time("2000-01-01T" + settings.quiet_start.take(5)) ?: return false
        val end = Dates.time("2000-01-01T" + settings.quiet_end.take(5)) ?: return false
        if (start == end) return false
        return if (start < end) time >= start && time < end else time >= start || time < end
    }

    private fun counted(n: Int, word: String) = "$n $word" + if (n == 1) "" else "s"
    private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else "%.1f".format(v)

    /** The types this app makes, as told to the server so phone browsers stop getting them. */
    fun handled(settings: ReminderSettings) = settings.types.filter { it in setOf("events", "tasks", "habits", "blocks") }
}
