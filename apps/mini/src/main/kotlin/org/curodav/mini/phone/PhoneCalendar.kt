package org.curodav.mini.phone

import android.accounts.Account
import android.app.Service
import android.content.AbstractThreadedSyncAdapter
import android.content.ContentProviderClient
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SyncResult
import android.os.Bundle
import android.os.IBinder
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.mini.tasks.data.Op
import org.curodav.sdk.ApiException
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.EventItem
import org.curodav.sdk.changeEvent
import org.curodav.sdk.createEvent
import org.curodav.sdk.deleteEvent
import org.curodav.sdk.events

/**
 * Curodav's events in Android's calendar, in a calendar of the Curodav account (see [PhoneAccount]). It replaces Radicale and DAVx5:
 * Android syncs it in the background every few hours and soon after an edit, and watches and the stock Calendar app show it.
 *
 * Two-way: an event added, changed or deleted in Android's Calendar app goes to the server on the next sync. Each row remembers what
 * the server last sent (SYNC_DATA2), so only the fields edited in Android are sent. What the server refuses, such as moving an exam or
 * deleting a class, is put back from the server and named under the switch in Mini. Repeating events made in Android stay on the
 * phone: the server keeps each occurrence as an event of its own, and makes repeats in Mini.
 */
object PhoneCalendar {
    const val NAME = PhoneAccount.NAME

    /** Under the switch in Mini: what the last sync put back or kept on the phone. */
    const val NOTE = "calendar_note"

    /** Mini, Android's sync and the switch all write; one at a time, or an event could be written twice. */
    private val writing = Any()

