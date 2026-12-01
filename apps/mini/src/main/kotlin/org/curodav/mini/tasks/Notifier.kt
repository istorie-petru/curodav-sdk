package org.curodav.mini.tasks

import org.curodav.mini.R
import org.curodav.mini.MainActivity
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.design.CurodavChannel
import org.curodav.design.CurodavNotify
import org.curodav.mini.tasks.data.Cache
import org.curodav.mini.tasks.data.Data
import org.curodav.mini.tasks.data.Dates
import org.curodav.mini.tasks.data.Planned
import org.curodav.mini.tasks.data.ReminderKind
import org.curodav.mini.tasks.data.Reminders
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.ReminderSettings
import org.curodav.sdk.changeTask
import org.curodav.sdk.checkInReminders
import org.curodav.sdk.events
import org.curodav.sdk.habits
import org.curodav.sdk.spaces
import org.curodav.sdk.tasks
import org.curodav.sdk.timeBlocks
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

private const val GROUP = "org.curodav.mini.tasks.reminders"
private val CHANNELS = mapOf(
    ReminderKind.Event to CurodavChannel("events", "Events", "When an event is about to start", important = true),
    ReminderKind.Task to CurodavChannel("tasks", "Tasks", "When a task with a time is due", important = true),
    ReminderKind.Digest to CurodavChannel("digest", "Morning digest", "What the day holds, once in the morning"),
    ReminderKind.Habit to CurodavChannel("habits", "Habits", "At a habit's own time"),
    ReminderKind.Overdue to CurodavChannel("overdue", "Overdue tasks", "One evening line when tasks are late"),
    ReminderKind.Block to CurodavChannel("blocks", "Sleep and leisure", "When sleep or leisure time starts"),
)

/** Sleep and leisure time; a server older than the phone has none to give. */
suspend fun blocks(client: CurodavClient): List<org.curodav.sdk.TimeBlock> =
    try { client.timeBlocks() } catch (e: org.curodav.sdk.ApiException) { emptyList() }

/** The phone's own reminders: planned from the offline copy, scheduled as alarms, and replanned after every sync. */
object PhoneReminders {
    private val json = Json { ignoreUnknownKeys = true }
    private fun prefs(context: Context) = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun settings(context: Context): ReminderSettings =
        prefs(context).getString("settings", null)?.let { runCatching { json.decodeFromString(ReminderSettings.serializer(), it) }.getOrNull() } ?: ReminderSettings()

    fun keepSettings(context: Context, settings: ReminderSettings) = prefs(context).edit().putString("settings", json.encodeToString(ReminderSettings.serializer(), settings)).apply()

    fun lead(context: Context) = prefs(context).getInt("lead", 10)
    fun setLead(context: Context, minutes: Int) { prefs(context).edit().putInt("lead", minutes).apply(); reschedule(context) }

    fun data(context: Context): Data = org.curodav.mini.tasks.data.Queue.overlay(Cache(File(context.filesDir, "cache.json")).load(), Pending.box(context).ops.value)

