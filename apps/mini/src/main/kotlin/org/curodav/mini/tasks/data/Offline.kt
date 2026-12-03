package org.curodav.mini.tasks.data

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.booleanOrNull
import org.curodav.sdk.ApiException
import org.curodav.sdk.EventItem
import org.curodav.sdk.Habit
import org.curodav.sdk.HabitDay
import org.curodav.sdk.TaskItem

/**
 * A change to a task or a habit day that has not reached the server. `base` is the task's `updated_at` when it was
 * changed here; `problem` says why the server did not take it, and such an op waits for the user.
 */
@Serializable
data class Op(
    val id: String, val kind: String, val uid: String, val title: String = "", val fields: JsonObject = JsonObject(emptyMap()),
    val base: String? = null, val date: String = "", val value: Double? = null, val note: String? = null,
    val problem: String = "", val force: Boolean = false,
) {
    companion object { const val NEW = "new"; const val CHANGE = "change"; const val DAY = "day"; const val LOCAL = "local-"
        const val EVENT_NEW = "event-new"; const val EVENT_CHANGE = "event-change"; const val EVENT_DELETE = "event-delete"
        fun isEvent(kind: String) = kind.startsWith("event-") }
}

/** The pure rules of the queue: how changes join, and how they show over what was read from the server. */
object Queue {
    /** Adds a change, joining it with a waiting one of the same thing unless that one is being sent right now. */
    fun add(ops: List<Op>, op: Op, sending: String? = null): List<Op> {
        if (op.kind == Op.EVENT_DELETE) {
            // What waited for an event goes with it; an event only the phone knows is simply forgotten.
            val rest = ops.filter { it.uid != op.uid || it.id == sending }
            return if (op.uid.startsWith(Op.LOCAL)) rest else rest + op
        }
        val same = ops.indexOfLast { it.id != sending && it.problem.isEmpty() && it.uid == op.uid && if (op.kind == Op.DAY) it.kind == Op.DAY && it.date == op.date else it.kind != Op.DAY }
        if (same < 0 || op.kind == Op.NEW || op.kind == Op.EVENT_NEW) return ops + op
        val old = ops[same]
        val joined = if (op.kind == Op.DAY) old.copy(value = op.value ?: old.value, note = op.note ?: old.note)
        else old.copy(fields = JsonObject(old.fields + op.fields), title = op.title.ifEmpty { old.title })
        return ops.toMutableList().also { it[same] = joined }
    }

    private fun JsonElement?.text() = (this as? JsonPrimitive)?.contentOrNull

    /** A task with the server's field names applied to it. */
    fun apply(task: TaskItem, fields: JsonObject): TaskItem {
        fun value(name: String, old: String?) = if (name in fields) fields[name].text()?.ifEmpty { null } else old
        return task.copy(
            title = fields["title"].text() ?: task.title, description = fields["description"].text() ?: task.description,
            status = fields["status"].text() ?: task.status, due_at = value("due_at", task.due_at), start_at = value("start_at", task.start_at),
            tags = (fields["tags"] as? JsonArray)?.mapNotNull { it.text() } ?: task.tags,
        )
    }

    /** An event with the server's field names applied to it. */
    fun apply(event: EventItem, fields: JsonObject): EventItem {
        fun value(name: String, old: String?) = if (name in fields) fields[name].text()?.ifEmpty { null } else old
        return event.copy(
            title = fields["title"].text() ?: event.title, description = fields["description"].text() ?: event.description,
            start_at = value("start_at", event.start_at), end_at = value("end_at", event.end_at),
            all_day = (fields["all_day"] as? JsonPrimitive)?.booleanOrNull ?: event.all_day, location = fields["location"].text() ?: event.location,
            tags = (fields["tags"] as? JsonArray)?.mapNotNull { it.text() } ?: event.tags,
        )
    }

    fun events(server: List<EventItem>, ops: List<Op>): List<EventItem> {
        val all = LinkedHashMap<String, EventItem>()
        server.forEach { all[it.uid] = it }
        ops.filter { it.problem.isEmpty() }.forEach { op ->
            when (op.kind) {
                Op.EVENT_NEW -> all[op.uid] = apply(EventItem(op.uid), op.fields)
                Op.EVENT_CHANGE -> all[op.uid]?.let { all[op.uid] = apply(it, op.fields) }
                Op.EVENT_DELETE -> all.remove(op.uid)
            }
        }
        return all.values.toList()
    }

    fun apply(habit: Habit, op: Op): Habit {
        val old = habit.days.firstOrNull { it.date == op.date }
        val value = op.value ?: old?.value ?: if (op.date == habit.today) habit.today_value else 0.0
        val done = if (habit.is_quantity) value >= habit.target else value > 0
        var next = habit
        if (op.date == habit.today && op.value != null) next = next.copy(today_value = value, done_today = done && !habit.is_avoid, partial_today = habit.is_quantity && value > 0 && !done,
            relapsed_today = habit.is_avoid && value > 0)
        if (op.value != null) next = next.copy(week = next.week.map { if (it.date == op.date) it.copy(value = value, done = done, partial = habit.is_quantity && value > 0 && !done) else it })
        if (habit.days.isNotEmpty()) next = next.copy(days = habit.days.filter { it.date != op.date } + HabitDay(op.date, value, op.note ?: old?.note.orEmpty()))
        return next
    }

    fun tasks(server: List<TaskItem>, ops: List<Op>): List<TaskItem> {
        val all = LinkedHashMap<String, TaskItem>()
        server.forEach { all[it.uid] = it }
        ops.filter { it.problem.isEmpty() }.forEach { op ->
            when (op.kind) {
                Op.NEW -> all[op.uid] = apply(TaskItem(op.uid), op.fields)
                Op.CHANGE -> all[op.uid]?.let { all[op.uid] = apply(it, op.fields) }
            }
        }
        return all.values.toList()
    }

