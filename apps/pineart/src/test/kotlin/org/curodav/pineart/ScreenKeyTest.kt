package org.curodav.pineart

import org.junit.Assert.assertNotEquals
import org.junit.Test

class ScreenKeyTest {
    /** The feed opens its whole list each time, so two openings differ only in where they start. */
    @Test
    fun eachOpeningOfAPictureKeepsItsOwnPlace() {
        val uids = List(20) { "0b6c1f0e-1111-2222-3333-%012d".format(it) }
        assertNotEquals(screenKey(listOf(Screen.Pictures(uids, 0))), screenKey(listOf(Screen.Pictures(uids, 5))))
        assertNotEquals(screenKey(listOf(Screen.Pictures(uids, 3))), screenKey(listOf(Screen.Pictures(uids, 3))))
    }
}
