package org.curodav.mini.notes

import org.curodav.mini.R
import org.curodav.mini.MainActivity
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters
import org.curodav.mini.notes.data.Blocks
import org.curodav.mini.notes.data.Weeks
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient

/** The one store, sync and picture folder of the app, shared by the screens, the background work and the widget. */
object Notes {
    @Volatile private var kept: org.curodav.mini.notes.data.NoteStore? = null
    @Volatile private var syncer: org.curodav.mini.notes.data.Sync? = null

    fun store(context: Context) = kept ?: synchronized(this) { kept ?: org.curodav.mini.notes.data.NoteStore(File(context.applicationContext.filesDir, "notebook")).also { kept = it } }
    fun pictures(context: Context) = File(context.applicationContext.filesDir, "pictures").apply { mkdirs() }
    fun sync(context: Context) = syncer ?: synchronized(this) { syncer ?: org.curodav.mini.notes.data.Sync(store(context), pictures(context)).also { syncer = it } }
}

/** Sends what is waiting once there is a connection, also with the app closed. */
class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val connection = ConnectionStore(applicationContext).load() ?: return Result.success()
        val client = CurodavClient(connection)
        return try {
            Notes.sync(applicationContext).send(server(client))
            Widget.refresh(applicationContext)
            refused(applicationContext)
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        } finally {
            client.close()
        }
    }

    companion object {
        fun schedule(context: Context) {
            val work = OneTimeWorkRequestBuilder<SendWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            // A run already waiting will send this too; one already running is followed by another.
            WorkManager.getInstance(context).enqueueUniqueWork("send", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }
    }
}

/** A note the server would not take stays on the phone; this says so once per note, with a way back to it. */
fun refused(context: Context) {
    val prefs = context.getSharedPreferences("refused", Context.MODE_PRIVATE)
    val told = prefs.getStringSet("told", emptySet())!!
    val notes = Notes.store(context).snapshot.value.notes.values.filter { it.problem.isNotEmpty() }
    org.curodav.design.CurodavNotify.channels(context, listOf(org.curodav.design.CurodavChannel("unsent", "Not sent", "A note the server did not accept")))
    notes.filter { it.uid !in told }.forEach { note ->
        val builder = org.curodav.design.CurodavNotify.builder(context, "unsent", R.drawable.ic_notification, "org.curodav.mini.notes.unsent")
            .setContentTitle("Not sent: ${note.meta.title.ifBlank { "Untitled" }}")
            .setContentText("${note.problem}. The text is kept on the phone.")
            .setContentIntent(open(context, "note/${note.uid}", note.uid.hashCode()))
        org.curodav.design.CurodavNotify.show(context, ("unsent" + note.uid).hashCode(), builder.build(), "org.curodav.mini.notes.unsent", R.drawable.ic_notification, "Notes")
    }
    prefs.edit().putStringSet("told", notes.map { it.uid }.toSet()).apply()
}

/** The weekly writing reminder: only when this week's journal note has no text. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = SettingsStore(applicationContext).flow.value
        if (!settings.reminder) return Result.success()
        val week = Weeks.key(LocalDate.now())
        val written = Notes.store(applicationContext).snapshot.value.notes.values.any { it.meta.journal_week == week && !Blocks.isEmpty(it.blocks) }
        if (!written && ConnectionStore(applicationContext).load() != null) notify(applicationContext)
        schedule(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    private fun notify(context: Context) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("journal", "Journal reminder", NotificationManager.IMPORTANCE_DEFAULT))
        val notification = android.app.Notification.Builder(context, "journal").setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("This week's journal").setContentText("The week is ending and its page is still empty.")
            .setContentIntent(open(context, "week", 1)).setAutoCancel(true).build()
        manager.notify(1, notification)
    }

    companion object {
        fun next(now: LocalDateTime, day: Int, hour: Int): LocalDateTime {
            val at = now.toLocalDate().with(TemporalAdjusters.nextOrSame(java.time.DayOfWeek.of(day))).atTime(hour, 0)
            return if (at.isAfter(now)) at else at.plusWeeks(1)
        }

        fun schedule(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
            val settings = SettingsStore(context).flow.value
            val manager = WorkManager.getInstance(context)
            if (!settings.reminder) { manager.cancelUniqueWork("reminder"); return }
            // A minute is added so a run that starts a moment early does not schedule the same hour again.
            val now = LocalDateTime.now().plusMinutes(1)
            val delay = Duration.between(LocalDateTime.now(), next(now, settings.reminderDay, settings.reminderHour))
            manager.enqueueUniqueWork("reminder", policy, OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay).build())
        }
    }
}

/** A tap that opens the app at `what`: "new", "week" or "note/<uid>". */
fun open(context: Context, what: String, request: Int): PendingIntent = PendingIntent.getActivity(context, request,
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("curodav-notes://$what")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

/** The home screen widget: new note, this week, and up to four pinned notes. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pinned = Notes.store(context).snapshot.value.notes.values.filter { it.meta.pinned && !it.meta.template }.sortedByDescending { it.meta.updated_at }.take(4)
        val views = RemoteViews(context.packageName, R.layout.widget)
        views.setOnClickPendingIntent(R.id.widget_new, open(context, "new", 2))
        views.setOnClickPendingIntent(R.id.widget_week, open(context, "week", 3))
        views.setViewVisibility(R.id.widget_empty, if (pinned.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE)
        listOf(R.id.widget_pin1, R.id.widget_pin2, R.id.widget_pin3, R.id.widget_pin4).forEachIndexed { i, view ->
            val note = pinned.getOrNull(i)
            views.setViewVisibility(view, if (note == null) android.view.View.GONE else android.view.View.VISIBLE)
            if (note != null) {
                views.setTextViewText(view, note.meta.title.ifBlank { "Untitled" })
                views.setOnClickPendingIntent(view, open(context, "note/${note.uid}", 10 + i))
            }
        }
        manager.updateAppWidget(ids, views)
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, Widget::class.java))
            if (ids.isNotEmpty()) Widget().onUpdate(context, manager, ids)
        }
    }
}
