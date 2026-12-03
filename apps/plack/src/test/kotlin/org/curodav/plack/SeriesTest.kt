package org.curodav.plack

import org.curodav.sdk.BookFile
import org.curodav.sdk.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesTest {
    private fun volume(n: String, fraction: Double? = null, status: String = "", readAt: String? = null) =
        MediaItem("v$n", "manga", "Tide $n", series = "Tide", volume = n, status = status, read_fraction = fraction, read_at = readAt,
            files = listOf(BookFile("e$n", "CBZ")))

    private val shelf = listOf(volume("10"), volume("2", status = "finished"), volume("1", 1.0), volume("5"), volume("4", 0.3), MediaItem("x", "book", "Other"))

    @Test fun volumesGoByNumberAndGapsShow() {
        val volumes = Series.volumes(shelf, "Tide")
        assertEquals(listOf("v1", "v2", "v4", "v5", "v10"), volumes.map { it.uid })
        assertEquals(listOf(3.0, 6.0, 7.0, 8.0, 9.0), Series.rows(volumes).filter { it.item == null }.map { it.number })
        assertEquals(1, Series.rows(listOf(volume("2016"))).size)
    }

    @Test fun readingGoesOnWhereItWasLeft() {
        val volumes = Series.volumes(shelf, "Tide")
        assertEquals("v4", Series.goOn(volumes)?.uid)
        assertEquals("v2", Series.goOn(listOf(volume("1", 1.0), volume("2")))?.uid)
        assertEquals(null, Series.goOn(listOf(volume("1", 1.0))))
        assertEquals(listOf("v4", "v10"), Series.toKeep(volumes, { it.uid == "v5" }).map { it.uid })
    }
}
