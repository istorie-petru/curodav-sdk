/** One habit day edited in place: a tap saves, the note saves when the sheet closes. */
package org.curodav.mini.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.mini.tasks.data.Dates
import org.curodav.sdk.Habit

private fun amount(value: Double) = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

@Composable
fun HabitDaySheet(habit: Habit, date: String, state: UiState, model: TasksViewModel, close: () -> Unit) {
    LaunchedEffect(habit.uid) { model.loadHabit(habit.uid) }
    val full = state.habit?.takeIf { it.uid == habit.uid }
    val entry = full?.days?.firstOrNull { it.date == date }
    val value = habit.week.firstOrNull { it.date == date }?.value ?: entry?.value ?: 0.0
    var note by remember(date, entry?.note) { mutableStateOf(entry?.note.orEmpty()) }
    val done = { if (full != null && note != entry?.note.orEmpty()) model.setDay(habit.uid, date, null, note); close() }
    CurodavSheet("${habit.title}, ${Dates.date(date)?.let { Dates.day(it) } ?: date}", done) {
        if (habit.is_quantity) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            FilledTonalIconButton({ model.setDay(habit.uid, date, (value - 1).coerceAtLeast(0.0)) }, enabled = value > 0) { Icon(Icons.Filled.Remove, "One less") }
            Text("${amount(value)} ${habit.unit}".trim(), style = MaterialTheme.typography.titleLarge)
            FilledTonalIconButton({ model.setDay(habit.uid, date, value + 1) }) { Icon(Icons.Filled.Add, "One more") }
            FilterChip(value >= habit.target, { model.setDay(habit.uid, date, habit.target) }, { Text("Full (${amount(habit.target)})") })
        } else Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            val on = value > 0
            FilterChip(on, { model.setDay(habit.uid, date, 1.0) }, { Text(if (habit.is_avoid) "Slipped" else "Done") })
            FilterChip(!on, { model.setDay(habit.uid, date, 0.0) }, { Text(if (habit.is_avoid) "Clean" else "Not done") })
        }
        // The note is only known once the habit's days have been read from the server.
        if (full != null) OutlinedTextField(note, { note = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("Note for this day") })
    }
}
