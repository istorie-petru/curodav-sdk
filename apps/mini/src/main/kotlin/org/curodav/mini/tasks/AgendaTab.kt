package org.curodav.mini.tasks

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.unit.dp
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import org.curodav.design.CurodavDateDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavMonthGrid
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSegments
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTick
import org.curodav.design.CurodavTimeGrid
import org.curodav.design.CurodavTopBar
import org.curodav.design.DayMark
import org.curodav.design.GridBlock
import org.curodav.design.TonalIcon
import org.curodav.mini.tasks.data.Agenda
import org.curodav.mini.tasks.data.Dates
import org.curodav.sdk.EventItem
import org.curodav.sdk.TaskItem

private fun times(e: EventItem, day: LocalDate): String {
    if (e.all_day) return "All day"
    val minutes = Agenda.minutes(e, day) ?: return Dates.time(e.start_at)?.let(Dates::clock).orEmpty()
    fun text(m: Int) = "%02d:%02d".format(m / 60 % 24, m % 60)
    return if (e.end_at == null) text(minutes.first) else "${text(minutes.first)} to ${text(minutes.last)}"
}

@Composable
fun EventRow(e: EventItem, day: LocalDate, model: TasksViewModel) {
    Row(Modifier.fillMaxWidth().clickable { model.show(Screen.Event(e.uid)) }.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm),
        horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(CurodavSpacing.Xl * 2), contentAlignment = Alignment.Center) {
            TonalIcon(Icons.Filled.Event, container = MaterialTheme.colorScheme.primaryContainer, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(times(e, day), e.location).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun TaskRow(t: TaskItem, model: TasksViewModel, showDate: Boolean = true, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit = { model.show(Screen.Task(t.uid)) }) {
    val today = LocalDate.now()
    val overdue = !t.finished && Dates.date(t.due_at)?.let { it < today } == true
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Xs),
        horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalAlignment = Alignment.CenterVertically) {
        CurodavTick(t.finished, t.title, { model.tick(t) })
        Column(Modifier.weight(1f)) {
            Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = if (t.finished) TextDecoration.LineThrough else null,
                color = if (t.finished) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            val due = if (showDate) Dates.moment(t.due_at) else Dates.time(t.due_at)?.let(Dates::clock).orEmpty()
            // The date and the tags are their own buttons: one tap changes them without opening the task.
            val editable = trailing == null && !t.finished
            var dating by remember(t.uid) { mutableStateOf(false) }
            var tagging by remember(t.uid) { mutableStateOf(false) }
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant
            @Composable
            fun part(text: String, color: androidx.compose.ui.graphics.Color, click: (() -> Unit)?) = Text(text,
                (if (click != null && editable) Modifier.clickable(onClick = click) else Modifier).padding(vertical = CurodavSpacing.Xs), style = MaterialTheme.typography.bodySmall, color = color)
            Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                val dated = if (overdue) "$due, overdue" else due
                if (dated.isNotBlank()) part(dated, if (overdue) MaterialTheme.colorScheme.error else quiet, { dating = true })
                else if (editable && showDate) part("+ date", quiet, { dating = true })
                // Only what is filled shows; a tag is added from the task itself.
                if (t.tags.isNotEmpty()) part(t.tags.joinToString(" ") { "#$it" }, quiet, { tagging = true })
                if (t.recurring) part("repeats", quiet, null)
            }
            if (dating) CurodavDateDialog(Dates.date(t.due_at) ?: today, { model.setDue(t, it) }, { dating = false })
            if (tagging) { val state by model.state.collectAsState(); TagSheet(t, state.data.spaces, model) { tagging = false } }
        }
        trailing?.invoke()
    }
}

