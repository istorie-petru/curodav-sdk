package org.curodav.plack

import org.curodav.sdk.MediaItem

/** The volumes of one series: their order, the numbers missing between them and where to go on. No Android here. */
object Series {
    data class Row(val number: Double?, val item: MediaItem?)

    fun number(item: MediaItem) = item.volume.trim().replace(',', '.').toDoubleOrNull()

    fun volumes(items: List<MediaItem>, series: String): List<MediaItem> = items.filter { series.isNotBlank() && it.series == series }
        .sortedWith(compareBy<MediaItem> { number(it) ?: Double.MAX_VALUE }.thenBy { it.title.lowercase() })

    /** Every volume, with an empty row for each whole number from 1 to the highest one that the library lacks. */
    fun rows(volumes: List<MediaItem>): List<Row> {
        val have = volumes.mapNotNull(::number).toSet()
        val last = have.maxOrNull() ?: 0.0
        // A year or a stray large number must not draw thousands of missing rows.
        val missing = if (last > 400) emptyList() else (1..last.toInt()).filter { it.toDouble() !in have }.map { Row(it.toDouble(), null) }
        return (volumes.map { Row(number(it), it) } + missing).sortedBy { it.number ?: Double.MAX_VALUE }
    }

    fun isRead(item: MediaItem) = item.status == "finished" || (item.read_fraction ?: 0.0) >= 0.995

    private fun isStarted(item: MediaItem) = !isRead(item) && (item.read_fraction ?: 0.0) > 0.0

    /** The volume being read (the last one opened), else the first unread after the last read one, else the first unread. */
    fun goOn(volumes: List<MediaItem>): MediaItem? {
        val readable = volumes.filter { it.readableFile() != null }
        readable.filter(::isStarted).maxByOrNull { it.read_at ?: "" }?.let { return it }
        val lastRead = readable.indexOfLast(::isRead)
        return readable.drop(lastRead + 1).firstOrNull { !isRead(it) } ?: readable.firstOrNull { !isRead(it) }
    }

    /** Up to `count` unread volumes from where reading goes on, leaving out those already kept. */
    fun toKeep(volumes: List<MediaItem>, kept: (MediaItem) -> Boolean, count: Int = 3): List<MediaItem> {
        val from = goOn(volumes) ?: return emptyList()
        return volumes.dropWhile { it.uid != from.uid }.filter { it.readableFile() != null && !isRead(it) }.take(count).filterNot(kept)
    }

    fun label(number: Double) = if (number % 1.0 == 0.0) number.toLong().toString() else number.toString()
}
