package org.curodav.mini.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class HabitWidgetTest {
    @Test fun smallTargetsCountOneAtATime() {
        assertEquals(1.0, habitStep(1.0), 0.0)
        assertEquals(1.0, habitStep(8.0), 0.0)
    }

    @Test fun largeTargetsMoveByARoundTenth() {
        assertEquals(200.0, habitStep(2000.0), 0.0)
        assertEquals(5.0, habitStep(30.0), 0.0)
        assertEquals(1000.0, habitStep(10000.0), 0.0)
    }

    @Test fun amountsFitTheFirstColumn() {
        assertEquals("2k", habitAmount(2000.0))
        assertEquals("1.5k", habitAmount(1500.0))
        assertEquals("8", habitAmount(8.0))
        assertEquals("2.5", habitAmount(2.5))
    }
}