    private fun syncAdapter(uri: android.net.Uri, type: String = PhoneAccount.TYPE) = uri.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, NAME).appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, type).build()

    private fun prefs(context: Context) = context.getSharedPreferences("settings_phone", Context.MODE_PRIVATE)

    private fun calendarId(context: Context, create: Boolean): Long? {
        val resolver = context.contentResolver
        val mine = "${CalendarContract.Calendars.ACCOUNT_NAME} = ? AND ${CalendarContract.Calendars.ACCOUNT_TYPE} = ?"
        resolver.query(syncAdapter(CalendarContract.Calendars.CONTENT_URI), arrayOf(CalendarContract.Calendars._ID), mine, arrayOf(NAME, PhoneAccount.TYPE), null)?.use { if (it.moveToFirst()) return it.getLong(0) }
        if (!create) return null
        dropOld(context)
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, NAME); put(CalendarContract.Calendars.ACCOUNT_TYPE, PhoneAccount.TYPE)
            put(CalendarContract.Calendars.NAME, NAME); put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "Curodav"); put(CalendarContract.Calendars.OWNER_ACCOUNT, NAME)
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER); put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF2E7D32.toInt())
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, ZoneId.systemDefault().id)
            put(CalendarContract.Calendars.VISIBLE, 1); put(CalendarContract.Calendars.SYNC_EVENTS, 1)
        }
        return resolver.insert(syncAdapter(CalendarContract.Calendars.CONTENT_URI), values)?.let { ContentUris.parseId(it) }
    }

    /** Before 5.4.1 the calendar was a read-only one in a local account; it goes when the new one is made, so no event shows twice. */
    private fun dropOld(context: Context) {
        runCatching { context.contentResolver.delete(syncAdapter(CalendarContract.Calendars.CONTENT_URI, Mapping.oldCalendarAccountType), null, null) }
    }

    /** What one sync did with the edits made in Android. */
    data class Report(val sent: Int = 0, val putBack: List<String> = emptyList(), val kept: Int = 0) {
        val note: String get() = listOfNotNull(
            putBack.takeIf { it.isNotEmpty() }?.let { "The server keeps ${it.joinToString(", ")} as it was, so Android shows it again" },
            "Repeating events made in Android stay on this phone; make repeats in Mini".takeIf { kept > 0 },
        ).joinToString(". ")
    }

    /**
     * Android's sync: sends the edits made in Android, then reads the server's events from two months back to a year ahead and writes
     * them. Null when the switch in Mini is off or the phone is not paired.
     */
    fun sync(context: Context): Report? {
        if (!prefs(context).getBoolean("calendar", false)) return null
        val connection = ConnectionStore(context).load() ?: return null
        val client = CurodavClient(connection)
        try {
            val today = LocalDate.now()
            synchronized(writing) {
                PhoneAccount.ensure(context, CalendarContract.AUTHORITY)
                val calendar = calendarId(context, true) ?: return null
                val report = upload(context, calendar, client)
                val list = runBlocking { client.events(today.minusDays(62).toString(), today.plusDays(400).toString()) }
                write(context, calendar, list)
                if (report.sent > 0 || report.putBack.isNotEmpty() || report.kept > 0) prefs(context).edit().putString(NOTE, report.note).apply()
                return report
            }
        } finally { client.close() }
    }

    /**
     * Makes Android's calendar hold `events`, as Mini's agenda last read them, keeping every edit made in Android that is not sent yet.
     * When there is one, Android is asked to sync now, which sends it.
     */
    fun write(context: Context, events: List<EventItem>) {
        val pending = synchronized(writing) {
            PhoneAccount.ensure(context, CalendarContract.AUTHORITY)
            val calendar = calendarId(context, true) ?: return
            write(context, calendar, events)
        }
        if (pending) PhoneAccount.syncNow(CalendarContract.AUTHORITY)
    }

    /** Makes the account and calendar, and asks Android to sync them now. */
    fun syncSoon(context: Context) {
        synchronized(writing) {
            PhoneAccount.ensure(context, CalendarContract.AUTHORITY)
            calendarId(context, true)
        }
        PhoneAccount.syncNow(CalendarContract.AUTHORITY)
    }

    /** Returns whether an edit made in Android waits to be sent. */
    private fun write(context: Context, calendar: Long, events: List<EventItem>): Boolean {
        val resolver = context.contentResolver
        val uri = syncAdapter(Events.CONTENT_URI)
        class Held(val id: Long, val stamp: String, val edited: Boolean)
        val held = HashMap<String, Held>()
        var pending = false
        resolver.query(uri, arrayOf(Events._ID, Events._SYNC_ID, Events.SYNC_DATA1, Events.DIRTY, Events.DELETED), "${Events.CALENDAR_ID} = ?", arrayOf(calendar.toString()), null)?.use {
            while (it.moveToNext()) {
                val edited = it.getInt(3) == 1 || it.getInt(4) == 1
                if (edited) pending = true
                // A row without the server's uid was made in Android: it is sent, or, repeating, stays on the phone.
                val uid = it.getString(1) ?: continue
                held[uid] = Held(it.getLong(0), it.getString(2).orEmpty(), edited)
            }
        }
        // Events Mini has not sent yet carry a made-up uid; they come with the server's own once sent.
        val wanted = events.filter { !it.uid.startsWith(Op.LOCAL) && Mapping.times(it) != null }.associateBy { it.uid }
        val ops = ArrayList<ContentProviderOperation>()
        fun flush() { if (ops.isNotEmpty()) resolver.applyBatch(CalendarContract.AUTHORITY, ops); ops.clear() }
        for ((uid, h) in held) if (uid !in wanted && !h.edited) ops += ContentProviderOperation.newDelete(uri).withSelection("${Events._ID} = ?", arrayOf(h.id.toString())).build()
        for (e in wanted.values) {
            val old = held[e.uid]
            if (old != null && old.edited) continue
            val stamp = e.updated_at.orEmpty() + e.start_at + e.end_at
            if (old != null && old.stamp == stamp) continue
            val t = Mapping.times(e)!!
            val values = ContentValues().apply {
                put(Events.TITLE, e.title); put(Events.DESCRIPTION, e.description); put(Events.EVENT_LOCATION, e.location)
                put(Events.DTSTART, t.start); put(Events.DTEND, t.end); putNull(Events.DURATION); putNull(Events.RRULE)
                put(Events.ALL_DAY, if (t.allDay) 1 else 0); put(Events.EVENT_TIMEZONE, t.zone)
                put(Events.SYNC_DATA1, stamp); put(Events.SYNC_DATA2, sentFields(e).toString())
            }
            ops += if (old != null) ContentProviderOperation.newUpdate(uri).withSelection("${Events._ID} = ?", arrayOf(old.id.toString())).withValues(values).build()
            else ContentProviderOperation.newInsert(uri).withValues(values).withValue(Events.CALENDAR_ID, calendar).withValue(Events._SYNC_ID, e.uid)
                .withValue(Events.ORGANIZER, NAME).build()
            if (ops.size > 300) flush()
        }
        flush()
        return pending
    }

    /**
     * The fields Android can change, as the upload reads them back from Android: the times go through Android's own form first, so
     * `09:00:00` and `09:00` are the same and an untouched event never looks moved.
     */
    fun sentFields(e: EventItem): JsonObject {
        val t = Mapping.times(e)
        val span = t?.let { Mapping.span(it.start, it.end, null, it.allDay) }
        return fields(e.title, e.description, e.location, span?.start ?: e.start_at.orEmpty(), span?.end ?: e.end_at.orEmpty(), span?.allDay ?: e.all_day)
    }

    fun fields(title: String, description: String, location: String, start: String, end: String, allDay: Boolean) = JsonObject(mapOf(
        "title" to JsonPrimitive(title), "description" to JsonPrimitive(description), "location" to JsonPrimitive(location),
        "start_at" to JsonPrimitive(start), "end_at" to JsonPrimitive(end), "all_day" to JsonPrimitive(allDay),
    ))

    private val times = setOf("start_at", "end_at", "all_day")

    /** What changed from `before` to `now`; the times travel together, as in Mini's own event form. */
    fun changed(before: JsonObject, now: JsonObject): JsonObject {
        val moved = times.any { before[it] != now[it] }
        return JsonObject(now.filter { (k, v) -> before[k] != v || moved && k in times })
    }

    /** Sends each event added, changed or deleted in Android. A network failure stops it, to try again on the next sync. */
    private fun upload(context: Context, calendar: Long, client: CurodavClient): Report {
        val resolver = context.contentResolver
        val uri = syncAdapter(Events.CONTENT_URI)
        var sent = 0
        var kept = 0
        val putBack = ArrayList<String>()
        fun row(id: Long) = ContentUris.withAppendedId(uri, id)
        fun clean(id: Long, values: ContentValues = ContentValues()) { values.put(Events.DIRTY, 0); resolver.update(row(id), values, null, null) }
        /** The server's copy is written again by the download that follows. */
        fun redo(id: Long) = clean(id, ContentValues().apply { put(Events.SYNC_DATA1, "") })
        /** A refusal such as a class that cannot be deleted; anything else, such as the server being down, is tried again later. */
        fun refused(e: ApiException) = e.status in 400..499 && e.status != 401 && e.status != 403
        val columns = arrayOf(Events._ID, Events._SYNC_ID, Events.DELETED, Events.TITLE, Events.DESCRIPTION, Events.EVENT_LOCATION, Events.DTSTART, Events.DTEND,
            Events.DURATION, Events.ALL_DAY, Events.RRULE, Events.ORIGINAL_ID, Events.SYNC_DATA2)
        resolver.query(uri, columns, "${Events.CALENDAR_ID} = ? AND (${Events.DIRTY} = 1 OR ${Events.DELETED} = 1)", arrayOf(calendar.toString()), null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val uid = c.getString(1)
                val title = c.getString(3).orEmpty().ifBlank { "an event" }
                try {
                    when {
                        c.getInt(2) == 1 -> {
                            var gone = true
                            if (uid != null) try { runBlocking { client.deleteEvent(uid) } } catch (e: ApiException) {
                                if (e.status != 404) { if (!refused(e)) throw e; gone = false; putBack += title }
                            }
                            // Out of Android either way; a refused delete comes back with the download.
                            resolver.delete(row(id), null, null)
                            if (gone) sent++
                        }
                        !c.getString(10).isNullOrBlank() || !c.isNull(11) -> {
                            if (uid != null) { redo(id); putBack += title } else { clean(id); kept++ }
                        }
                        else -> {
                            val span = Mapping.span(c.getLong(6), if (c.isNull(7)) null else c.getLong(7), c.getString(8), c.getInt(9) == 1)
                            val now = fields(c.getString(3).orEmpty(), c.getString(4).orEmpty(), c.getString(5).orEmpty(), span.start, span.end, span.allDay)
                            val before = c.getString(12)?.let { runCatching { Json.parseToJsonElement(it) as JsonObject }.getOrNull() }
                            fun create() {
                                val made = runBlocking { client.createEvent(now) }
                                clean(id, ContentValues().apply { put(Events._SYNC_ID, made.uid); put(Events.SYNC_DATA1, ""); put(Events.ORGANIZER, NAME) })
                                sent++
                            }
                            if (uid == null) {
                                try { create() } catch (e: ApiException) { if (!refused(e)) throw e; resolver.delete(row(id), null, null); putBack += title }
                            } else {
                                val fields = changed(before ?: JsonObject(emptyMap()), now)
                                if (fields.isEmpty()) clean(id)
                                else try { runBlocking { client.changeEvent(uid, fields) }; redo(id); sent++ } catch (e: ApiException) {
                                    when {
                                        // Deleted on the server meanwhile: the edit made in Android is kept as a new event.
                                        e.status == 404 -> create()
                                        refused(e) -> { redo(id); putBack += title }
                                        else -> throw e
                                    }
                                }
                            }
                        }
                    }
                } catch (e: ApiException) {
                    if (refused(e)) { redo(id); putBack += title } else throw e
                }
            }
        }
        return Report(sent, putBack.distinct(), kept)
    }

    /** Takes the Curodav calendar out of Android; the account stays while the contacts use it. */
    fun remove(context: Context) {
        synchronized(writing) {
            runCatching { context.contentResolver.delete(syncAdapter(CalendarContract.Calendars.CONTENT_URI), null, null) }
            dropOld(context)
            prefs(context).edit().remove(NOTE).apply()
            PhoneAccount.release(context, CalendarContract.AUTHORITY)
        }
    }
}

/** Android's calendar sync for the Curodav account; Android runs it every few hours and soon after an edit in its Calendar app. */
class CalendarSyncService : Service() {
    private val adapter by lazy {
        object : AbstractThreadedSyncAdapter(this, false) {
            override fun onPerformSync(account: Account?, extras: Bundle?, authority: String?, provider: ContentProviderClient?, syncResult: SyncResult?) {
                try {
                    PhoneCalendar.sync(context)
                } catch (e: IOException) {
                    syncResult?.stats?.let { it.numIoExceptions++ }
                } catch (e: ApiException) {
                    if (e.status == 401 || e.status == 403) syncResult?.stats?.let { it.numAuthExceptions++ } else syncResult?.stats?.let { it.numIoExceptions++ }
                } catch (e: Exception) {
                    syncResult?.let { it.databaseError = true }
                }
            }
        }
    }
    override fun onBind(intent: Intent?): IBinder? = adapter.syncAdapterBinder
}