private fun LazyListScope.dayContent(day: LocalDate, events: List<EventItem>, tasks: List<TaskItem>, state: UiState, model: TasksViewModel) {
    val today = LocalDate.now()
    // On today a line marks where the clock stands among the timed events.
    val now = LocalTime.now()
    val next = if (day == today) events.firstOrNull { !it.all_day && (Dates.time(it.start_at) ?: now) > now }?.uid else null
    items(events, key = { "$day-e-${it.uid}" }) { e ->
        if (e.uid == next) HorizontalDivider(Modifier.padding(horizontal = CurodavSpacing.Lg), thickness = CurodavSpacing.Xs / 2, color = MaterialTheme.colorScheme.error)
        EventRow(e, day, model)
    }
    items(tasks, key = { "$day-t-${it.uid}" }) { Box(Modifier.animateItem()) { Swipeable(it, model) { TaskRow(it, model, showDate = false) } } }
    if (day == today) items(state.data.habits.filter { !it.paused_today && !it.is_avoid && (it.due_today || it.done_today) }, key = { "h-${it.uid}" }) { Box(Modifier.animateItem()) { HabitLine(it, model) } }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AgendaTab(state: UiState, model: TasksViewModel) {
    org.curodav.design.AskForNotifications()
    val settings by model.settings.flow.collectAsState()
    var view by rememberSaveable { mutableStateOf(settings.defaultView) }
    var anchor by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var picking by remember { mutableStateOf(false) }
    var showOverdue by rememberSaveable { mutableStateOf(false) }
    val day = LocalDate.parse(anchor)
    val today = LocalDate.now()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun go(to: LocalDate) { anchor = to.toString(); model.look(to); scope.launch { list.scrollToItem(0) } }
    val first = if (settings.sundayFirst) 7 else 1
    val weekStart = day.minusDays(((day.dayOfWeek.value - first + 7) % 7).toLong())
    val title = when (view) {
        AgendaView.Schedule -> if (day == today) "Today" else Dates.day(day)
        else -> day.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
    }
    LaunchedEffect(day, view) { model.look(day) }
    val overdueAll = if (day == today) Agenda.overdue(state.tasks, today) else emptyList()
    var showRest by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = {
        // The page's search is the way to a day; the date chip changes the view and comes back to today.
        org.curodav.design.CurodavHeader("Go to a date", { picking = true }, actions = {
            IconButton({ model.add() }) { Icon(Icons.Filled.Add, "New task or event") }
        }) {
            org.curodav.design.CurodavMenuChip(if (view == AgendaView.Schedule && day == today) "Today" else title,
                listOf("Today" to { go(today) }, "Pick a date" to { picking = true }) + AgendaView.entries.map { v -> v.label to { view = v } },
                selected = true, checked = { it == view.label })
            if (overdueAll.isNotEmpty() && view == AgendaView.Schedule)
                org.curodav.design.CurodavChip("${overdueAll.size} overdue", showOverdue) { showOverdue = !showOverdue }
        }
    }) { pad ->
        PullToRefreshBox(state.syncing, model::refresh, Modifier.padding(pad).fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val events = state.events
            val tasks = state.tasks
            when (view) {
                AgendaView.Schedule -> {
                    // One day at a time: the day itself, then a line for what comes after, opened on request.
                    val days = remember(events, tasks, day) { Agenda.days(events, tasks, day, view.days) }
                    val first = days.firstOrNull { it.date == day }
                    val later = days.filter { it.date > day }
                    val now = java.time.LocalTime.now()
                    val next = if (day == today) Agenda.eventsOn(events, today).firstOrNull { !it.all_day && (Dates.time(it.start_at) ?: now) > now } else null
                    LazyColumn(Modifier.fillMaxSize(), state = list) {
                        if (showOverdue && overdueAll.isNotEmpty()) {
                            item(key = "overdue-head") { DayHeading("Overdue", MaterialTheme.colorScheme.error) }
                            items(overdueAll, key = { "o-${it.uid}" }) { Box(Modifier.animateItem()) { Swipeable(it, model) { TaskRow(it, model) } } }
                        }
                        if (next != null) item(key = "next") { NextUp(next, today, model) }
                        val habits = day == today && state.data.habits.any { !it.paused_today && !it.is_avoid && (it.due_today || it.done_today) }
                        item(key = "d-head") { DayHeading(if (day == today) (if (next != null) "Later today" else "Today") else Dates.day(day), MaterialTheme.colorScheme.primary) }
                        if (first == null || (first.events.isEmpty() && first.tasks.isEmpty() && !habits)) item(key = "n-day") { CurodavEmpty("Nothing planned", Modifier.fillMaxWidth()) }
                        else dayContent(day, first.events.filter { it.uid != next?.uid }, first.tasks, state, model)
                        if (later.isNotEmpty() && !showRest) item(key = "rest") {
                            val n = later.first()
                            val what = listOfNotNull(n.events.size.takeIf { it > 0 }?.let { if (it == 1) "1 event" else "$it events" },
                                n.tasks.size.takeIf { it > 0 }?.let { if (it == 1) "1 task" else "$it tasks" }).joinToString(", ")
                            Row(Modifier.fillMaxWidth().clickable { showRest = true }.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Md), verticalAlignment = Alignment.CenterVertically) {
                                Text("${Dates.day(n.date)}: $what", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Show", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (showRest) later.forEach { d ->
                            stickyHeader(key = "d-${d.date}") { Surface(Modifier.fillMaxWidth()) { CurodavSectionHeader(Dates.day(d.date)) } }
                            dayContent(d.date, d.events, d.tasks, state, model)
                        }
                        item { androidx.compose.foundation.layout.Spacer(Modifier.size(CurodavSpacing.Xl * 4)) }
                    }
                }
                AgendaView.Month -> {
                    Arrows(Dates.day(day), { go(day.minusMonths(1)) }, { go(day.plusMonths(1)) })
                    CurodavMonthGrid(day, first, day, today, { d -> DayMark(dots = Agenda.eventsOn(events, d).size + Agenda.tasksOn(tasks, d).count { !it.finished }) }, { go(it) })
                    HorizontalDivider()
                    LazyColumn(Modifier.fillMaxSize(), state = list) {
                        val e = Agenda.eventsOn(events, day); val t = Agenda.tasksOn(tasks, day)
                        if (e.isEmpty() && t.isEmpty() && day != today) item { CurodavEmpty("Nothing planned", Modifier.fillMaxWidth()) }
                        dayContent(day, e, t, state, model)
                    }
                }
                else -> {
                    val start = if (view == AgendaView.Week) weekStart else day
                    val columns = (0 until view.days).map { start.plusDays(it.toLong()) }
                    Arrows("${columns.first().format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))} to ${columns.last().format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))}",
                        { go(day.minusDays(view.days.toLong())) }, { go(day.plusDays(view.days.toLong())) })
                    Row(Modifier.fillMaxWidth().padding(start = CurodavSpacing.Xl * 2 - CurodavSpacing.Xs)) {
                        columns.forEach { d ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(d.format(DateTimeFormatter.ofPattern(if (view == AgendaView.Week) "EEEEE d" else "EEE d", Locale.ENGLISH)), style = MaterialTheme.typography.labelMedium,
                                    color = if (d == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                // All-day events and tasks due sit above the hours.
                                // A narrow column has no room for task names: it says how many, and a tap opens the day.
                                val due = Agenda.tasksOn(tasks, d).count { !it.finished }
                                val whole: List<Pair<String, () -> Unit>> = Agenda.eventsOn(events, d).filter { it.all_day }.map { e -> e.title to { model.show(Screen.Event(e.uid)) } } +
                                    if (due == 0) emptyList() else listOf((if (view == AgendaView.Week) "○ $due" else if (due == 1) "1 task" else "$due tasks") to { view = AgendaView.Schedule; go(d) })
                                whole.take(3).forEach { (name, open) ->
                                    Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(CurodavSpacing.Xs / 4).background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.extraSmall).clickable(onClick = open))
                                }
                                if (whole.size > 3) Text("+${whole.size - 3}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.clickable { view = AgendaView.Schedule; go(d) })
                            }
                        }
                    }
                    val blocks = columns.flatMapIndexed { i, d ->
                        Agenda.eventsOn(events, d).mapNotNull { e -> Agenda.minutes(e, d)?.let { GridBlock(e.uid, i, it.first, it.last, e.title) } }
                    }
                    CurodavTimeGrid(view.days, blocks, { model.show(Screen.Event(it)) }, { i, hour -> model.show(Screen.Event("", newEvent(columns[i], LocalTime.of(hour, 0)))) }, Modifier.weight(1f))
                }
            }
        }
        }
    }
    if (picking) CurodavDateDialog(day, ::go) { picking = false }
}

