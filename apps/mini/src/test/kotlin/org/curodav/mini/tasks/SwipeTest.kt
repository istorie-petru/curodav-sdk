package org.curodav.mini.tasks

import java.time.LocalDate
import kotlinx.serialization.json.jsonPrimitive
import org.curodav.sdk.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeTest {
    private val today = LocalDate.of(2026, 12, 3)

    @Test fun `tomorrow keeps the hour`() {
        val fields = toTomorrow(TaskItem("a", due_at = "2026-12-01T14:30", start_at = "2026-12-01"), today)
        assertEquals("2026-12-04T14:30", fields["due_at"]!!.jsonPrimitive.content)
        assertNull(fields["start_at"])
    }

    @Test fun `a start that would be after the new date moves along`() {
        val fields = toTomorrow(TaskItem("a", due_at = "2026-12-20", start_at = "2026-12-10"), today)
        assertEquals("2026-12-04", fields["due_at"]!!.jsonPrimitive.content)
        assertEquals("2026-12-04", fields["start_at"]!!.jsonPrimitive.content)
    }
}
