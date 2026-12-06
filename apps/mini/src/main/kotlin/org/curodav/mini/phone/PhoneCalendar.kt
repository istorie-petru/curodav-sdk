package org.curodav.mini.phone

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import org.curodav.sdk.EventItem

/**
 * Curodav's events in Android's calendar, in a calendar of their own (a local account, so no other calendar is touched). Android's copy is
 * read-only in spirit: the next read overwrites an edit made there. Watches and the stock Calendar app show it.
 */
object PhoneCalendar {
    const val NAME = "Curodav"

    private fun syncAdapter(uri: android.net.Uri) = uri.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, NAME).appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, Mapping.calendarAccountType).build()

    private fun calendarId(context: Context, create: Boolean): Long? {
        val resolver = context.contentResolver
        resolver.query(syncAdapter(CalendarContract.Calendars.CONTENT_URI), arrayOf(CalendarContract.Calendars._ID), null, null, null)?.use { if (it.moveToFirst()) return it.getLong(0) }
        if (!create) return null
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, NAME); put(CalendarContract.Calendars.ACCOUNT_TYPE, Mapping.calendarAccountType)
            put(CalendarContract.Calendars.NAME, NAME); put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "Curodav"); put(CalendarContract.Calendars.OWNER_ACCOUNT, NAME)
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_READ); put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF2E7D32.toInt())
            put(CalendarContract.Calendars.VISIBLE, 1); put(CalendarContract.Calendars.SYNC_EVENTS, 1)
        }
        return resolver.insert(syncAdapter(CalendarContract.Calendars.CONTENT_URI), values)?.let { ContentUris.parseId(it) }
    }

    /** Makes Android's calendar hold exactly `events`. */
    fun write(context: Context, events: List<EventItem>) {
        val calendar = calendarId(context, true) ?: return
        val resolver = context.contentResolver
        val uri = syncAdapter(CalendarContract.Events.CONTENT_URI)
        val held = HashMap<String, Pair<Long, String>>()
        resolver.query(uri, arrayOf(CalendarContract.Events._ID, CalendarContract.Events._SYNC_ID, CalendarContract.Events.SYNC_DATA1), "${CalendarContract.Events.CALENDAR_ID} = ?", arrayOf(calendar.toString()), null)?.use {
            while (it.moveToNext()) held[it.getString(1).orEmpty()] = it.getLong(0) to it.getString(2).orEmpty()
        }
        val wanted = events.filter { Mapping.times(it) != null }.associateBy { it.uid }
        val ops = ArrayList<ContentProviderOperation>()
        fun delete(id: Long) { ops += ContentProviderOperation.newDelete(uri).withSelection("${CalendarContract.Events._ID} = ?", arrayOf(id.toString())).build() }
        for ((uid, pair) in held) if (uid !in wanted) delete(pair.first)
        for (e in wanted.values) {
            val stamp = e.updated_at.orEmpty() + e.start_at + e.end_at
            val old = held[e.uid]
            if (old != null && old.second == stamp) continue
            if (old != null) delete(old.first)
            val t = Mapping.times(e)!!
            ops += ContentProviderOperation.newInsert(uri).withValue(CalendarContract.Events.CALENDAR_ID, calendar).withValue(CalendarContract.Events._SYNC_ID, e.uid)
                .withValue(CalendarContract.Events.SYNC_DATA1, stamp).withValue(CalendarContract.Events.TITLE, e.title).withValue(CalendarContract.Events.DESCRIPTION, e.description)
                .withValue(CalendarContract.Events.EVENT_LOCATION, e.location).withValue(CalendarContract.Events.DTSTART, t.start).withValue(CalendarContract.Events.DTEND, t.end)
                .withValue(CalendarContract.Events.ALL_DAY, if (t.allDay) 1 else 0).withValue(CalendarContract.Events.EVENT_TIMEZONE, t.zone).build()
            if (ops.size > 300) { resolver.applyBatch(CalendarContract.AUTHORITY, ops); ops.clear() }
        }
        if (ops.isNotEmpty()) resolver.applyBatch(CalendarContract.AUTHORITY, ops)
    }

    /** Takes the whole Curodav calendar out of Android. */
    fun remove(context: Context) {
        runCatching { context.contentResolver.delete(syncAdapter(CalendarContract.Calendars.CONTENT_URI), null, null) }
    }
}
