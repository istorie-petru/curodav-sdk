package org.curodav.mini.phone

import android.provider.CalendarContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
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

    val calendarAccountType = CalendarContract.ACCOUNT_TYPE_LOCAL
}