    fun habit(server: Habit, ops: List<Op>): Habit =
        ops.filter { it.kind == Op.DAY && it.uid == server.uid && it.problem.isEmpty() }.fold(server) { h, op -> apply(h, op) }

    fun overlay(data: Data, ops: List<Op>): Data =
        if (ops.isEmpty()) data else data.copy(tasks = tasks(data.tasks, ops), events = events(data.events, ops), habits = data.habits.map { habit(it, ops) })

    /** Whether the server already holds what a change asks for, as after a reply that never arrived. */
    fun holds(task: TaskItem, fields: JsonObject) = apply(task, fields) == task
}

/** What the queue needs of the server. */
interface TaskServer {
    suspend fun task(uid: String): TaskItem
    suspend fun create(fields: JsonObject): TaskItem
    suspend fun change(uid: String, fields: JsonObject): TaskItem
    suspend fun day(uid: String, date: String, value: Double?, note: String?): Habit
    suspend fun createEvent(fields: JsonObject): EventItem
    suspend fun changeEvent(uid: String, fields: JsonObject): EventItem
    suspend fun deleteEvent(uid: String)
}

/** The queue on the phone, shared by the screens, the widgets, the reminder buttons and the background send. */
class Outbox(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Op.serializer())
    private val state = MutableStateFlow(runCatching { json.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyList()))
    val ops = state.asStateFlow()
    private val sendingLock = Mutex()
    private var sending: String? = null
    /** A new task's name on the phone, and the one the server gave it. */
    private val names = mutableMapOf<String, String>()

    @Synchronized fun resolve(uid: String) = names[uid] ?: uid

    @Synchronized private fun change(edit: (List<Op>) -> List<Op>) {
        val next = edit(state.value)
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(json.encodeToString(serializer, next))
        part.renameTo(file)
        state.value = next
    }

    @Synchronized fun add(op: Op) = change { Queue.add(it, op.copy(uid = names[op.uid] ?: op.uid), sending) }
    @Synchronized fun discard(id: String) = change { list ->
        val gone = list.firstOrNull { it.id == id }
        // What was changed on a task that is never made goes with it.
        list.filter { it.id != id && !(gone?.kind == Op.NEW && it.uid == gone.uid) }
    }
    @Synchronized fun drop(uid: String) = change { list -> list.filter { it.uid != uid && it.uid != names[uid] } }
    @Synchronized fun force(id: String) = change { list -> list.map { if (it.id == id) it.copy(problem = "", force = true) else it } }
    @Synchronized fun clear() { change { emptyList() }; names.clear() }
    fun waiting(uid: String) = ops.value.any { it.uid == resolve(uid) && it.problem.isEmpty() }

    @Synchronized private fun take(): Op? = state.value.firstOrNull { it.problem.isEmpty() }.also { sending = it?.id }

    @Synchronized private fun finished(op: Op, saved: TaskItem?) = finished(op, saved?.uid, saved?.updated_at)

    @Synchronized private fun finished(op: Op, uid: String?, base: String?) {
        sending = null
        if (uid != null && op.uid != uid) names[op.uid] = uid
        change { list ->
            list.filter { it.id != op.id }.map {
                // Later changes of the same task or event now build on what the server answered.
                if (uid != null && it.uid == op.uid && (it.kind == Op.CHANGE || it.kind == Op.EVENT_CHANGE)) it.copy(uid = uid, base = base) else it
            }
        }
    }

    @Synchronized private fun refused(op: Op, why: String) { sending = null; change { list -> list.map { if (it.id == op.id) it.copy(problem = why) else it } } }

    /**
     * Sends what waits, oldest first. A task changed on the server meanwhile keeps the server's version and the op is
     * kept with the reason. Anything but a refusal (no network) ends the run and leaves the rest waiting.
     */
    suspend fun send(server: TaskServer, saved: (TaskItem) -> Unit = {}, habit: (Habit) -> Unit = {}, event: (EventItem) -> Unit = {}, gone: (String) -> Unit = {}) = sendingLock.withLock {
        while (true) {
            val op = take() ?: break
            try {
                when (op.kind) {
                    Op.NEW -> server.create(op.fields).let { saved(it); finished(op, it) }
                    Op.DAY -> server.day(op.uid, op.date, op.value, op.note).let { habit(it); finished(op, null) }
                    // Events: the phone's last change wins over the server's.
                    Op.EVENT_NEW -> server.createEvent(op.fields).let { event(it); finished(op, it.uid, it.updated_at) }
                    Op.EVENT_CHANGE -> server.changeEvent(op.uid, op.fields).let { event(it); finished(op, it.uid, it.updated_at) }
                    Op.EVENT_DELETE -> { server.deleteEvent(op.uid); gone(op.uid); finished(op, null, null) }
                    else -> {
                        val now = server.task(op.uid)
                        when {
                            Queue.holds(now, op.fields) -> { saved(now); finished(op, now) }
                            !op.force && now.updated_at != op.base -> { saved(now); refused(op, "Changed on the server meanwhile; the server's version is kept") }
                            else -> server.change(op.uid, op.fields).let { saved(it); finished(op, it) }
                        }
                    }
                }
            } catch (e: ApiException) {
                if (e.status == 401 || e.status >= 500) { synchronized(this) { sending = null }; throw e }
                if (e.status == 404 && op.kind == Op.EVENT_DELETE) { gone(op.uid); finished(op, null, null) }  // already gone
                else refused(op, if (e.status == 404) "No longer on the server" else "The server refused the change")
            } catch (e: Throwable) {
                synchronized(this) { sending = null }
                throw e
            }
        }
    }
}
