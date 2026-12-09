/** A task's due date and tags changed from its row, without opening the task. */
package org.curodav.mini.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.mini.tasks.data.RowRules
import org.curodav.sdk.SpaceInfo
import org.curodav.sdk.TaskItem

fun TasksViewModel.setDue(task: TaskItem, day: java.time.LocalDate) =
    saveTask(task.uid, JsonObject(mapOf("due_at" to JsonPrimitive(RowRules.due(task.due_at, day))))) {}

@Composable
fun TagSheet(task: TaskItem, spaces: List<SpaceInfo>, model: TasksViewModel, close: () -> Unit) {
    CurodavSheet("Tags of ${task.title}", close) {
        if (spaces.all { it.tags.isEmpty() }) Text("No tags yet. Make them in Curodav on the web.")
        spaces.filter { it.tags.isNotEmpty() }.forEach { space ->
            CurodavSectionHeader(space.name)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                space.tags.forEach { tag ->
                    FilterChip(tag in task.tags, {
                        model.saveTask(task.uid, JsonObject(mapOf("tags" to JsonArray(RowRules.toggle(task.tags, tag, spaces).map(::JsonPrimitive))))) {}
                    }, { Text(tag) })
                }
            }
        }
    }
}
