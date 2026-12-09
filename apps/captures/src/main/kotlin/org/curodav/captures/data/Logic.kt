package org.curodav.captures.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** A picture or video in the phone's own storage, as MediaStore lists it. Times are milliseconds since 1970. */
data class LocalMedia(
    val id: Long, val uri: String, val name: String, val bucket: String, val bucketId: String, val size: Long, val modified: Long, val taken: Long,
    val video: Boolean, val width: Int = 0, val height: Int = 0, val durationMs: Long = 0, val mime: String = "",
) {
    /** A camera RAW file (DNG, CR2, NEF…): no preview on most phones, but backed up like any picture. */
    val raw get() = Logic.isRaw(name, mime)

    /** What a computed hash is kept under: the same file unchanged has the same key. */
    val hashKey get() = "$id:$size:$modified"
}

/** A folder of the phone ("Camera", "Screenshots") with how many pictures and videos it holds. */
data class LocalFolder(val id: String, val name: String, val count: Int, val size: Long)

/** The rules of the app that need no phone and no server: dates, grouping, what backup sends and what can be freed. */
object Logic {
    /** Folders backed up by default when the user has chosen none: the camera's own. */
    val CAMERA_NAMES = setOf("Camera", "100ANDRO", "100MEDIA", "OpenCamera")
    /** Folders that are never chosen by default: screenshots and what messengers save. */
    val NOISY = listOf("screenshot", "screen record", "whatsapp", "telegram", "signal", "messenger", "download")

    fun defaultFolders(folders: List<LocalFolder>): Set<String> =
        folders.filter { f -> f.name in CAMERA_NAMES && NOISY.none { f.name.lowercase().contains(it) } }.map { it.id }.toSet()

