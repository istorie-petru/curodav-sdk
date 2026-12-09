package org.curodav.mini.phone

import android.provider.CalendarContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.curodav.sdk.EventItem

/** The pure part of writing into Android: how Curodav's words become Android's kinds and times. */
object Mapping {
    fun phoneKind(type: String) = when (type.lowercase()) {
        "mobile", "cell" -> Phone.TYPE_MOBILE; "home" -> Phone.TYPE_HOME; "work" -> Phone.TYPE_WORK; "fax" -> Phone.TYPE_FAX_WORK; else -> Phone.TYPE_OTHER
    }
    fun emailKind(type: String) = when (type.lowercase()) { "home" -> Email.TYPE_HOME; "work" -> Email.TYPE_WORK; "mobile" -> Email.TYPE_MOBILE; else -> Email.TYPE_OTHER }
    fun addressKind(type: String) = when (type.lowercase()) { "home" -> StructuredPostal.TYPE_HOME; "work" -> StructuredPostal.TYPE_WORK; else -> StructuredPostal.TYPE_OTHER }

    /** Android keeps a birthday as `1990-05-17`, or `--05-17` without a year, the same as the server. */
    fun birthday(text: String) = text.takeIf { Regex("""(\d{4}|-)-\d{2}-\d{2}""").matches(it) }

    /** `start`, `end` in milliseconds and the zone the event is kept in; a day-long event is kept in UTC, its end the day after. */
    data class Times(val start: Long, val end: Long, val allDay: Boolean, val zone: String)

    fun times(event: EventItem, zone: ZoneId = ZoneId.systemDefault()): Times? {
        val start = event.start_at?.takeIf { it.isNotBlank() } ?: return null
        val end = event.end_at?.takeIf { it.isNotBlank() } ?: start
        return runCatching {
            if (event.all_day || start.length == 10) {
                val first = LocalDate.parse(start.take(10))
                val last = LocalDate.parse(end.take(10)).let { if (it.isBefore(first)) first else it }
                Times(first.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), last.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), true, "UTC")
            } else {
                val from = LocalDateTime.parse(start).atZone(zone).toInstant().toEpochMilli()
                val to = LocalDateTime.parse(end).atZone(zone).toInstant().toEpochMilli().coerceAtLeast(from)
                Times(from, to, false, zone.id)
            }
        }.getOrNull()
    }

    /** Where the calendar lived before 5.4.1: a local account, read only. Only looked up to take it away. */
    val oldCalendarAccountType = CalendarContract.ACCOUNT_TYPE_LOCAL

    /** The server's `start_at` and `end_at` for an event as Android keeps it; the end comes from `end` or, failing that, `duration`. */
    data class Span(val start: String, val end: String, val allDay: Boolean)

    fun span(start: Long, end: Long?, duration: String?, allDay: Boolean, zone: ZoneId = ZoneId.systemDefault()): Span {
        val stop = (end?.takeIf { it > 0 } ?: duration?.let { length(it) }?.let { start + it } ?: start).coerceAtLeast(start)
        return if (allDay) {
            val first = Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC).toLocalDate()
            // Android's end is the day after; the server's is the last day.
            val last = Instant.ofEpochMilli(stop).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1).let { if (it.isBefore(first)) first else it }
            Span(first.toString(), last.toString(), true)
        } else {
            fun text(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime().let { String.format(java.util.Locale.ROOT, "%sT%02d:%02d", it.toLocalDate(), it.hour, it.minute) }
            Span(text(start), text(stop), false)
        }
    }

    /** An RFC 5545 duration as Android writes it (`P3600S`, `PT1H`, `P1D`, `P2W`) in milliseconds, or null. */
    fun length(text: String): Long? {
        val t = text.trim().uppercase()
        Regex("""P(\d+)S""").matchEntire(t)?.let { return it.groupValues[1].toLong() * 1000 }
        Regex("""P(\d+)W""").matchEntire(t)?.let { return it.groupValues[1].toLong() * 7 * 86_400_000 }
        Regex("""P(\d+)D(T.+)?""").matchEntire(t)?.let { m ->
            val rest = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { runCatching { Duration.parse("P$it").toMillis() }.getOrNull() ?: return null } ?: 0
            return m.groupValues[1].toLong() * 86_400_000 + rest
        }
        return runCatching { Duration.parse(t).toMillis() }.getOrNull()
    }
}
