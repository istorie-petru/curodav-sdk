package org.curodav.mini.tasks

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import java.time.LocalDate
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSegments
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTopBar
import org.curodav.mini.tasks.data.Dates
import org.curodav.sdk.TaskItem

enum class TaskFilter { Today, Upcoming, All, Done }

fun filtered(tasks: List<TaskItem>, filter: TaskFilter, today: LocalDate): List<TaskItem> {
    val open = tasks.filter { !it.finished }
    val order = compareBy<TaskItem>({ it.due_at == null }, { it.due_at }, { it.title.lowercase() })
    return when (filter) {
        TaskFilter.Today -> open.filter { Dates.date(it.due_at)?.let { d -> d <= today } == true }.sortedWith(order)
        TaskFilter.Upcoming -> open.filter { Dates.date(it.due_at)?.let { d -> d > today } == true }.sortedWith(order)
        TaskFilter.All -> open.sortedWith(order)
        TaskFilter.Done -> tasks.filter { it.status == "done" }.sortedByDescending { it.completed_at ?: it.updated_at.orEmpty() }.take(300)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TasksTab(state: UiState, model: TasksViewModel, switch: List<org.curodav.mini.TitleChoice>) {
    var filter by rememberSaveable { mutableStateOf(TaskFilter.Today) }
    var tag by rememberSaveable { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    fun stop() { selecting = false; selected = emptySet() }
    BackHandler(selecting) { stop() }
    val tags = remember(state.data.tasks) { state.data.tasks.filter { !it.finished }.flatMap { it.tags }.distinct().sortedBy { it.lowercase() } }
    var query by rememberSaveable { mutableStateOf("") }
    val words = query.trim()
    val shown = filtered(state.tasks, filter, LocalDate.now()).filter { tag.isEmpty() || tag in it.tags }
        .filter { words.isEmpty() || it.title.contains(words, ignoreCase = true) || it.tags.any { t -> t.contains(words, ignoreCase = true) } }
    val chosen = shown.filter { it.uid in selected }
    Scaffold(topBar = {
        if (selecting) CurodavTopBar("${chosen.size} selected", onBack = { stop() }) {
            IconButton({ model.complete(chosen); stop() }, enabled = chosen.isNotEmpty()) { Icon(Icons.Filled.Check, "Mark done") }
            IconButton({ model.delete(tasks = chosen.map { it.uid }); stop() }, enabled = chosen.isNotEmpty()) { Icon(Icons.Filled.Delete, "Delete") }
        } else org.curodav.design.CurodavHeader(query, { query = it }, "Search tasks", actions = {
            IconButton({ selecting = true }) { Icon(Icons.Filled.Checklist, "Select tasks") }
            IconButton({ model.add() }) { Icon(Icons.Filled.Add, "New task") }
        }) {
            // One line: when, Habits beside it, then Done and the tags in one menu.
            listOf(TaskFilter.Today, TaskFilter.Upcoming, TaskFilter.All).forEach { f -> org.curodav.design.CurodavChip(f.name, filter == f) { filter = f } }
            switch.firstOrNull { it.name == "Habits" }?.let { h -> org.curodav.design.CurodavChip("Habits", false, h.pick) }
            org.curodav.design.CurodavMenuChip(when { tag.isNotEmpty() -> "#$tag"; filter == TaskFilter.Done -> "Done"; else -> "More" },
                listOf("Done" to { filter = TaskFilter.Done }) + (if (tag.isNotEmpty()) listOf("Every tag" to { tag = "" }) else emptyList()) + tags.map { t -> "#$t" to { tag = t } },
                selected = tag.isNotEmpty() || filter == TaskFilter.Done, checked = { (it == "Done" && filter == TaskFilter.Done) || it == "#$tag" })
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            PullToRefreshBox(state.syncing, model::refresh, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (shown.isEmpty()) item {
                    CurodavEmpty(when (filter) { TaskFilter.Today -> "Nothing due today"; TaskFilter.Upcoming -> "Nothing coming up"; TaskFilter.All -> "No open tasks"; TaskFilter.Done -> "Nothing done yet" }, Modifier.fillMaxWidth())
                }
                // Today splits what is late from what is due today, so old repeating tasks do not bury today's.
                val today = LocalDate.now()
                val late = if (filter == TaskFilter.Today) shown.filter { Dates.date(it.due_at)?.let { d -> d < today } == true } else emptyList()
                val groups = if (late.isEmpty()) listOf("" to shown) else listOf("Overdue" to late, "Today" to (shown - late.toSet()))
                groups.forEach { (heading, list) ->
                if (heading.isNotEmpty() && list.isNotEmpty()) item(key = "h:$heading") {
                    Text(heading, Modifier.padding(start = CurodavSpacing.Lg, top = CurodavSpacing.Md, bottom = CurodavSpacing.Xs), style = MaterialTheme.typography.titleSmall,
                        color = if (heading == "Overdue") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                items(list, key = { it.uid }) { t ->
                    fun toggle() { selected = if (t.uid in selected) selected - t.uid else selected + t.uid }
                    Box(Modifier.animateItem()) { Swipeable(t, model, enabled = !selecting) { TaskRow(t, model, trailing = if (selecting) ({ Checkbox(t.uid in selected, { toggle() }) }) else null, onClick = { if (selecting) toggle() else model.show(Screen.Task(t.uid)) }) } }
                }
                }
                item { androidx.compose.foundation.layout.Spacer(Modifier.size(CurodavSpacing.Xl * 4)) }
            }
            }
        }
    }
}
