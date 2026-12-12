package org.curodav.design

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BellTest {
    private val bucharest = ZoneId.of("Europe/Bucharest")

    @Test fun todayShowsTheTimeInTheLocalZone() =
        assertEquals("16:05", whenText("2026-12-10T14:05:00+00:00", bucharest, LocalDate.of(2026, 12, 10)))

    @Test fun anEarlierDayShowsTheDate() =
        assertEquals("3 Dec, 09:30", whenText("2026-12-03T09:30:00", bucharest, LocalDate.of(2026, 12, 10)))

    @Test fun nothingReadableShowsNothing() = assertEquals("", whenText("", bucharest))
}