    /** Cancels what was set before and sets the alarms of the next two days; a reminder already shown is not set again. */
    fun reschedule(context: Context, data: Data = data(context)) {
        val prefs = prefs(context)
        val alarms = context.getSystemService(AlarmManager::class.java)
        prefs.getStringSet("scheduled", emptySet())!!.forEach { alarms.cancel(alarmIntent(context, it, null)) }
        if (ConnectionStore(context).load() == null) { prefs.edit().putStringSet("scheduled", emptySet()).apply(); return }
        CurodavNotify.channels(context, CHANNELS.values.toList())
        val now = LocalDateTime.now()
        val shownDays = prefs.getStringSet("shown", emptySet())!!
        val shown = shownDays.map { it.substringAfter('|') }.toSet()
        val planned = Reminders.plan(data, settings(context), now, lead(context)).filter { it.key !in shown }
        planned.forEach { p ->
            val at = p.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val intent = alarmIntent(context, p.key, p)
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
            else alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 5 * 60_000L, intent)
        }
        // What was shown in the last three days is enough to never show one twice.
        val since = LocalDate.now().minusDays(3).toEpochDay()
        val keep = shownDays.filter { (it.substringBefore('|').toLongOrNull() ?: 0) >= since }.toSet()
        prefs.edit().putStringSet("scheduled", planned.map { it.key }.toSet()).putStringSet("shown", keep).apply()
    }

    private fun alarmIntent(context: Context, key: String, p: Planned?): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.SHOW).setData(Uri.parse("reminder://$key"))
        if (p != null) intent.putExtra("kind", p.kind.name).putExtra("title", p.title).putExtra("body", p.body).putExtra("uid", p.uid)
            .putExtra("place", p.place).putExtra("lines", p.lines.toTypedArray()).putExtra("at", p.at.toString())
        return PendingIntent.getBroadcast(context, key.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun markShown(context: Context, key: String) {
        val prefs = prefs(context)
        prefs.edit().putStringSet("shown", prefs.getStringSet("shown", emptySet())!! + "${LocalDate.now().toEpochDay()}|$key").apply()
    }

    /** Tells the server which types this phone makes now, and keeps the web's reminder settings it answers with. */
    suspend fun checkIn(context: Context, client: CurodavClient) {
        val answer = client.checkInReminders(Reminders.handled(settings(context)))
        keepSettings(context, answer)
        // The answer may switch a type on or off; ask again only for what it allows.
        if (Reminders.handled(answer) != Reminders.handled(settings(context))) client.checkInReminders(Reminders.handled(answer))
    }

    fun start(context: Context) {
        val work = PeriodicWorkRequestBuilder<ReminderSyncWorker>(3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("reminder-sync", ExistingPeriodicWorkPolicy.KEEP, work)
        reschedule(context)
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork("reminder-sync")
        reschedule(context)
    }

    fun show(context: Context, intent: Intent) {
        val key = intent.data?.toString()?.removePrefix("reminder://") ?: return
        val kind = runCatching { ReminderKind.valueOf(intent.getStringExtra("kind")!!) }.getOrNull() ?: return
        val title = intent.getStringExtra("title").orEmpty()
        val body = intent.getStringExtra("body").orEmpty()
        val uid = intent.getStringExtra("uid").orEmpty()
        val lines = intent.getStringArrayExtra("lines").orEmpty()
        val id = key.hashCode()
        val builder = CurodavNotify.builder(context, CHANNELS.getValue(kind).id, R.drawable.ic_notification, GROUP)
            .setContentTitle(title).setContentText(body)
            .setContentIntent(openApp(context, when (kind) { ReminderKind.Task -> "task/$uid"; ReminderKind.Habit -> "habit/$uid"; ReminderKind.Overdue -> "tasks"; else -> "agenda" }, id))
        intent.getStringExtra("at")?.let { runCatching { LocalDateTime.parse(it).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull() }?.let { builder.setWhen(it) }
        if (lines.isNotEmpty()) builder.setStyle(Notification.InboxStyle().also { s -> lines.take(7).forEach { s.addLine(it) }; if (lines.size > 7) s.setSummaryText("and ${lines.size - 7} more") })
        else builder.setStyle(Notification.BigTextStyle().bigText(body))
        fun action(label: String, what: String) = builder.addAction(Notification.Action.Builder(null, label, actionIntent(context, what, key, intent)).build())
        when (kind) {
            ReminderKind.Event -> {
                intent.getStringExtra("place")?.takeIf { it.isNotBlank() }?.let { place ->
                    builder.addAction(Notification.Action.Builder(null, "Directions", PendingIntent.getActivity(context, id + 1,
                        Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))), PendingIntent.FLAG_IMMUTABLE)).build())
                }
                action("Snooze 10 min", ReminderReceiver.SNOOZE_SHORT)
            }
            ReminderKind.Task -> { action("Done", ReminderReceiver.DONE); action("Snooze 1 h", ReminderReceiver.SNOOZE_LONG); action("Tomorrow", ReminderReceiver.TOMORROW) }
            ReminderKind.Habit -> { action("Done", ReminderReceiver.HABIT_DONE); action("Skip today", ReminderReceiver.SKIP) }
            else -> Unit
        }
        if (kind == ReminderKind.Event || kind == ReminderKind.Task) builder.setCategory(Notification.CATEGORY_REMINDER)
        CurodavNotify.show(context, id, builder.build(), GROUP, R.drawable.ic_notification, "Tasks")
        markShown(context, key)
    }

    private fun actionIntent(context: Context, what: String, key: String, shown: Intent): PendingIntent {
        val intent = Intent(shown).setClass(context, ReminderReceiver::class.java).setAction(what).setData(Uri.parse("reminder://$key"))
        return PendingIntent.getBroadcast(context, (what + key).hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Shows the same reminder again later, as a one-off alarm. */
    fun snooze(context: Context, intent: Intent, minutes: Long) {
        val key = intent.data?.toString()?.removePrefix("reminder://") ?: return
        val later = Intent(intent).setClass(context, ReminderReceiver::class.java).setAction(ReminderReceiver.SHOW).setData(Uri.parse("reminder://$key:snoozed"))
        val at = System.currentTimeMillis() + minutes * 60_000
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at,
            PendingIntent.getBroadcast(context, ("snooze$key").hashCode(), later, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
}

fun openApp(context: Context, what: String, request: Int): PendingIntent = PendingIntent.getActivity(context, request,
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("curodav-productivity://$what")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

/** Shows a reminder when its alarm goes off, answers its buttons, and sets the alarms again after a restart or a clock change. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.data?.toString()?.removePrefix("reminder://").orEmpty()
        when (intent.action) {
            SHOW -> PhoneReminders.show(context, intent)
            SNOOZE_SHORT -> { CurodavNotify.cancel(context, key.hashCode()); PhoneReminders.snooze(context, intent, 10) }
            SNOOZE_LONG -> { CurodavNotify.cancel(context, key.hashCode()); PhoneReminders.snooze(context, intent, 60) }
            SKIP -> CurodavNotify.cancel(context, key.hashCode())
            DONE, TOMORROW, HABIT_DONE -> {
                CurodavNotify.cancel(context, key.hashCode())
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try { act(context, intent) } finally { pending.finish() }
                }
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> PhoneReminders.reschedule(context)
        }
    }

    /** A button that changes something on the server; offline, the reminder comes back saying so. */
    private suspend fun act(context: Context, intent: Intent) {
        val connection = ConnectionStore(context).load() ?: return
        val uid = intent.getStringExtra("uid").orEmpty()
        val client = CurodavClient(connection)
        // The change is queued first, so it is kept even when there is no connection.
        val data = PhoneReminders.data(context)
        val task = data.tasks.firstOrNull { it.uid == uid } ?: org.curodav.sdk.TaskItem(uid)
        when (intent.action) {
            DONE -> Pending.change(context, task, JsonObject(mapOf("status" to JsonPrimitive("done"))))
            TOMORROW -> Pending.change(context, task, JsonObject(mapOf("due_at" to JsonPrimitive(Dates.write(LocalDate.now().plusDays(1), Dates.time(task.due_at))))))
            HABIT_DONE -> {
                val habit = data.habits.firstOrNull { it.uid == uid }
                Pending.day(context, habit, uid, habit?.today?.takeIf { it.isNotBlank() } ?: LocalDate.now().toString(), habit?.target ?: 1.0)
            }
        }
        try {
            Pending.send(context, client)
            ReminderSyncWorker.now(context)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        } finally {
            client.close()
            Widgets.refresh(context)
        }
    }

    companion object {
        const val SHOW = "org.curodav.mini.tasks.SHOW"
        const val DONE = "org.curodav.mini.tasks.DONE"
        const val TOMORROW = "org.curodav.mini.tasks.TOMORROW"
        const val SNOOZE_SHORT = "org.curodav.mini.tasks.SNOOZE_SHORT"
        const val SNOOZE_LONG = "org.curodav.mini.tasks.SNOOZE_LONG"
        const val HABIT_DONE = "org.curodav.mini.tasks.HABIT_DONE"
        const val SKIP = "org.curodav.mini.tasks.SKIP"
    }
}

/** Reads the server every few hours with the app closed, so reminders and widgets follow changes made on the web. */
class ReminderSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val connection = ConnectionStore(applicationContext).load() ?: return Result.success()
        val client = CurodavClient(connection)
        return try {
            val cache = Cache(File(applicationContext.filesDir, "cache.json"))
            val old = cache.load()
            val today = LocalDate.now()
            val from = minOf(today.minusDays(62).toString(), old.from.ifEmpty { "9999" })
            val to = maxOf(today.plusDays(400).toString(), old.to)
            Pending.send(applicationContext, client)
            val data = Data(client.tasks(), client.events(from, to), client.habits(), from, to, System.currentTimeMillis(), client.spaces(), blocks(client))
            cache.save(data)
            PhoneReminders.checkIn(applicationContext, client)
            PhoneReminders.reschedule(applicationContext, org.curodav.mini.tasks.data.Queue.overlay(data, Pending.box(applicationContext).ops.value))
            Widgets.refresh(applicationContext)
            Result.success()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.retry()
        } finally {
            client.close()
        }
    }

    companion object {
        fun now(context: Context) = WorkManager.getInstance(context).enqueue(androidx.work.OneTimeWorkRequestBuilder<ReminderSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
}
