package org.curodav.mini.tasks.data

import java.time.LocalDate
import org.curodav.sdk.EventItem
import org.curodav.sdk.TaskItem

/** One day of the agenda: all-day events first, then by time. */
data class AgendaDay(val date: LocalDate, val events: List<EventItem>, val tasks: List<TaskItem>)

object Agenda {
    /** The days an event touches, both ends included. */
    fun span(event: EventItem): ClosedRange<LocalDate>? {
        val start = Dates.date(event.start_at) ?: return null
        var end = Dates.date(event.end_at) ?: start
        // A timed event ending at midnight does not touch the next day.
        if (!event.all_day && end > start && Dates.time(event.end_at)?.toSecondOfDay() == 0) end = end.minusDays(1)
        return start..maxOf(start, end)
    }

    fun eventsOn(events: List<EventItem>, day: LocalDate): List<EventItem> =
        events.filter { span(it)?.contains(day) == true }.sortedWith(compareBy({ !it.all_day }, { it.start_at }, { it.title }))

    fun tasksOn(tasks: List<TaskItem>, day: LocalDate): List<TaskItem> =
        tasks.filter { it.status != "archived" && Dates.date(it.due_at) == day }.sortedWith(compareBy({ it.finished }, { it.due_at }, { it.title }))

    fun overdue(tasks: List<TaskItem>, today: LocalDate): List<TaskItem> =
        tasks.filter { !it.finished && Dates.date(it.due_at)?.let { d -> d < today } == true }.sortedBy { it.due_at }

    /** Today, always, and the later days that hold something. */
    fun days(events: List<EventItem>, tasks: List<TaskItem>, from: LocalDate, count: Int): List<AgendaDay> =
        (0 until count).map { from.plusDays(it.toLong()) }.mapNotNull { day ->
            val e = eventsOn(events, day)
            val t = tasksOn(tasks, day)
            if (day == from || e.isNotEmpty() || t.isNotEmpty()) AgendaDay(day, e, t) else null
        }

    /** The minutes of `day` a timed event fills. */
    fun minutes(event: EventItem, day: LocalDate): IntRange? {
        if (event.all_day) return null
        val span = span(event) ?: return null
        if (day !in span) return null
        val start = Dates.time(event.start_at) ?: return null
        val from = if (day == span.start) start.toSecondOfDay() / 60 else 0
        val to = if (day == span.endInclusive) {
            val end = Dates.time(event.end_at)
            when { end == null -> from + 60; end.toSecondOfDay() == 0 && day != span.start -> 24 * 60; Dates.date(event.end_at)!! > day -> 24 * 60; else -> end.toSecondOfDay() / 60 }
        } else 24 * 60
        return from..maxOf(from, to).coerceAtMost(24 * 60)
    }
}
