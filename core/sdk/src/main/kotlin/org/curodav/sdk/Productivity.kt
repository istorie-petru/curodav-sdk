package org.curodav.sdk

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonArray
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Dates and times are the server's own text: `2026-12-02` or `2026-12-02T10:00`. */
@Serializable
data class TaskItem(
    val uid: String, val title: String = "", val description: String = "", val status: String = "active", val start_at: String? = null,
    val due_at: String? = null, val completed_at: String? = null, val recurring: Boolean = false, val tags: List<String> = emptyList(),
    val updated_at: String? = null,
) {
    val finished get() = status == "done" || status == "archived"
}

@Serializable
data class EventItem(
    val uid: String, val title: String = "", val description: String = "", val start_at: String? = null, val end_at: String? = null,
    val all_day: Boolean = false, val location: String = "", val series_uid: String? = null, val tags: List<String> = emptyList(),
    val updated_at: String? = null, val reminders: List<Int> = emptyList(),
)

@Serializable
data class HabitWeekDay(val date: String, val value: Double = 0.0, val done: Boolean = false, val partial: Boolean = false, val off_day: Boolean = false, val future: Boolean = false)

@Serializable
data class HabitDay(val date: String, val value: Double = 0.0, val note: String = "")

/** A habit as the server works it out; the app computes no streaks of its own. `days` is filled for one habit only. */
@Serializable
data class Habit(
    val uid: String, val title: String = "", val is_quantity: Boolean = false, val target: Double = 1.0, val unit: String = "", val today: String = "",
    val today_value: Double = 0.0, val done_today: Boolean = false, val partial_today: Boolean = false, val current_streak: Int = 0, val longest_streak: Int = 0,
    val streak_unit: String = "day", val completion_rate: Double? = null, val strength: Int? = null, val due_today: Boolean = false, val period_done: Int = 0,
    val period_target: Int = 1, val is_period: Boolean = false, val is_avoid: Boolean = false, val relapsed_today: Boolean = false,
    val paused_today: Boolean = false, val paused_until: String? = null, val recurrence_label: String? = null, val icon: String? = null,
    val color: String? = null, val tags: List<String> = emptyList(), val week: List<HabitWeekDay> = emptyList(), val days: List<HabitDay> = emptyList(),
    val reminder_time: String? = null,
)

/** Sleep or leisure time on the days it repeats, as set on the web. */
@Serializable
data class TimeBlock(val uid: String, val kind: String = "sleep", val label: String = "", val start_time: String = "", val end_time: String = "", val days: List<String> = emptyList())

@Serializable
private data class TimeBlockList(val items: List<TimeBlock> = emptyList())

/** How the web is set to remind: the phone follows the same types, digest time and quiet hours. */
@Serializable
data class ReminderSettings(val types: List<String> = listOf("events", "tasks", "habits", "blocks"), val digest_time: String = "08:00",
                            val quiet_start: String = "", val quiet_end: String = "", val handover: Boolean = true)

@Serializable
private data class TaskPage(val items: List<TaskItem> = emptyList(), val next: String = "")

@Serializable
private data class EventPage(val items: List<EventItem> = emptyList(), val next: String = "")

@Serializable
private data class HabitList(val items: List<Habit> = emptyList())

@Serializable
private data class Organisation(val spaces: List<SpaceInfo> = emptyList())

private const val PAGES = 100

private fun io.ktor.client.request.HttpRequestBuilder.json(value: JsonObject) { contentType(ContentType.Application.Json); setBody(value.toString()) }

/** The spaces with their tags. A task or an event takes only these tags, all from one space. */
suspend fun CurodavClient.spaces(): List<SpaceInfo> = check(http.get(url("organisation")) { authorize(this) }).body<Organisation>().spaces

/** Every task, read page by page. */
suspend fun CurodavClient.tasks(): List<TaskItem> {
    val all = mutableListOf<TaskItem>()
    var cursor = ""
    for (i in 0 until PAGES) {
        val page: TaskPage = check(http.get(url("tasks")) { authorize(this); parameter("limit", 100); if (cursor.isNotEmpty()) parameter("cursor", cursor) }).body()
        all += page.items
        cursor = page.next
        if (cursor.isEmpty()) break
    }
    return all
}

/** The events touching `from`..`to` (dates). */
suspend fun CurodavClient.events(from: String, to: String): List<EventItem> {
    val all = mutableListOf<EventItem>()
    var cursor = ""
    for (i in 0 until PAGES) {
        val page: EventPage = check(http.get(url("events")) {
            authorize(this); parameter("start", from); parameter("end", "${to}T23:59"); parameter("limit", 100); if (cursor.isNotEmpty()) parameter("cursor", cursor)
        }).body()
        all += page.items
        cursor = page.next
        if (cursor.isEmpty()) break
    }
    return all
}

suspend fun CurodavClient.createTask(fields: JsonObject): TaskItem = check(http.post(url("tasks")) { authorize(this); json(fields) }).body()
suspend fun CurodavClient.changeTask(uid: String, fields: JsonObject): TaskItem = check(http.patch(url("tasks/$uid")) { authorize(this); json(fields) }).body()
suspend fun CurodavClient.deleteTask(uid: String) { check(http.delete(url("tasks/$uid")) { authorize(this) }) }
suspend fun CurodavClient.createEvent(fields: JsonObject): EventItem = check(http.post(url("events")) { authorize(this); json(fields) }).body()
suspend fun CurodavClient.changeEvent(uid: String, fields: JsonObject): EventItem = check(http.patch(url("events/$uid")) { authorize(this); json(fields) }).body()
suspend fun CurodavClient.deleteEvent(uid: String) { check(http.delete(url("events/$uid")) { authorize(this) }) }

suspend fun CurodavClient.habits(): List<Habit> = check(http.get(url("habits")) { authorize(this) }).body<HabitList>().items
suspend fun CurodavClient.habit(uid: String): Habit = check(http.get(url("habits/$uid")) { authorize(this) }).body()

/** Writes one day of a habit; a null value or note stays as it is. */
suspend fun CurodavClient.setHabitDay(uid: String, date: String, value: Double?, note: String? = null): Habit =
    check(http.put(url("habits/$uid/days/$date")) {
        authorize(this)
        json(buildJsonObject { if (value != null) put("value", value); if (note != null) put("note", note) })
    }).body()

suspend fun CurodavClient.reminderSettings(): ReminderSettings = check(http.get(url("reminders")) { authorize(this) }).body()

/** Tells the server this phone now makes these reminders itself, so the phone's browser does not get them too. */
suspend fun CurodavClient.checkInReminders(types: List<String>): ReminderSettings =
    check(http.post(url("reminders/phone")) { authorize(this); json(buildJsonObject { put("types", JsonArray(types.map { JsonPrimitive(it) })) }) }).body()

suspend fun CurodavClient.timeBlocks(): List<TimeBlock> = check(http.get(url("time-blocks")) { authorize(this) }).body<TimeBlockList>().items

suspend fun CurodavClient.task(uid: String): TaskItem = check(http.get(url("tasks/$uid")) { authorize(this) }).body()
