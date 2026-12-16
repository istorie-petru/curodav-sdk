package org.curodav.sound.music

import org.curodav.sdk.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class MixLookTest {
    /** The values sound.js mixArt gives for the same names, so a mix looks the same on the web and the phone. */
    @Test
    fun aMadePictureMatchesTheWeb() {
        assertEquals(MixLook.Made("green", "magenta", "indigo", 3), MixLook.made("Daily mix", "daily"))
        assertEquals(MixLook.Made("indigo", "coral", "magenta", 2), MixLook.made("Top songs 2026", "top-2026"))
        assertEquals(MixLook.Made("rose", "indigo", "magenta", 2), MixLook.made("On repeat", "on-repeat"))
        assertEquals(MixLook.Made("violet", "coral", "teal", 1), MixLook.made("Ștefan’s mix 🎵", "x"))
    }

    @Test
    fun fourAlbumCoversOrNoneForTopMixes() {
        val songs = (1..6).map { Track(it, "a/$it.flac", artist = "A", album = "Album ${(it + 1) / 2}", has_cover = it != 6) } +
            (7..9).map { Track(it, "b/$it.flac", artist = "B", album = "B$it", has_cover = true) }
        assertEquals(listOf(1, 3, 5, 7), MixLook.four(songs, "on-repeat").map { it.id })
        assertEquals(emptyList<Track>(), MixLook.four(songs, "top-2026"))
        assertEquals(2, MixLook.four(songs.take(4), "daily").size)
    }
}
