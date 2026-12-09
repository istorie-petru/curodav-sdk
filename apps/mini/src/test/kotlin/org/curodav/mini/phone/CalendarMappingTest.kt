package org.curodav.mini.phone

import java.time.ZoneId
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.sdk.EventItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarMappingTest {
    private val bucharest = ZoneId.of("Europe/Bucharest")

    @Test fun aTimedEventComesBackAsItWent() {
        val e = EventItem("a", start_at = "2026-12-10T09:30:00", end_at = "2026-12-10T11:00")
        val t = Mapping.times(e, bucharest)!!
        assertEquals(Mapping.Span("2026-12-10T09:30", "2026-12-10T11:00", false), Mapping.span(t.start, t.end, null, false, bucharest))
    }

    @Test fun aDayLongEventEndsOnItsLastDayOnTheServer() {
        val t = Mapping.times(EventItem("a", start_at = "2026-12-24", end_at = "2026-12-26", all_day = true))!!
        assertTrue(t.allDay)
        // Android ends it the day after; the server on the last day.
        assertEquals(Mapping.Span("2026-12-24", "2026-12-26", true), Mapping.span(t.start, t.end, null, true))
        assertEquals(Mapping.Span("2026-12-24", "2026-12-24", true), Mapping.span(t.start, t.start, null, true))
    }

    @Test fun anEndCanComeFromADuration() {
        val start = Mapping.times(EventItem("a", start_at = "2026-12-10T09:00"), bucharest)!!.start
        assertEquals("2026-12-10T10:00", Mapping.span(start, null, "P3600S", false, bucharest).end)
        assertEquals("2026-12-10T10:30", Mapping.span(start, null, "PT1H30M", false, bucharest).end)
        assertEquals(86_400_000L + 3_600_000L, Mapping.length("P1DT1H"))
        assertEquals(2 * 7 * 86_400_000L, Mapping.length("P2W"))
        assertNull(Mapping.length("soon"))
    }

    @Test fun onlyWhatWasEditedIsSentAndTheTimesTravelTogether() {
        val before = PhoneCalendar.fields("Exam", "", "Room 2", "2026-12-10T09:00", "2026-12-10T11:00", false)
        assertEquals(setOf("location"), PhoneCalendar.changed(before, PhoneCalendar.fields("Exam", "", "Room 4", "2026-12-10T09:00", "2026-12-10T11:00", false)).keys)
        assertEquals(setOf("start_at", "end_at", "all_day"), PhoneCalendar.changed(before, PhoneCalendar.fields("Exam", "", "Room 2", "2026-12-10T10:00", "2026-12-10T11:00", false)).keys)
        assertTrue(PhoneCalendar.changed(before, before).isEmpty())
    }

    @Test fun theServersSecondsDoNotLookLikeAMove() {
        val e = EventItem("a", title = "Class", start_at = "2026-12-10T09:00:00", end_at = "2026-12-10T10:00:00")
        val sent = PhoneCalendar.sentFields(e)
        val t = Mapping.times(e)!!
        val back = Mapping.span(t.start, t.end, null, false)
        assertEquals(JsonPrimitive(back.start), sent["start_at"])
        assertTrue(PhoneCalendar.changed(sent, PhoneCalendar.fields("Class", "", "", back.start, back.end, false)).isEmpty())
    }
}
