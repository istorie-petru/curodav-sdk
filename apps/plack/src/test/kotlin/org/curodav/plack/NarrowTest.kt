package org.curodav.plack

import org.curodav.sdk.Lookup
import org.curodav.sdk.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrowTest {
    private val item = MediaItem("a", "book", "A", tags = listOf("logic"), authors = listOf("Ana Pop"), series = "Notes")

    @Test fun narrowsByTagAuthorAndSeries() {
        assertTrue(Catalogue.Narrow("logic", "Ana Pop", "Notes").keeps(item))
        assertFalse(Catalogue.Narrow(tag = "art").keeps(item))
        assertEquals(listOf("b", "a"), Catalogue.frequent(listOf("a", "b", "", "b")))
    }

    @Test fun aLookupEncodesTheWords() = assertEquals("https://x.test/w/a%20priori%26", Lookup("X", "https://x.test/w/%s").address(" a priori& "))
}
