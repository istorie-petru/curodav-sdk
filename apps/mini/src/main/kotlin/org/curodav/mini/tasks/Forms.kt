package org.curodav.mini.tasks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.design.CurodavMoreOptions
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavChoices
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavDateDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSegments
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTimeDialog
import org.curodav.design.CurodavTopBar
import org.curodav.mini.tasks.data.Dates
import org.curodav.mini.tasks.data.Part
import org.curodav.mini.tasks.data.QuickAdd
import org.curodav.sdk.EventItem
import org.curodav.sdk.SpaceInfo
import org.curodav.sdk.TaskItem

private val statuses = listOf("active" to "Active", "in_progress" to "In progress", "waiting" to "Waiting", "done" to "Done", "archived" to "Archived")

private fun text(value: String) = JsonPrimitive(value)
private fun list(values: List<String>) = JsonArray(values.map { JsonPrimitive(it) })

/** A task's fields as the server takes them. A due date before the start moves the start with it. */
fun taskFields(t: TaskItem): Map<String, kotlinx.serialization.json.JsonElement> {
    val due = Dates.date(t.due_at)
    val start = t.start_at ?: LocalDate.now().toString()
    val early = due != null && Dates.date(start)?.let { it > due || it == due && Dates.time(start) != null } == true
    return mapOf("title" to text(t.title.trim()), "description" to text(t.description), "status" to text(t.status), "due_at" to text(t.due_at.orEmpty()),
        "start_at" to text(if (early) due.toString() else start), "tags" to list(t.tags))
}

fun eventFields(e: EventItem): Map<String, kotlinx.serialization.json.JsonElement> = mapOf(
    "title" to text(e.title.trim()), "description" to text(e.description), "start_at" to text(e.start_at.orEmpty()), "end_at" to text(e.end_at.orEmpty()),
    "all_day" to JsonPrimitive(e.all_day), "location" to text(e.location), "tags" to list(e.tags))

