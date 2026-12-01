package org.curodav.mini.tasks

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import org.curodav.mini.tasks.data.Cache
import org.curodav.mini.tasks.data.Op
import org.curodav.mini.tasks.data.Outbox
import org.curodav.mini.tasks.data.TaskServer
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.Habit
import org.curodav.sdk.TaskItem
import org.curodav.sdk.changeTask
import org.curodav.sdk.createTask
import org.curodav.sdk.setHabitDay
import org.curodav.sdk.task

/** The one queue of the app and the ways into it. */
object Pending {
    @Volatile private var kept: Outbox? = null

    fun box(context: Context) = kept ?: synchronized(this) { kept ?: Outbox(File(context.applicationContext.filesDir, "pending.json")).also { kept = it } }

    fun server(client: CurodavClient) = object : TaskServer {
        override suspend fun task(uid: String) = client.task(uid)
        override suspend fun create(fields: JsonObject) = client.createTask(fields)
        override suspend fun change(uid: String, fields: JsonObject) = client.changeTask(uid, fields)
        override suspend fun day(uid: String, date: String, value: Double?, note: String?) = client.setHabitDay(uid, date, value, note)
    }

    private fun id() = UUID.randomUUID().toString()

    fun create(context: Context, fields: JsonObject): String {
        val uid = Op.LOCAL + id()
        add(context, Op(id(), Op.NEW, uid, title(fields), fields))
        return uid
    }

    fun change(context: Context, task: TaskItem, fields: JsonObject) = add(context, Op(id(), Op.CHANGE, task.uid, title(fields).ifEmpty { task.title }, fields, base = task.updated_at))

    fun day(context: Context, habit: Habit?, uid: String, date: String, value: Double?, note: String? = null) =
        add(context, Op(id(), Op.DAY, uid, habit?.title.orEmpty(), date = date, value = value, note = note))

    private fun title(fields: JsonObject) = (fields["title"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()

    private fun add(context: Context, op: Op) { box(context).add(op); SendTasksWorker.schedule(context) }

    /** Writes the server's answers into the offline copy, so they show before the next full read. */
    suspend fun send(context: Context, client: CurodavClient) {
        val cache = Cache(File(context.filesDir, "cache.json"))
        box(context).send(server(client),
            saved = { t -> val d = cache.load(); cache.save(d.copy(tasks = if (d.tasks.any { it.uid == t.uid }) d.tasks.map { if (it.uid == t.uid) t else it } else d.tasks + t)) },
            habit = { h -> val d = cache.load(); cache.save(d.copy(habits = d.habits.map { if (it.uid == h.uid) h.copy(days = emptyList()) else it })) })
    }
}

/** Sends the waiting task and habit changes once there is a connection, also with the app closed. */
class SendTasksWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val connection = ConnectionStore(applicationContext).load() ?: return Result.success()
        val client = CurodavClient(connection)
        return try {
            Pending.send(applicationContext, client)
            PhoneReminders.reschedule(applicationContext)
            Widgets.refresh(applicationContext)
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
            val work = OneTimeWorkRequestBuilder<SendTasksWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniqueWork("send-tasks", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }
    }
}
