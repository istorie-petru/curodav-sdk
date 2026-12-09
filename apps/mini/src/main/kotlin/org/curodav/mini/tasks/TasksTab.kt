package org.curodav.mini.tasks

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import org.curodav.mini.HeaderRow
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
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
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
fun TasksTab(state: UiState, model: TasksViewModel, switch: @Composable () -> Unit) {
    var filter by rememberSaveable { mutableStateOf(TaskFilter.Today) }
    var tag by rememberSaveable { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    fun stop() { selecting = false; selected = emptySet() }
    BackHandler(selecting) { stop() }
    val tags = remember(state.data.tasks) { state.data.tasks.filter { !it.finished }.flatMap { it.tags }.distinct().sortedBy { it.lowercase() } }
    val shown = filtered(state.tasks, filter, LocalDate.now()).filter { tag.isEmpty() || tag in it.tags }
    val chosen = shown.filter { it.uid in selected }
    Scaffold(topBar = {
        if (selecting) CurodavTopBar("${chosen.size} selected", onBack = { stop() }) {
            IconButton({ model.complete(chosen); stop() }, enabled = chosen.isNotEmpty()) { Icon(Icons.Filled.Check, "Mark done") }
            IconButton({ model.delete(tasks = chosen.map { it.uid }); stop() }, enabled = chosen.isNotEmpty()) { Icon(Icons.Filled.Delete, "Delete") }
        } else HeaderRow("Tasks", {
            IconButton({ selecting = true }) { Icon(Icons.Filled.Checklist, "Select tasks") }
        }, switch)
    }, floatingActionButton = { if (!selecting) NewButton(model) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                TaskFilter.entries.forEach { f -> FilterChip(filter == f, { filter = f }, { Text(f.name) }) }
            }
            if (tags.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                tags.forEach { t -> FilterChip(tag == t, { tag = if (tag == t) "" else t }, { Text(t) }) }
            }
            PullToRefreshBox(state.syncing, model::refresh, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (shown.isEmpty()) item {
                    CurodavEmpty(when (filter) { TaskFilter.Today -> "Nothing due today"; TaskFilter.Upcoming -> "Nothing coming up"; TaskFilter.All -> "No open tasks"; TaskFilter.Done -> "Nothing done yet" }, Modifier.fillMaxWidth())
                }
                items(shown, key = { it.uid }) { t ->
                    fun toggle() { selected = if (t.uid in selected) selected - t.uid else selected + t.uid }
                    Box(Modifier.animateItem()) { Swipeable(t, model, enabled = !selecting) { TaskRow(t, model, trailing = if (selecting) ({ Checkbox(t.uid in selected, { toggle() }) }) else null, onClick = { if (selecting) toggle() else model.show(Screen.Task(t.uid)) }) } }
                }
                item { androidx.compose.foundation.layout.Spacer(Modifier.size(CurodavSpacing.Xl * 4)) }
            }
            }
        }
    }
}
