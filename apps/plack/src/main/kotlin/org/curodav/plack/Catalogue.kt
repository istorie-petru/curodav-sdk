package org.curodav.plack

import org.curodav.sdk.MediaItem

/** How the catalogue is split into the Library's walls and Home's rows. No Android here, so it is easily tested. */
object Catalogue {
    private val screen = setOf("film", "tv", "anime")

    enum class Wall(val label: String) { All("All"), Books("Books"), Movies("Films and series") }

    enum class Sort(val label: String) { Added("Recently added"), Title("Title"), Author("Author"), Year("Year"), Read("Recently read") }

    fun inWall(item: MediaItem, wall: Wall) = when (wall) {
        Wall.All -> true
        Wall.Books -> item.verb == "read" && item.type !in setOf("article-journal", "webpage")
        Wall.Movies -> item.type in screen || item.verb == "watch"
    }

    private val accents = Regex("\\p{Mn}+")
    private fun plain(text: String) = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(accents, "")

    /** Every word of the query must be in the title, the authors, the series or the tags; accents and case do not matter. */
    fun matches(item: MediaItem, query: String): Boolean {
        val words = plain(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        val text = plain(listOf(item.title, item.authors.joinToString(" "), item.series, item.tags.joinToString(" ")).joinToString(" "))
        return words.all { it in text }
    }

    fun sorted(items: List<MediaItem>, sort: Sort): List<MediaItem> {
        val title = compareBy<MediaItem> { plain(it.series.ifBlank { it.title }) }.thenBy { it.volume.toDoubleOrNull() ?: 0.0 }.thenBy { plain(it.title) }
        return items.sortedWith(when (sort) {
            Sort.Added -> compareByDescending<MediaItem> { it.added_at }.then(title)
            Sort.Title -> title
            Sort.Author -> compareBy<MediaItem> { plain(it.authors.firstOrNull()?.substringAfterLast(' ') ?: "￿") }.then(title)
            Sort.Year -> compareByDescending<MediaItem> { it.year }.then(title)
            Sort.Read -> compareByDescending<MediaItem> { it.read_at ?: "" }.then(title)
        })
    }

    /** What narrows a wall, beside the search and the status. */
    data class Narrow(val tag: String = "", val author: String = "", val series: String = "") {
        fun keeps(item: MediaItem) = (tag.isEmpty() || tag in item.tags) && (author.isEmpty() || author in item.authors) && (series.isEmpty() || item.series == series)
        val any get() = tag.isNotEmpty() || author.isNotEmpty() || series.isNotEmpty()
    }

    /** The values found most often, then by name. */
    fun frequent(values: List<String>, count: Int = 40): List<String> =
        values.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { plain(it.key) }).take(count).map { it.key }

    /** Books started and not finished, the last read first. */
    fun continuing(items: List<MediaItem>) = items.filter { val f = it.read_fraction; f != null && f > 0.0 && f < 0.995 && it.status != "finished" && it.status != "dropped" }
        .sortedByDescending { it.read_at ?: "" }

    fun withStatus(items: List<MediaItem>, status: String) = items.filter { it.status == status }.sortedByDescending { it.updated_at }

    fun recent(items: List<MediaItem>, count: Int = 20) = items.sortedByDescending { it.added_at }.take(count)

    fun statusName(status: String, verb: String) = when (status) {
        "planned" -> when (verb) { "watch" -> "To watch"; "play" -> "To play"; "listen" -> "To listen"; else -> "To read" }
        "current" -> when (verb) { "watch" -> "Watching"; "play" -> "Playing"; "listen" -> "Listening"; else -> "Reading" }
        "finished" -> when (verb) { "watch" -> "Watched"; "play" -> "Played"; "listen" -> "Listened"; else -> "Read" }
        "paused" -> "On hold"
        "dropped" -> "Dropped"
        else -> "No status"
    }
}
