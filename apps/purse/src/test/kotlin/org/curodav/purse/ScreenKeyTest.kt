package org.curodav.purse

import org.curodav.sdk.Money
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ScreenKeyTest {
    /** Tapping another entry, or the same one again, never brings back a form filled for the one before. */
    @Test
    fun eachOpeningOfAnEntryIsItsOwn() {
        val a = Money("a", "2026-12-01", amount = 100)
        val b = Money("b", "2026-12-02", amount = 250)
        assertNotEquals(screenKey(listOf(Screen.Entry(a))), screenKey(listOf(Screen.Entry(b))))
        assertNotEquals(screenKey(listOf(Screen.Entry(a))), screenKey(listOf(Screen.Entry(a))))
        assertNotEquals(screenKey(listOf(Screen.Entry())), screenKey(listOf(Screen.Entry())))
    }
}
