package org.curodav.sound.music

import org.curodav.sdk.Track

/** The shapes the music screens browse, worked out from the track index. No Android here, so it is easily tested. */
object Music {
    data class Group(val key: String, val title: String, val subtitle: String, val tracks: List<Track>) {
        val cover: Track? get() = tracks.firstOrNull { it.has_cover }
    }

    fun owner(t: Track) = t.albumartist.ifBlank { t.artist }.ifBlank { "Unknown artist" }

    private val order = compareBy<Track>({ it.disc }, { it.track }, { it.title.lowercase() })

    /** What was worked out from the last few song lists, so a page opened again does not group thousands of songs anew. */
    private val kept = ArrayDeque<Pair<List<Track>, HashMap<String, List<Group>>>>()

    @Synchronized
    private fun once(tracks: List<Track>, what: String, make: () -> List<Group>): List<Group> {
        val found = kept.firstOrNull { it.first === tracks } ?: (tracks to HashMap<String, List<Group>>()).also { kept.addFirst(it); if (kept.size > 4) kept.removeLast() }
        return found.second[what] ?: make().also { found.second[what] = it }
    }

    fun albums(tracks: List<Track>): List<Group> = once(tracks, "albums") {
        tracks.groupBy { owner(it) to it.album.ifBlank { "Unknown album" } }
            .map { (k, list) -> Group("album:${k.first}\u001f${k.second}", k.second, k.first, list.sortedWith(order)) }
            .sortedBy { it.title.lowercase() }
    }

    fun recentAlbums(tracks: List<Track>): List<Group> = once(tracks, "recent") { albums(tracks).sortedByDescending { g -> g.tracks.maxOf { it.added_at } } }

    fun artists(tracks: List<Track>): List<Group> = once(tracks, "artists") {
        tracks.groupBy { owner(it) }
            .map { (name, list) -> Group("artist:$name", name, "${list.map { it.album }.distinct().size} albums", list.sortedWith(compareBy<Track> { it.date }.thenBy { it.album }.then(order))) }
            .sortedBy { it.title.lowercase() }
    }

    fun genres(tracks: List<Track>): List<Group> = once(tracks, "genres") {
        tracks.groupBy { it.genre.ifBlank { "No genre" } }
            .map { (name, list) -> Group("genre:$name", name, "${list.size} songs", list.sortedBy { it.title.lowercase() }) }.sortedBy { it.title.lowercase() }
    }

    fun folders(tracks: List<Track>): List<Group> = tracks.groupBy { it.path.substringBeforeLast('/', "") }
        .map { (path, list) -> Group("folder:$path", path.substringAfterLast('/').ifEmpty { "Music" }, path.substringBeforeLast('/', ""), list.sortedBy { it.path.lowercase() }) }
        .sortedBy { (it.subtitle + "/" + it.title).lowercase() }

    fun group(tracks: List<Track>, key: String): Group? = when (key.substringBefore(':')) {
        "album" -> albums(tracks); "artist" -> artists(tracks); "genre" -> genres(tracks); else -> folders(tracks)
    }.firstOrNull { it.key == key }

    /** A record of at most this many songs counts as a single. */
    const val SINGLE = 3

    fun year(g: Group): String = g.tracks.firstOrNull { it.date.length >= 4 }?.date?.take(4).orEmpty()

    /** An artist's albums and singles, each newest first. */
    fun releases(tracks: List<Track>, artist: String): Pair<List<Group>, List<Group>> =
        albums(tracks.filter { owner(it) == artist }).sortedByDescending { year(it) }.partition { it.tracks.size > SINGLE }

    /** Albums heard lately, the latest first. */
    fun heard(tracks: List<Track>): List<Group> = albums(tracks.filter { t -> !t.last_played.isNullOrEmpty() }.map { it.albumKey() }.toSet().let { keys -> tracks.filter { it.albumKey() in keys } })
        .sortedByDescending { g -> g.tracks.maxOf { it.last_played.orEmpty() } }

    private fun Track.albumKey() = owner(this) to album.ifBlank { "Unknown album" }

    data class Found(val artists: List<Group>, val albums: List<Group>, val songs: List<Track>) {
        val empty get() = artists.isEmpty() && albums.isEmpty() && songs.isEmpty()
    }

    private fun words(query: String) = query.lowercase().split(' ').filter { it.isNotBlank() }

    private fun List<String>.allIn(vararg text: String): Boolean { val all = text.joinToString(" ").lowercase(); return all { it in all } }

    /** Artists by name, albums by title and artist, songs by title, artist and album. */
    fun search(tracks: List<Track>, query: String): Found {
        val asked = words(query)
        if (asked.isEmpty()) return Found(emptyList(), emptyList(), emptyList())
        return Found(artists(tracks).filter { asked.allIn(it.title) }, albums(tracks).filter { asked.allIn(it.title, it.subtitle) },
            tracks.filter { asked.allIn(it.title, it.artist, it.album) }.sortedBy { it.title.lowercase() })
    }

    /** The folders directly inside `path` (empty for the music folder itself) and the songs lying in it. */
    fun inFolder(tracks: List<Track>, path: String): Pair<List<Group>, List<Track>> {
        val prefix = if (path.isEmpty()) "" else "$path/"
        val under = tracks.filter { it.path.startsWith(prefix) }
        val (deeper, here) = under.partition { '/' in it.path.removePrefix(prefix) }
        val folders = deeper.groupBy { it.path.removePrefix(prefix).substringBefore('/') }
            .map { (name, list) -> Group("dir:$prefix$name", name, if (list.size == 1) "1 song" else "${list.size} songs", list) }.sortedBy { it.title.lowercase() }
        return folders to here.sortedBy { it.path.lowercase() }
    }

    /** The tracks a list of paths names, in its order; a path no longer in the index is left out. */
    fun named(tracks: List<Track>, paths: List<String>): List<Track> {
        val byPath = tracks.associateBy { it.path }
        return paths.mapNotNull { byPath[it] }
    }

    /** A play counts after half the track or four minutes, whichever comes first. */
    fun counts(playedMs: Long, durationMs: Long) = playedMs >= 240_000 || (durationMs > 0 && playedMs * 2 >= durationMs)

    fun clock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
}