    /** "Today", "Yesterday", "Saturday 5 December", or with the year when it is not this year's. */
    fun dayLabel(day: String, today: LocalDate = LocalDate.now()): String {
        val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return day
        return when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> {
                val weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                val month = date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                "$weekday ${date.dayOfMonth} $month" + if (date.year != today.year) " ${date.year}" else ""
            }
        }
    }

    /** "December 2026" from "2026-12" or "2026-12-05". */
    fun monthLabel(month: String): String {
        val year = month.take(4)
        val number = month.drop(5).take(2).toIntOrNull() ?: return month
        if (number !in 1..12) return month
        return java.time.Month.of(number).getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + year
    }

    /** Runs of items on the same day, in the order given. */
    fun <T> byDay(items: List<T>, day: (T) -> String): List<Pair<String, List<T>>> {
        val out = mutableListOf<Pair<String, MutableList<T>>>()
        items.forEach { item ->
            val d = day(item)
            if (out.isEmpty() || out.last().first != d) out += d to mutableListOf(item) else out.last().second += item
        }
        return out
    }

    /** The local day (YYYY-MM-DD) of a time in milliseconds. */
    fun localDay(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)

    /** "0:12", "4:05", "1:02:03". */
    fun duration(seconds: Double): String {
        val total = seconds.toLong().coerceAtLeast(0)
        val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** "3.4 MB", "820 KB", "2.1 GB". */
    fun size(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(Locale.ENGLISH, bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.1f MB".format(Locale.ENGLISH, bytes / (1L shl 20).toDouble())
        bytes >= 1L shl 10 -> "${bytes shr 10} KB"
        else -> "$bytes B"
    }

    /**
     * What backup still has to send, oldest first so a long first backup fills the timeline from the start: items in the chosen
     * [folders] whose hash the server does not hold. An item not hashed yet counts as waiting.
     */
    fun waiting(local: List<LocalMedia>, folders: Set<String>, videos: Boolean, hashes: Map<String, String>, onServer: Set<String>): List<LocalMedia> =
        local.filter { it.bucketId in folders && (videos || !it.video) && hashes[it.hashKey]?.let { h -> h !in onServer } ?: true }.sortedBy { it.taken }

    /** Whether a phone item is safely on the server: its hash was checked and the server holds it. */
    fun backedUp(item: LocalMedia, hashes: Map<String, String>, onServer: Set<String>): Boolean = hashes[item.hashKey]?.let { it in onServer } ?: false

    /** Phone copies that may go to free space: only what the server holds, never anything taken in the last [keepDays] days. */
    fun freeable(local: List<LocalMedia>, hashes: Map<String, String>, onServer: Set<String>, now: Long = System.currentTimeMillis(), keepDays: Int = 30): List<LocalMedia> =
        local.filter { backedUp(it, hashes, onServer) && now - it.taken > keepDays * 86_400_000L }

    /** The pieces of an upload: (offset, length), the last one shorter. */
    fun chunks(size: Long, from: Long, chunk: Int): List<Pair<Long, Int>> {
        val out = mutableListOf<Pair<Long, Int>>()
        var at = from.coerceAtLeast(0)
        while (at < size) { val n = minOf(chunk.toLong(), size - at).toInt(); out += at to n; at += n }
        return out
    }

    /** "132 left · 410 MB", or that all is backed up. */
    fun waitingLine(waiting: List<LocalMedia>): String =
        if (waiting.isEmpty()) "Everything chosen is backed up" else "${waiting.size} left · ${size(waiting.sumOf { it.size })}"

    /** RAW camera files: kept and backed up as they are; the server makes previews from the picture inside them. */
    val RAW_EXTENSIONS = setOf("dng", "cr2", "cr3", "nef", "arw", "orf", "rw2", "raf")

    fun isRaw(name: String, mime: String = ""): Boolean =
        name.substringAfterLast('.', "").lowercase() in RAW_EXTENSIONS || mime.lowercase().let { m -> m.startsWith("image/x-") && RAW_EXTENSIONS.any { m.endsWith(it) } } ||
            mime.equals("image/dng", ignoreCase = true)

    /**
     * Whether a phone item is an edit of one backup already sent: the same MediaStore id, now with another hash. The answer is the
     * server item it was sent as, for "Replace the server's copy"; null for anything new or unchanged.
     */
    fun editOf(id: Long, hash: String, sent: Map<String, Sent>): String? = sent[id.toString()]?.takeIf { it.hash != hash && it.uid.isNotEmpty() }?.uid

    /** Remove phone copies: how long recent pictures are always kept on the phone. */
    val KEEP_DAYS = listOf(30, 90, 365)

    /**
     * The last check before offering to remove phone copies: each file was hashed again just now ([fresh]); it is offered only when
     * that hash is still the one backup sent ([stored], so not edited since) and the server confirmed it holds exactly that file ([known]).
     */
    fun confirmedRemovable(candidates: List<LocalMedia>, stored: Map<String, String>, fresh: Map<String, String>, known: Set<String>): List<LocalMedia> =
        candidates.filter { item -> val now = fresh[item.hashKey]; now != null && now == stored[item.hashKey] && now in known }

    fun editsLabel(mode: String) = if (mode == "replace") "Replace the server's copy (the old file is kept aside on the server)" else "Keep both (upload as a copy)"

    /** The explanation row in Backup settings. */
    fun removeExplained(keepDays: Int) = "On this phone can offer to remove phone copies of pictures already on your server, to free space. " +
        "Only copies whose exact file your server holds are offered, checked again right before asking. The server's copy always stays. " +
        "The phone's copies go to Android's trash, restorable for 30 days, never deleted for good. Nothing from the last $keepDays days, " +
        "and nothing edited since backup, is ever offered. Nothing happens unless you press it."

    /** What the removal question says, so it cannot be misread. */
    fun removeText(count: Int, bytes: Long, keepDays: Int): String =
        (if (count == 1) "1 picture or video" else "$count pictures and videos") + " (${size(bytes)}). Each was checked just now: your server holds " +
            "exactly the same file. The server's copies stay in Photos. The phone's copies go to this phone's trash, where they can be restored " +
            "for 30 days. Nothing taken in the last $keepDays days, and nothing edited since backup, is included."

    /**
     * The scrubber over the whole timeline: [months] newest first with their counts (the server's /months), so each month takes its
     * share of the track by how much it holds. [monthAt] is the month under a point of the track (0 top, 1 bottom); [monthFraction]
     * is where a month starts, for the handle.
     */
    fun monthAt(months: List<Pair<String, Int>>, fraction: Float): String {
        val total = months.sumOf { it.second }.coerceAtLeast(1)
        var seen = 0
        val target = fraction.coerceIn(0f, 1f) * total
        months.forEach { (month, count) -> seen += count; if (seen >= target) return month }
        return months.lastOrNull()?.first.orEmpty()
    }

    fun monthFraction(months: List<Pair<String, Int>>, month: String): Float {
        val total = months.sumOf { it.second }.coerceAtLeast(1)
        var before = 0
        for ((m, count) in months) { if (m <= month) break; before += count }
        return before.toFloat() / total
    }

    /** The first day of a month (YYYY-MM), the `until` the timeline is asked to reach for a jump. */
    fun monthStart(month: String) = "${month.take(7)}-01"

    /** "3 moved 1 h 30 min earlier". */
    fun shiftLabel(count: Int, minutes: Int): String {
        val m = kotlin.math.abs(minutes)
        val span = listOfNotNull((m / 60).takeIf { it > 0 }?.let { "$it h" }, (m % 60).takeIf { it > 0 }?.let { "$it min" }).joinToString(" ").ifEmpty { "0 min" }
        return (if (count == 1) "Moved " else "$count moved ") + span + if (minutes < 0) " earlier" else " later"
    }

    /** The shift asked for in the date sheet, in minutes: [hours] and [minutes] as typed, earlier or later. Null when not a number. */
    fun shiftMinutes(hours: String, minutes: String, earlier: Boolean): Int? {
        val h = hours.trim().ifEmpty { "0" }.toIntOrNull() ?: return null
        val m = minutes.trim().ifEmpty { "0" }.toIntOrNull() ?: return null
        if (h < 0 || m < 0 || (h == 0 && m == 0)) return null
        return (h * 60 + m) * if (earlier) -1 else 1
    }

    /** An auto album's rules as the server takes them: empty ones dropped, `match` only when there is more than one rule to match. */
    fun cleanRules(rules: Map<String, String>): Map<String, String> {
        val set = rules.filter { (k, v) -> v.isNotBlank() && k != "match" && !(k == "favourite" && v != "true") }
        return if (set.size > 1 && rules["match"] == "any") set + ("match" to "any") else set
    }

    /** One line of what an auto album gathers, for its rules row. */
    fun rulesLine(rules: Map<String, String>): String {
        val set = cleanRules(rules)
        if (set.isEmpty()) return "No rules yet: it gathers nothing"
        val parts = set.filterKeys { it != "match" }.map { (k, v) -> when (k) {
            "favourite" -> "favourites"
            "kind" -> if (v == "video") "videos" else "photos"
            "month" -> runCatching { java.time.Month.of(v.toInt()).getDisplayName(TextStyle.FULL, Locale.ENGLISH) }.getOrDefault(v)
            "date_from" -> "from $v"; "date_to" -> "to $v"; "gps" -> if (v == "yes") "with a place" else "without a place"
            "path" -> "in “$v”"; "duration_min" -> "at least ${v}s"; "duration_max" -> "at most ${v}s"
            else -> v
        } }
        return parts.joinToString(if (set["match"] == "any") " or " else ", ")
    }

    /**
     * The days "On this day" looks at: today's date in each earlier year that has anything in that month (the server's /months, YYYY-MM),
     * newest year first. 29 February is looked for only in leap years.
     */
    fun onThisDay(months: List<String>, today: LocalDate): List<String> {
        val have = months.toSet()
        return have.mapNotNull { it.take(4).toIntOrNull() }.distinct().filter { it < today.year }.sortedDescending().mapNotNull { year ->
            runCatching { today.withYear(year) }.getOrNull()?.takeIf { it.dayOfMonth == today.dayOfMonth && "%04d-%02d".format(year, today.monthValue) in have }?.toString()
        }
    }

    /** "3 years ago" over an On this day picture. */
    fun yearsAgo(day: String, today: LocalDate): String {
        val n = today.year - (day.take(4).toIntOrNull() ?: today.year)
        return if (n == 1) "1 year ago" else "$n years ago"
    }

    /** The figures of a year (or month) in review, worked out from the server's items taken in it. */
    data class Review(
        val photos: Int, val videos: Int, val videoSeconds: Double, val days: Int, val favourites: Int, val raw: Int,
        val busiestMonth: Pair<Int, Int>?, val busiestDay: Pair<String, Int>?, val topPlace: Pair<String, Int>?, val topCamera: Pair<String, Int>?,
        val places: List<Pair<String, Int>>, val months: List<Pair<Int, Int>>, val cameras: List<Pair<String, Int>>, val persona: String, val personaLine: String,
    )

    fun review(items: List<org.curodav.sdk.Capture>): Review? {
        if (items.isEmpty()) return null
        fun <K> top(by: (org.curodav.sdk.Capture) -> K?): List<Pair<K, Int>> =
            items.mapNotNull(by).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
        val photos = items.count { !it.video }
        val videos = items.count { it.video }
        val seconds = items.filter { it.video }.sumOf { it.duration }
        val places = top { it.place.ifBlank { null } }
        val cameras = top { it.camera.ifBlank { null } }
        val days = top { it.taken_day.ifBlank { null } }
        val months = top { it.taken_day.drop(5).take(2).toIntOrNull()?.takeIf { m -> m in 1..12 } }
        val busiest = days.firstOrNull()
        val (persona, line) = when {
            places.size >= 10 -> "The Wanderer" to "${places.size} different places. Your camera has more stamps than your passport."
            busiest != null && busiest.second >= 100 -> "The Burst Shooter" to "${busiest.second} shots in one day. Somewhere a shutter is still recovering."
            videos * 3 >= items.size && videos >= 10 -> "The Director" to "${videos} videos. Every moment deserved a sequel."
            days.size >= 200 -> "The Daily Diarist" to "Pictures on ${days.size} different days. A visual diary, kept without trying."
            items.count { it.favourite } * 5 >= items.size && items.size >= 20 -> "The Connoisseur" to "One in five earned a heart. High standards, higher hit rate."
            else -> "The Keeper of Moments" to "Not everything, just the bits worth keeping."
        }
        return Review(photos, videos, seconds, days.size, items.count { it.favourite }, items.count { it.raw }, months.firstOrNull(), busiest, places.firstOrNull(),
            cameras.firstOrNull(), places.take(5), months.take(5), cameras.take(5), persona, line)
    }

    /** The grid allows 2 to [MAX_COLUMNS] per row; from [MONTHLY_AT] on it is grouped by month, since a day's row would be mostly empty. */
    const val MAX_COLUMNS = 10
    const val MONTHLY_AT = 7

    /** The grid button's next density: 3, 5, 8, then back to 3. */
    fun nextDensity(columns: Int): Int = listOf(3, 5, 8).firstOrNull { it > columns } ?: 3

    /** What a grid groups under: the day (YYYY-MM-DD), or its month (YYYY-MM) in a dense grid. */
    fun groupKey(day: String, columns: Int): String = if (columns >= MONTHLY_AT && day.length >= 7) day.take(7) else day

    /** The heading of a group: a month's name for YYYY-MM, else the day's. */
    fun groupLabel(key: String, today: LocalDate = LocalDate.now()): String = if (key.length == 7) monthLabel(key) else dayLabel(key, today)

    /** The backup folders after the folder row's switch: [current] null means the camera's own ([defaults]) until something is chosen. */
    fun syncFolder(current: Set<String>?, defaults: Set<String>, id: String, on: Boolean): Set<String> =
        (current ?: defaults).let { if (on) it + id else it - id }

    /** One upload asked for by hand: a content or file address, and the phone item's hash key when it is one of the phone's own. */
    data class Upload(val uri: String, val hashKey: String = "")

    /** The upload list as kept on disk between the screen and the worker: one "address<TAB>key" per line. */
    fun uploadLines(items: List<Upload>): String = items.joinToString("\n") { "${it.uri}\t${it.hashKey}" }

    fun parseUploads(text: String): List<Upload> = text.lines().filter { it.isNotBlank() }.map { line ->
        val tab = line.indexOf('\t')
        if (tab < 0) Upload(line.trim()) else Upload(line.substring(0, tab), line.substring(tab + 1).trim())
    }.distinctBy { it.uri }

    /** The filters of a search, without empty ones; `favourites` and `kind` set by chips. */
    fun cleanFilters(filters: Map<String, String>): Map<String, String> = filters.filterValues { it.isNotBlank() }

    /** What a chip shows for a filter. */
    fun filterLabel(key: String, value: String, albumName: (String) -> String = { it }): String = when (key) {
        "kind" -> if (value == "video") "Videos" else "Photos"
        "favourites" -> "Favourites"
        "from" -> "From $value"
        "to" -> "To $value"
        "album" -> albumName(value)
        "folder" -> value.substringAfterLast('/')
        "q" -> "“$value”"
        "shape" -> value.replaceFirstChar { it.uppercase() }
        else -> value
    }
}
