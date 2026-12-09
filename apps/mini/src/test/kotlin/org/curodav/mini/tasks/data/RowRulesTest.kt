package org.curodav.mini.tasks.data

import java.time.LocalDate
import org.curodav.sdk.SpaceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class RowRulesTest {
    private val spaces = listOf(SpaceInfo("Home", listOf("shop", "bills")), SpaceInfo("Study", listOf("exam")))

    @Test fun aNewDayKeepsTheTime() {
        assertEquals("2026-12-10T09:30", RowRules.due("2026-12-08T09:30", LocalDate.of(2026, 12, 10)))
        assertEquals("2026-12-10", RowRules.due(null, LocalDate.of(2026, 12, 10)))
    }

    @Test fun tagsStayInOneSpace() {
        assertEquals(listOf("shop", "bills"), RowRules.toggle(listOf("shop"), "bills", spaces))
        assertEquals(listOf("exam"), RowRules.toggle(listOf("shop", "bills"), "exam", spaces))
        assertEquals(emptyList<String>(), RowRules.toggle(listOf("exam"), "exam", spaces))
    }
}
