/** What the phone picks to play from the song list: mixes, the home grid and the "similar" order. */
package org.curodav.sound.music

import kotlin.math.abs
import kotlin.random.Random
import org.curodav.sdk.Track

object Picks {
    enum class Why(val label: String) { Random("Random"), Top("Top"), Forgotten("Forgotten") }

    private fun year(t: Track) = t.date.take(4).toIntOrNull()

    /** How much two songs belong together: the same artist most, then album, genre and a near year. */
    fun alike(a: Track, b: Track): Double {
        var score = 0.0
        if (Music.owner(a).equals(Music.owner(b), true)) score += 3.0
        if (a.album.isNotBlank() && a.album.equals(b.album, true)) score += 2.0
        if (a.genre.isNotBlank() && a.genre.equals(b.genre, true)) score += 2.0
        val one = year(a); val other = year(b)
        if (one != null && other != null && abs(one - other) <= 3) score += 1.0
        return score
    }

    /**
     * Reorders songs so each follows one like it, without bunching: a little chance is mixed in, the same artist is
     * held back after two in a row and an album does not simply play through. `first` opens the order.
     */
    fun similar(tracks: List<Track>, first: Track? = null, random: Random = Random.Default): List<Track> {
        if (tracks.size < 3) return tracks
        val left = tracks.toMutableList()
        val start = first?.let { f -> left.indexOfFirst { it.path == f.path } }?.takeIf { it >= 0 } ?: random.nextInt(left.size)
        val made = mutableListOf(left.removeAt(start))
        while (left.isNotEmpty()) {
            val last = made.last()
            val before = made.getOrNull(made.size - 2)
            val twice = before != null && Music.owner(before) == Music.owner(last)
            var best = 0
            var most = -Double.MAX_VALUE
            left.forEachIndexed { i, t ->
                var score = alike(last, t) + random.nextDouble() * 3.5
                if (twice && Music.owner(t) == Music.owner(last)) score -= 8.0
                if (t.album.isNotBlank() && t.album == last.album) score -= 1.5
                if (score > most) { most = score; best = i }
            }
            made.add(left.removeAt(best))
        }
        return made
    }

    /** Songs once played that have rested longest; songs never played fill what is missing. */
    fun forgotten(tracks: List<Track>, random: Random): List<Track> {
        val heard = tracks.filter { !it.last_played.isNullOrEmpty() }.sortedBy { it.last_played }
        // The quarter heard longest ago, so the choice changes from day to day.
        val resting = heard.take((heard.size / 4).coerceAtLeast(minOf(8, heard.size))).shuffled(random)
        return resting + tracks.filter { it.last_played.isNullOrEmpty() }.shuffled(random)
    }

    /** Two random songs, two much played and two forgotten ones, no song twice. */
    fun grid(tracks: List<Track>, seed: Long): List<Pair<Track, Why>> {
        if (tracks.isEmpty()) return emptyList()
        val random = Random(seed)
        val taken = mutableSetOf<String>()
        fun two(from: List<Track>, why: Why) = from.asSequence().filter { it.path !in taken }.take(2).toList().onEach { taken.add(it.path) }.map { it to why }
        val top = two(tracks.filter { it.plays > 0 }.sortedByDescending { it.plays }.take(30).shuffled(random), Why.Top)
        val old = two(forgotten(tracks, random), Why.Forgotten)
        val any = two(tracks.shuffled(random), Why.Random)
        return any + top + old
    }

    /** Forty songs for today: favourites and much played ones, with songs like them, in the similar order. */
    fun daily(tracks: List<Track>, day: Long, size: Int = 40): List<Track> {
        if (tracks.isEmpty()) return emptyList()
        val random = Random(day)
        val liked = (tracks.filter { it.favourite } + tracks.filter { it.plays > 0 }.sortedByDescending { it.plays }.take(60)).distinctBy { it.path }.shuffled(random).take(size / 2)
        val taken = liked.map { it.path }.toSet()
        val near = tracks.filter { it.path !in taken }.map { t -> t to ((liked.maxOfOrNull { alike(it, t) } ?: 0.0) + random.nextDouble() * 4) }
            .sortedByDescending { it.second }.take(size - liked.size).map { it.first }
        return similar(liked + near, random = random)
    }
}
