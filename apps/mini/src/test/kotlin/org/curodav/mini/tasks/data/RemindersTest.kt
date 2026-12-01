package org.curodav.mini.tasks.data

import org.curodav.sdk.EventItem
import org.curodav.sdk.Habit
import org.curodav.sdk.ReminderSettings
import org.curodav.sdk.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class RemindersTest {
    private val day = LocalDate.of(2026, 12, 2)
    private val now = day.atTime(7, 0)
    private val all = ReminderSettings()

    private fun keys(data: Data, settings: ReminderSettings = all, at: LocalDateTime = now) = Reminders.plan(data, settings, at).map { it.key }

    @Test
    fun eventsUseTheirOwnOffsetsOrTheLead() {
        val data = Data(events = listOf(EventItem("a", "Dentist", start_at = "${day}T15:00", reminders = listOf(60, 10)), EventItem("b", "Call", start_at = "${day}T09:00")))
        val planned = Reminders.plan(data, all, now)
        assertEquals(listOf(day.atTime(8, 50), day.atTime(14, 0), day.atTime(14, 50)), planned.filter { it.kind == ReminderKind.Event }.map { it.at })
    }

    @Test
    fun timedTasksAtTheirTimeAndTheDigestCountsTheDay() {
        val data = Data(tasks = listOf(TaskItem("t", "Report", due_at = "${day}T11:30"), TaskItem("u", "Milk", due_at = "$day"), TaskItem("d", "Old", due_at = "$day", status = "done")),
            habits = listOf(Habit("h", "Run", due_today = true, today = "$day", reminder_time = "18:00")))
        val planned = Reminders.plan(data, all, now)
        assertEquals(listOf("digest:$day", "task:t:${day}T11:30", "habit:h:$day"), planned.map { it.key })
        assertEquals("Today: 2 tasks, 1 habit", planned.first().title)
    }

    @Test
    fun overdueIsOneLineInTheEvening() {
        val data = Data(tasks = listOf(TaskItem("a", "A", due_at = "${day.minusDays(2)}"), TaskItem("b", "B", due_at = "${day.minusDays(1)}")))
        val overdue = Reminders.plan(data, all, now).single { it.kind == ReminderKind.Overdue }
        assertEquals("2 overdue tasks", overdue.title)
        assertEquals(day.atTime(19, 0), overdue.at)
    }

    @Test
    fun typesOffAndQuietHoursKeepItQuiet() {
        val data = Data(events = listOf(EventItem("a", "Late", start_at = "${day}T23:30", reminders = listOf(0))), tasks = listOf(TaskItem("t", "T", due_at = "${day}T12:00")))
        assertEquals(listOf("event:a:${day}T23:30:0"), keys(data, all.copy(types = listOf("events"))))
        assertTrue(keys(data, all.copy(types = listOf("events"), quiet_start = "22:00", quiet_end = "07:00")).isEmpty())
    }

    @Test
    fun onlyWhatIsAheadWithinTheWindow() {
        val data = Data(tasks = listOf(TaskItem("past", "P", due_at = "${day}T06:00"), TaskItem("far", "F", due_at = "${day.plusDays(5)}T10:00")))
        assertEquals(emptyList<String>(), keys(data, all.copy(types = listOf("tasks"))).filter { it.startsWith("task") })
    }

    @Test
    fun sleepAndLeisureStartOnTheirDays() {
        val data = Data(blocks = listOf(org.curodav.sdk.TimeBlock("s", "sleep", "", "22:30", "07:00", listOf("Wednesday")), org.curodav.sdk.TimeBlock("l", "leisure", "Reading", "18:00", "19:00", listOf("Thursday"))))
        val planned = Reminders.plan(data, all.copy(types = listOf("blocks")), now)
        assertEquals(listOf("block:s:$day" to "Wind-down time", "block:l:${day.plusDays(1)}" to "Reading"), planned.map { it.key to it.title })
        assertTrue(planned.first().body.endsWith("Until 07:00."))
    }
}
