package org.curodav.captures

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import org.curodav.captures.cloud.CloudViewModel
import org.curodav.captures.data.Logic
import org.curodav.design.CurodavAction
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavDateDialog
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import java.time.LocalDate

/**
 * When a selection was taken: move it to one day (each keeps its own time), or shift every date by hours and minutes, earlier or later
 * (a camera whose clock was wrong). Either way the app offers Undo, which puts back each exact date.
 */
@Composable
fun DateSheet(uids: List<String>, firstDay: String, model: CloudViewModel, close: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    var hours by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("") }
    var earlier by remember { mutableStateOf(true) }
    CurodavSheet(if (uids.size == 1) "Change date" else "Change date of ${uids.size}", close) {
        Column(verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            CurodavAction("Move to one day…") { picking = true }
            Text("Or shift by", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(hours, { hours = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(), label = { Text("Hours") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(), label = { Text("Minutes") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                FilterChip(earlier, { earlier = true }, { Text("Earlier") })
                FilterChip(!earlier, { earlier = false }, { Text("Later") })
            }
            val shift = Logic.shiftMinutes(hours, minutes, earlier)
            CurodavButton("Shift", { shift?.let { model.shift(uids, it) }; close() }, Modifier.fillMaxWidth(), enabled = shift != null)
        }
    }
    if (picking) CurodavDateDialog(runCatching { LocalDate.parse(firstDay) }.getOrDefault(LocalDate.now()), { day ->
        picking = false; model.redate(uids, day.toString()); close()
    }) { picking = false }
}
