package org.curodav.pineart

import org.curodav.sdk.ArtCollection
import org.curodav.sdk.Board
import org.curodav.sdk.Keyword
import org.curodav.sdk.Picture
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetPicturesTest {
    private val art = ArtCollection(
        items = listOf(Picture("a", tags = listOf("sea")), Picture("b", tags = listOf("sea", "private")), Picture("c")),
        keywords = listOf(Keyword("sea"), Keyword("private", sensitive = true)),
        boards = listOf(Board("x", "Sea", items = listOf("b", "a"))),
    )

    @Test fun `a widget never shows a sensitive picture`() {
        assertEquals(listOf("a", "c"), widgetPictures(art, "").map { it.uid })
        assertEquals(listOf("a"), widgetPictures(art, "x").map { it.uid })
    }

    @Test fun `a board that is gone falls back to everything`() = assertEquals(listOf("a", "c"), widgetPictures(art, "gone").map { it.uid })
}
