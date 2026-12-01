package org.curodav.sound.music

import kotlin.random.Random
import org.curodav.sdk.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PicksTest {
    private fun song(n: Int, artist: String, plays: Int = 0, heard: String? = null) =
        Track(n, "$artist/$n.mp3", "Song $n", artist, album = "$artist album", genre = if (artist < "C") "Folk" else "Jazz", date = "2020", plays = plays, last_played = heard)

    private val songs = (1..40).map { song(it, listOf("A", "B", "C", "D")[it % 4], plays = if (it <= 6) it else 0, heard = if (it <= 12) "2026-%02d-01".format(it) else null) }

    @Test fun similarKeepsEverySongOnceAndNeverThreeOfAnArtist() {
        repeat(20) { seed ->
            val made = Picks.similar(songs, songs[5], Random(seed))
            assertEquals(songs[5], made.first())
            assertEquals(songs.map { it.path }.sorted(), made.map { it.path }.sorted())
            // While another artist is left to play, no artist plays three times running.
            made.windowed(3).forEachIndexed { i, run -> if (made.drop(i + 2).any { it.artist != run[0].artist }) assertTrue(run.map { it.artist }.distinct().size > 1) }
        }
    }

    @Test fun theGridHasTwoOfEachKindAndNoSongTwice() {
        val grid = Picks.grid(songs, 7)
        assertEquals(listOf(Picks.Why.Random, Picks.Why.Random, Picks.Why.Top, Picks.Why.Top, Picks.Why.Forgotten, Picks.Why.Forgotten), grid.map { it.second })
        assertEquals(6, grid.map { it.first.path }.distinct().size)
        assertTrue(grid.filter { it.second == Picks.Why.Top }.all { it.first.plays > 0 })
        assertTrue(grid.filter { it.second == Picks.Why.Forgotten }.all { it.first.last_played != null })
        assertTrue(Picks.grid(emptyList(), 1).isEmpty())
        assertEquals(1, Picks.grid(songs.take(1), 1).size)
    }

    @Test fun theDailyMixHoldsThroughTheDayAndChangesWithIt() {
        assertEquals(Picks.daily(songs, 100, 20), Picks.daily(songs, 100, 20))
        assertEquals(20, Picks.daily(songs, 100, 20).map { it.path }.distinct().size)
        assertTrue(Picks.daily(songs, 100, 20) != Picks.daily(songs, 101, 20))
    }
}
