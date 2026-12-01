package org.curodav.mini.tasks

import java.time.LocalDate
import java.time.LocalTime
import org.curodav.design.GridBlock
import org.curodav.design.lanes
import org.curodav.mini.tasks.data.Agenda
import org.curodav.mini.tasks.data.Parsed
import org.curodav.sdk.SpaceInfo
import org.curodav.mini.tasks.data.Part
import org.curodav.mini.tasks.data.QuickAdd
import org.curodav.sdk.EventItem
import org.curodav.sdk.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickAddTest {
    // A Sunday.
    private val today = LocalDate.of(2026, 11, 29)
    private fun parse(line: String, ignored: Set<Part> = emptySet()) = QuickAdd.parse(line, today, ignored)
    private fun at(h: Int, m: Int = 0) = LocalTime.of(h, m)
    private fun on(month: Int, day: Int, year: Int = 2026) = LocalDate.of(year, month, day)

    @Test fun readsDayAndHour() = assertEquals(Parsed("Call dentist", on(12, 4), at(10)), parse("Call dentist fri 10"))

    @Test fun readsWordsDatesAndTimes() {
        assertEquals(Parsed("Pay rent", on(11, 30)), parse("Pay rent tomorrow"))
        assertEquals(Parsed("Review", on(12, 6), at(14, 30)), parse("Review on sunday at 14:30"))
        assertEquals(Parsed("Flight", on(1, 5, 2027), at(15)), parse("Flight 5 jan 3pm"))
        assertEquals(Parsed("Exam", on(12, 12)), parse("Exam dec 12"))
        assertEquals(Parsed("Water plants", on(12, 2)), parse("Water plants in 3 days"))
        assertEquals(Parsed("Seminar", on(12, 1), at(10), at(12)), parse("Seminar tue 10-12"))
        assertEquals(Parsed("Gym", today, at(18)), parse("Gym at 18"))
        assertEquals(Parsed("Read", on(11, 30), tags = listOf("logic")), parse("Read #logic tomorrow"))
    }

    @Test fun leavesOrdinaryWordsAndNumbers() {
        assertEquals(Parsed("Buy 2 chairs"), parse("Buy 2 chairs"))
        assertEquals(Parsed("Sit in the sun with Sam"), parse("Sit in the sun with Sam"))
        assertEquals(Parsed("Chapter 3-5 of Kant"), parse("Chapter 3-5 of Kant"))
        assertEquals(Parsed("Decide about May"), parse("Decide about May"))
    }

    @Test fun aRemovedGuessStaysInTheTitle() = assertEquals(Parsed("Watch Friday", null), parse("Watch Friday", setOf(Part.Date)))

    @Test fun agendaPutsThingsOnTheirDays() {
        val trip = EventItem("e", "Trip", start_at = "2026-11-30T00:00", end_at = "2026-12-01T23:59", all_day = true)
        val late = TaskItem("t", "Late", due_at = "2026-11-20")
        val days = Agenda.days(listOf(trip), listOf(late), today, 10)
        assertEquals(listOf(today, on(11, 30), on(12, 1)), days.map { it.date })
        assertEquals(listOf(late), Agenda.overdue(listOf(late, late.copy(uid = "d", status = "done")), today))
        val night = EventItem("n", "Night", start_at = "2026-11-29T23:00", end_at = "2026-11-30T00:00")
        assertEquals(23 * 60..24 * 60, Agenda.minutes(night, today))
        assertEquals(null, Agenda.minutes(night, on(11, 30)))
    }

    @Test fun overlappingBlocksShareTheWidth() {
        val a = GridBlock("a", 0, 600, 660, "A"); val b = GridBlock("b", 0, 630, 700, "B"); val c = GridBlock("c", 0, 720, 780, "C")
        assertEquals(mapOf(a to (0 to 2), b to (1 to 2), c to (0 to 1)), lanes(listOf(c, b, a)))
    }

    @Test fun onlyTagsOfOneSpaceAreRead() {
        val spaces = listOf(SpaceInfo("School", listOf("Logic")), SpaceInfo("Personal", listOf("Home")))
        assertEquals(Parsed("Read #new #home", tags = listOf("Logic")), QuickAdd.parse("Read #logic #new #home", today, spaces = spaces))
    }
}