/** The next timed event of today, on a card of its own at the top. */
@Composable
private fun NextUp(e: EventItem, today: LocalDate, model: TasksViewModel) {
    val start = Dates.time(e.start_at)
    val minutes = start?.let { java.time.Duration.between(java.time.LocalTime.now(), it).toMinutes() } ?: 0
    val soon = when { minutes < 1 -> "Next, now"; minutes < 60 -> "Next, in $minutes min"; else -> "Next, at ${Dates.clock(start!!)}" }
    Surface(onClick = { model.show(Screen.Event(e.uid)) }, modifier = Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm),
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(soon.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(e.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(times(e, today), e.location).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DayHeading(text: String, color: androidx.compose.ui.graphics.Color) =
    Text(text, Modifier.padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Lg, top = CurodavSpacing.Md, bottom = CurodavSpacing.Xs),
        style = MaterialTheme.typography.titleSmall, color = color)

@Composable
private fun Arrows(label: String, previous: () -> Unit, next: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        IconButton(previous) { Icon(Icons.Filled.ChevronLeft, "Earlier") }
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(CurodavSpacing.Xl * 7), textAlign = TextAlign.Center)
        IconButton(next) { Icon(Icons.Filled.ChevronRight, "Later") }
    }
}

/** A new event of an hour, or of the whole day when no time is given. */
fun newEvent(day: LocalDate, time: LocalTime?, title: String = "", end: LocalTime? = null, tags: List<String> = emptyList()): EventItem {
    if (time == null) return EventItem("", title, start_at = "${day}T00:00", end_at = "${day}T23:59", all_day = true, tags = tags)
    val until = day.atTime(time).let { start -> if (end != null) day.atTime(end) else start.plusHours(1) }
    return EventItem("", title, start_at = Dates.write(day, time), end_at = Dates.write(until.toLocalDate(), until.toLocalTime()), tags = tags)
}
