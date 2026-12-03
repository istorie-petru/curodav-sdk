/** Swiping a task: to the right finishes it (or opens it again), to the left moves it to tomorrow. */
package org.curodav.mini.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.design.CurodavSpacing
import org.curodav.mini.tasks.data.Dates
import org.curodav.sdk.TaskItem

/** The task's fields moved to the day after today, keeping its hour; a start after that moves along. */
fun toTomorrow(task: TaskItem, today: LocalDate = LocalDate.now()): JsonObject {
    val next = today.plusDays(1)
    val fields = mutableMapOf("due_at" to JsonPrimitive(Dates.write(next, Dates.time(task.due_at))))
    if (Dates.date(task.start_at)?.let { it >= next } == true) fields["start_at"] = JsonPrimitive(Dates.write(next, null))
    return JsonObject(fields)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Swipeable(task: TaskItem, model: TasksViewModel, enabled: Boolean = true, content: @Composable () -> Unit) {
    // A repeating task's date belongs to its series, so only the tick is offered for it.
    val movable = !task.finished && !task.recurring && Dates.date(task.due_at) != LocalDate.now().plusDays(1)
    val now by rememberUpdatedState(task)
    // The row always springs back: the list itself moves it when the change lands.
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        when (value) {
            SwipeToDismissBoxValue.StartToEnd -> model.tick(now)
            SwipeToDismissBoxValue.EndToStart -> model.tomorrow(now)
            SwipeToDismissBoxValue.Settled -> {}
        }
        false
    }, positionalThreshold = { it * 0.35f })
    SwipeToDismissBox(state, enableDismissFromStartToEnd = enabled, enableDismissFromEndToStart = enabled && movable, gesturesEnabled = enabled, backgroundContent = {
        val side = state.dismissDirection
        if (side == SwipeToDismissBoxValue.Settled) return@SwipeToDismissBox
        val done = side == SwipeToDismissBoxValue.StartToEnd
        val colors = MaterialTheme.colorScheme
        Row(Modifier.fillMaxSize().background(if (done) colors.primaryContainer else colors.tertiaryContainer).padding(horizontal = CurodavSpacing.Xl),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm, if (done) Alignment.Start else Alignment.End)) {
            Icon(if (done) Icons.Filled.Check else Icons.Filled.Event, null, tint = if (done) colors.onPrimaryContainer else colors.onTertiaryContainer)
            Text(if (!done) "Tomorrow" else if (task.finished) "Not done" else "Done", color = if (done) colors.onPrimaryContainer else colors.onTertiaryContainer)
        }
    }) { Surface(color = MaterialTheme.colorScheme.background) { content() } }
}