@Composable
private fun QuickChip(label: String, onClick: () -> Unit, onRemove: () -> Unit) =
    InputChip(false, onClick, { Text(label) }, trailingIcon = { Icon(Icons.Filled.Close, "Remove $label", Modifier.size(CurodavSpacing.Lg).clickable(onClick = onRemove)) })

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickAddSheet(initial: String, state: UiState, model: TasksViewModel) {
    var line by rememberSaveable { mutableStateOf(initial) }
    var event by rememberSaveable { mutableStateOf(false) }
    var ignored by remember { mutableStateOf(emptySet<Part>()) }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var time by remember { mutableStateOf<LocalTime?>(null) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val parsed = QuickAdd.parse(line, LocalDate.now(), ignored, state.data.spaces)
    val day = date ?: parsed.date
    val at = time ?: parsed.time
    val focus = remember { FocusRequester() }
    fun task() = TaskItem("", parsed.title, due_at = day?.let { Dates.write(it, at) } ?: at?.let { Dates.write(LocalDate.now(), it) }, tags = parsed.tags)
    fun event() = newEvent(day ?: LocalDate.now(), at, parsed.title, if (time == null) parsed.end else null, parsed.tags)
    fun add() {
        if (parsed.title.isBlank() || state.saving) return
        val done = { model.stopAdding(); model.say(if (event) "Event added" else "Task added") }
        if (event) model.saveEvent("", JsonObject(eventFields(event())), done) else model.saveTask("", JsonObject(taskFields(task())), done)
    }
    CurodavSheet("New", model::stopAdding) {
        CurodavSegments(listOf(false to "Task", true to "Event"), event, { event = it })
        OutlinedTextField(line, { line = it }, label = { Text("What and when") }, placeholder = { Text(if (event) "Lunch with Ana fri 13-14" else "Call dentist fri 10") }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            if (day != null) QuickChip(Dates.day(day), { pickDate = true }) { date = null; ignored = ignored + Part.Date }
            else TextButton({ pickDate = true }) { Text("Date") }
            if (at != null) QuickChip(Dates.clock(at) + (parsed.end?.takeIf { event && time == null }?.let { " to " + Dates.clock(it) }.orEmpty()), { pickTime = true }) { time = null; ignored = ignored + Part.Time }
            else TextButton({ pickTime = true }) { Text("Time") }
            parsed.tags.forEach { tag -> QuickChip("#$tag", {}) { ignored = ignored + Part.Tags } }
        }
        if (parsed.title.isNotBlank()) Text("Title: ${parsed.title}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.offline) Text(if (event) "You are offline. Adding an event needs the server." else "You are offline. The task is kept here and sent later.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        state.notice?.takeIf { it.undo == null }?.let { Text(it.text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            CurodavButton("Add", ::add, enabled = parsed.title.isNotBlank() && !state.saving)
            TextButton({ model.stopAdding(); model.show(if (event) Screen.Event("", event()) else Screen.Task("", task())) }) { Text("More options") }
        }
    }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(300); runCatching { focus.requestFocus() } }
    if (pickDate) CurodavDateDialog(day ?: LocalDate.now(), { date = it }) { pickDate = false }
    if (pickTime) CurodavTimeDialog(at ?: LocalTime.of(9, 0), { time = it }) { pickTime = false }
}

/** A date, and a time where one is wanted, as two buttons. */
@Composable
private fun When(label: String, value: String?, timed: Boolean, clearable: Boolean, onChange: (String?) -> Unit) {
    var pick by remember { mutableStateOf("") }
    val date = Dates.date(value)
    val time = Dates.time(value)
    Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        OutlinedButton({ pick = "date" }) { Text(date?.let { Dates.day(it) } ?: "No date") }
        if (timed && date != null) OutlinedButton({ pick = "time" }) { Text(time?.let(Dates::clock) ?: "Time") }
        if (clearable && date != null) IconButton({ onChange(null) }) { Icon(Icons.Filled.Close, "Clear $label") }
    }
    if (pick == "date") CurodavDateDialog(date ?: LocalDate.now(), { onChange(Dates.write(it, if (timed) time else null)) }) { pick = "" }
    if (pick == "time") CurodavTimeDialog(time ?: LocalTime.of(9, 0), { onChange(Dates.write(date ?: LocalDate.now(), it)) }) { pick = "" }
}

/** Tags by space; an item files under one space, so choosing in another space leaves the first. New tags are made in the web app. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(selected: List<String>, spaces: List<SpaceInfo>, onChange: (List<String>) -> Unit) {
    val filed = spaces.flatMap { it.tags }.toSet()
    spaces.filter { it.tags.isNotEmpty() }.forEach { space ->
        Text(space.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            space.tags.forEach { tag ->
                FilterChip(tag in selected, { onChange(if (tag in selected) selected - tag else selected.filter { it in space.tags || it !in filed } + tag) }, { Text(tag) })
            }
        }
    }
    val loose = selected.filter { it !in filed }
    if (loose.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
        loose.forEach { tag -> FilterChip(true, { onChange(selected - tag) }, { Text(tag) }) }
    }
}

/** A form screen: Save at the top, and leaving with changes asks first. What was typed stays when saving fails. */
@Composable
private fun Form(title: String, changed: Boolean, ready: Boolean, state: UiState, model: TasksViewModel, save: () -> Unit, delete: (() -> Unit)?, content: @Composable () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val back = { if (changed) asking = true else model.back() }
    BackHandler(onBack = back)
    Scaffold(topBar = {
        CurodavTopBar(title, onBack = back) {
            if (delete != null) IconButton(delete) { Icon(Icons.Filled.Delete, "Delete") }
            TextButton(save, enabled = ready && !state.saving) { Text("Save") }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) { content() }
        }
    }
    if (asking) CurodavConfirmDialog("Discard the changes?", "What you changed here has not been saved.", "Discard", onConfirm = { asking = false; model.back() }, onDismiss = { asking = false }, danger = true)
}

@Composable
fun TaskForm(screen: Screen.Task, state: UiState, model: TasksViewModel) {
    val before = remember { state.data.tasks.firstOrNull { it.uid == screen.uid } ?: screen.draft ?: TaskItem("") }
    if (screen.uid.isNotEmpty() && before.uid.isEmpty()) {
        Scaffold(topBar = { CurodavTopBar("Task", onBack = model::back) }) { CurodavEmpty("This task is no longer here", Modifier.padding(it).fillMaxSize()) }
        return
    }
    var t by remember { mutableStateOf(before) }
    val changed = t != before || screen.uid.isEmpty() && t.title.isNotBlank()
    // Only what was changed is sent, so a change made elsewhere to another field stays.
    fun save(task: TaskItem = t) {
        val all = taskFields(task)
        val old = taskFields(before)
        val fields = if (screen.uid.isEmpty()) all else all.filter { (k, v) -> old[k] != v }
        if (fields.isEmpty()) model.back() else model.saveTask(screen.uid, JsonObject(fields)) { model.back() }
    }
    Form(if (screen.uid.isEmpty()) "New task" else "Task", changed, t.title.isNotBlank() && changed, state, model, { save() },
        if (screen.uid.isEmpty()) null else ({ model.back(); model.delete(tasks = listOf(screen.uid)) })) {
        OutlinedTextField(t.title, { t = t.copy(title = it) }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
        When("Due", t.due_at, timed = true, clearable = true) { t = t.copy(due_at = it) }
        CurodavMoreOptions("Notes, start, status and tags", open = before.description.isNotBlank() || before.tags.isNotEmpty() || before.status != "active") {
            OutlinedTextField(t.description, { t = t.copy(description = it) }, label = { Text("Notes") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            When("Start", t.start_at, timed = false, clearable = false) { t = t.copy(start_at = it) }
            CurodavChoices("Status", statuses, t.status) { t = t.copy(status = it) }
            Tags(t.tags, state.data.spaces) { t = t.copy(tags = it) }
        }
        if (t.recurring) Text("This task repeats. The rule is changed in the web app.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (screen.uid.isNotEmpty() && !before.finished) CurodavButton("Done", { save(t.copy(status = "done")) }, enabled = t.title.isNotBlank() && !state.saving)
    }
}

@Composable
fun EventForm(screen: Screen.Event, state: UiState, model: TasksViewModel) {
    val before = remember { state.data.events.firstOrNull { it.uid == screen.uid } ?: screen.draft ?: newEvent(LocalDate.now(), null) }
    if (screen.uid.isNotEmpty() && before.uid.isEmpty()) {
        Scaffold(topBar = { CurodavTopBar("Event", onBack = model::back) }) { CurodavEmpty("This event is no longer here", Modifier.padding(it).fillMaxSize()) }
        return
    }
    var e by remember { mutableStateOf(before) }
    val changed = e != before || screen.uid.isEmpty() && e.title.isNotBlank()
    val start = Dates.date(e.start_at) ?: LocalDate.now()
    val end = Dates.date(e.end_at) ?: start
    val backwards = e.end_at != null && e.end_at!! < e.start_at.orEmpty()
    /** Moving the start takes the end along, keeping the length. */
    fun moveStart(value: String) {
        val oldStart = Dates.date(e.start_at)?.atTime(Dates.time(e.start_at) ?: LocalTime.MIDNIGHT)
        val oldEnd = Dates.date(e.end_at)?.atTime(Dates.time(e.end_at) ?: LocalTime.MIDNIGHT)
        val next = Dates.date(value)!!.atTime(Dates.time(value) ?: LocalTime.MIDNIGHT)
        val moved = if (oldStart != null && oldEnd != null) next.plus(java.time.Duration.between(oldStart, oldEnd)) else null
        e = e.copy(start_at = value, end_at = moved?.let { Dates.write(it.toLocalDate(), it.toLocalTime()) })
    }
    Form(if (screen.uid.isEmpty()) "New event" else "Event", changed, e.title.isNotBlank() && !backwards && changed, state, model, {
        val all = eventFields(e)
        val old = eventFields(before)
        // The times travel together.
        val moved = listOf("start_at", "end_at", "all_day").any { all[it] != old[it] }
        val fields = if (screen.uid.isEmpty()) all else all.filter { (k, v) -> old[k] != v || moved && k in setOf("start_at", "end_at", "all_day") }
        if (fields.isEmpty()) model.back() else model.saveEvent(screen.uid, JsonObject(fields)) { model.back() }
    }, if (screen.uid.isEmpty()) null else ({ model.back(); model.delete(events = listOf(screen.uid)) })) {
        OutlinedTextField(e.title, { e = e.copy(title = it) }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("All day", Modifier.weight(1f))
            Switch(e.all_day, { on ->
                e = if (on) e.copy(all_day = true, start_at = "${start}T00:00", end_at = "${end}T23:59")
                else e.copy(all_day = false, start_at = "${start}T09:00", end_at = "${end}T10:00")
            })
        }
        When("Starts", e.start_at, timed = !e.all_day, clearable = false) { v -> v?.let { moveStart(if (e.all_day) "${it.take(10)}T00:00" else if (it.length == 10) "${it}T09:00" else it) } }
        When("Ends", e.end_at ?: e.start_at, timed = !e.all_day, clearable = false) { v -> v?.let { e = e.copy(end_at = if (e.all_day) "${it.take(10)}T23:59" else if (it.length == 10) "${it}T10:00" else it) } }
        if (backwards) Text("The end is before the start.", color = MaterialTheme.colorScheme.error)
        CurodavMoreOptions("Place, notes and tags", open = before.location.isNotBlank() || before.description.isNotBlank() || before.tags.isNotEmpty()) {
            OutlinedTextField(e.location, { e = e.copy(location = it) }, label = { Text("Place") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(e.description, { e = e.copy(description = it) }, label = { Text("Notes") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            Tags(e.tags, state.data.spaces) { e = e.copy(tags = it) }
        }
        if (e.series_uid != null) Text("This event repeats. Changes and deleting apply to this occurrence only.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
