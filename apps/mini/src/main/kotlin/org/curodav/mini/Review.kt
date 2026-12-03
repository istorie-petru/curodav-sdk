/** Mini Rundown: the year (or month) of tasks, events, habits and notes as a keepsake PDF, counted on the phone. */
package org.curodav.mini

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import org.curodav.design.CurodavWrappedScreen
import org.curodav.design.WrapChart
import org.curodav.design.WrapFigure
import org.curodav.design.WrapMoment
import org.curodav.design.WrapRow
import org.curodav.design.Wrapped
import org.curodav.mini.notes.data.Blocks
import org.curodav.mini.notes.data.Note
import org.curodav.mini.tasks.data.Agenda
import org.curodav.mini.tasks.data.Dates
import org.curodav.sdk.Connection
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.EventItem
import org.curodav.sdk.Habit
import org.curodav.sdk.TaskItem
import org.curodav.sdk.events

@Composable
fun MiniReview(connection: Connection, tasks: List<TaskItem>, known: List<EventItem>, habits: List<Habit>, notes: Collection<Note>, close: () -> Unit) {
    var period by rememberSaveable { mutableStateOf("year") }
    val today = LocalDate.now()
    val from = if (period == "year") today.withDayOfYear(1) else today.withDayOfMonth(1)
    // The phone keeps only a few months of events, so the whole period is asked for; offline, what it keeps is counted.
    val events by produceState<List<EventItem>?>(null, period) {
        value = null
        val client = CurodavClient(connection)
        value = try { client.events(from.toString(), today.toString()) }
        catch (e: Exception) { if (e is CancellationException) throw e; known }
        finally { client.close() }
    }
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val wrapped = androidx.compose.runtime.remember(events, tasks, habits, notes, period) {
        events?.let { miniWrapped(tasks, it, habits, notes, from, today, if (period == "year") "${today.year}" else month, period == "year") }
    }
    CurodavWrappedScreen("Mini Rundown", listOf("year" to "${today.year}", "month" to month), period, { period = it }, wrapped, events != null, close)
}

private fun n(value: Int) = "%,d".format(Locale.ENGLISH, value)
private fun count(value: Int, one: String) = if (value == 1) "1 $one" else "${n(value)} ${one}s"

private fun miniWrapped(tasks: List<TaskItem>, events: List<EventItem>, habits: List<Habit>, notes: Collection<Note>,
                        from: LocalDate, today: LocalDate, period: String, byMonth: Boolean): Wrapped? {
    fun inside(text: String?) = Dates.date(text)?.let { it >= from && it <= today } == true
    val done = tasks.filter { it.status == "done" && inside(it.completed_at ?: it.updated_at) }
    val been = events.filter { inside(it.start_at) }
    val written = notes.filter { !it.meta.template && inside(it.meta.created_at) }
    val streak = habits.filter { !it.is_avoid }.maxByOrNull { it.current_streak }?.takeIf { it.current_streak > 1 }
    if (done.isEmpty() && been.isEmpty() && written.isEmpty() && streak == null) return null
    val dates = done.mapNotNull { Dates.date(it.completed_at ?: it.updated_at) }
    val weekdays = dates.groupingBy { it.dayOfWeek }.eachCount().entries.sortedByDescending { it.value }
    val months = dates.groupingBy { it.month }.eachCount().entries.sortedByDescending { it.value }
    val tags = done.flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
    val minutes = been.filter { !it.all_day }.sumOf { e -> Dates.date(e.start_at)?.let { day -> Agenda.minutes(e, day) }?.let { it.last - it.first } ?: 0 }
    val words = written.map { note -> note to Blocks.text(note.blocks).split(Regex("\\s+")).count { it.isNotBlank() } }
    val total = words.sumOf { it.second }
    val weekend = dates.count { it.dayOfWeek.value >= 6 }
    fun day(d: java.time.DayOfWeek) = d.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val (persona, why) = when {
        dates.size >= 5 && weekend * 20 >= dates.size * 7 -> "The Weekend Warrior" to "${weekend * 100 / dates.size}% of your ticks landed on Saturday or Sunday. Rest is for other people."
        weekdays.firstOrNull()?.key == java.time.DayOfWeek.MONDAY && dates.size >= 5 -> "The Monday Slayer" to "Mondays are your best day. We are as surprised as you are."
        written.size > done.size -> "The Scribe" to "More notes written than boxes ticked. Thinking counts too."
        streak != null && streak.current_streak >= 30 -> "The Unbroken" to "${streak.title}: ${streak.current_streak} and still going."
        else -> "The Steady Hand" to "No drama, no panic. Things simply got done."
    }
    val longest = words.maxByOrNull { it.second }?.takeIf { it.second > 0 }
    return Wrapped(
        product = "Mini Rundown", period = period, color = 0xFF0B6B39.toInt(),
        headline = if (done.isNotEmpty()) WrapFigure(n(done.size), if (done.size == 1) "thing crossed off" else "things crossed off")
        else WrapFigure(n(been.size + written.size), "things on the record"),
        persona = persona, personaLine = why, numbersTitle = "Crossed Off",
        figures = listOf(
            WrapFigure(n(done.size), "tasks sent to the done pile"),
            WrapFigure(n(been.size), "events your calendar swallowed"),
            WrapFigure(n(minutes / 60), if (minutes / 60 == 1) "hour booked, give or take" else "hours booked, give or take"),
            WrapFigure(n(written.size), "notes saved from oblivion"),
            WrapFigure(n(total), "words you put somewhere safe"),
            WrapFigure(n(streak?.current_streak ?: 0), "your hottest habit streak"),
        ),
        moments = listOfNotNull(
            weekdays.firstOrNull()?.let { WrapMoment("Your power day", day(it.key), "${count(it.value, "task")} fell on it.") },
            streak?.let { WrapMoment("Still on fire", it.title, "${count(it.current_streak, it.streak_unit)} in a row. Your best is ${it.longest_streak}.") },
            longest?.let { WrapMoment("Your magnum opus", it.first.meta.title.ifBlank { "Untitled" }, "${count(it.second, "word")}, the longest thing you wrote.") },
        ),
        chartsTitle = "The Leaderboard",
        charts = listOf(
            WrapChart("Where the effort went", tags.take(5).map { WrapRow(it.key, count(it.value, "task"), it.value.toDouble()) }),
            WrapChart("Days that delivered", weekdays.take(5).map { WrapRow(day(it.key), count(it.value, "task"), it.value.toDouble()) }),
            WrapChart("Busiest months", if (byMonth) months.take(5).map { WrapRow(it.key.getDisplayName(TextStyle.FULL, Locale.ENGLISH), count(it.value, "task"), it.value.toDouble()) } else emptyList()),
        ),
        signOff = "$period: handled. The list never ends, but neither do you.",
    )
}
