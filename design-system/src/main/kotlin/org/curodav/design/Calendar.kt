package org.curodav.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** One choice of a few, all in sight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> CurodavSegments(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(value == selected, { onSelect(value) }, SegmentedButtonDefaults.itemShape(i, options.size), icon = {}) { Text(label, maxLines = 1) }
        }
    }
}

/** The round check of a task: a 48dp target around a small circle. */
@Composable
fun CurodavTick(done: Boolean, label: String, onClick: () -> Unit, enabled: Boolean = true, partial: Boolean = false) {
    val color = MaterialTheme.colorScheme.primary
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick)
        .semantics { contentDescription = "$label, ${if (done) "done" else "not done"}" }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (done) color else if (partial) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .border(2.dp, if (done || partial) color else MaterialTheme.colorScheme.outline, CircleShape), contentAlignment = Alignment.Center) {
            if (done) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

/** What a day of a month grid shows. */
data class DayMark(val dots: Int = 0, val filled: Boolean = false, val half: Boolean = false)

/** A month as weeks of days; `first` is the first day of a week, 1 for Monday and 7 for Sunday. */
@Composable
fun CurodavMonthGrid(month: LocalDate, first: Int, selected: LocalDate?, today: LocalDate, mark: (LocalDate) -> DayMark, onDay: (LocalDate) -> Unit) {
    val start = month.withDayOfMonth(1)
    val lead = (start.dayOfWeek.value - first + 7) % 7
    val cells = (lead + start.lengthOfMonth() + 6) / 7 * 7
    Column(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Sm)) {
        Row {
            (0 until 7).forEach { i ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(java.time.DayOfWeek.of((first - 1 + i) % 7 + 1).getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        (0 until cells step 7).forEach { week ->
            Row {
                (0 until 7).forEach { i ->
                    val day = start.plusDays((week + i - lead).toLong())
                    val inside = day.month == start.month
                    Box(Modifier.weight(1f).height(48.dp).clickable(enabled = inside) { onDay(day) }, contentAlignment = Alignment.Center) {
                        if (inside) {
                            val m = mark(day)
                            val scheme = MaterialTheme.colorScheme
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(32.dp).clip(CircleShape)
                                    .background(if (m.filled) scheme.primary else if (m.half) scheme.primaryContainer else if (day == selected) scheme.secondaryContainer else Color.Transparent)
                                    .border(if (day == today) 2.dp else 0.dp, if (day == today) scheme.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                                    Text("${day.dayOfMonth}", style = MaterialTheme.typography.bodyMedium,
                                        color = if (m.filled) scheme.onPrimary else if (m.half) scheme.onPrimaryContainer else scheme.onSurface)
                                }
                                Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    repeat(m.dots.coerceAtMost(3)) { Box(Modifier.size(4.dp).clip(CircleShape).background(scheme.primary)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A timed block of a day, in minutes from midnight. */
data class GridBlock(val key: String, val day: Int, val from: Int, val to: Int, val title: String)

/** Where a block stands among those it overlaps: its lane and how many lanes share the width. */
fun lanes(blocks: List<GridBlock>): Map<GridBlock, Pair<Int, Int>> {
    val out = LinkedHashMap<GridBlock, Pair<Int, Int>>()
    blocks.groupBy { it.day }.values.forEach { day ->
        var cluster = mutableListOf<Pair<GridBlock, Int>>()
        val ends = mutableListOf<Int>()
        var until = -1
        fun close() { cluster.forEach { (b, lane) -> out[b] = lane to ends.size }; cluster = mutableListOf(); ends.clear() }
        day.sortedWith(compareBy({ it.from }, { it.to })).forEach { b ->
            if (b.from >= until) close()
            val end = maxOf(b.to, b.from + 30)
            val lane = ends.indexOfFirst { it <= b.from }.takeIf { it >= 0 } ?: ends.size.also { ends.add(0) }
            ends[lane] = end
            until = maxOf(until, end)
            cluster.add(b to lane)
        }
        close()
    }
    return out
}

/** Days side by side over the hours. A tap opens a block; a long press on an empty place asks for a new one there. */
@Composable
fun CurodavTimeGrid(days: Int, blocks: List<GridBlock>, onBlock: (String) -> Unit, onEmpty: (day: Int, hour: Int) -> Unit, modifier: Modifier = Modifier, startHour: Int = 7) {
    val hour = 56.dp
    val gutter = 44.dp
    val scroll = rememberScrollState(with(LocalDensity.current) { (hour * startHour).roundToPx() })
    BoxWithConstraints(modifier.fillMaxWidth().verticalScroll(scroll)) {
        val column = (maxWidth - gutter) / days
        Box(Modifier.fillMaxWidth().height(hour * 24).pointerInput(days) {
            detectTapGestures(onLongPress = { at ->
                val x = at.x - gutter.toPx()
                if (x >= 0) onEmpty((x / column.toPx()).toInt().coerceIn(0, days - 1), (at.y / hour.toPx()).toInt().coerceIn(0, 23))
            })
        }) {
            (0 until 24).forEach { h ->
                Text("%02d".format(h), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.offset(x = CurodavSpacing.Md, y = hour * h))
                HorizontalDivider(Modifier.offset(x = gutter, y = hour * h).width(column * days), color = MaterialTheme.colorScheme.outlineVariant)
            }
            lanes(blocks).forEach { (b, place) ->
                val (lane, of) = place
                Text(b.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.offset(x = gutter + column * b.day + column / of * lane, y = hour * (b.from / 60f)).width(column / of - 2.dp)
                        .heightIn(min = 24.dp).height(hour * ((maxOf(b.to - b.from, 30)) / 60f)).clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.primaryContainer).clickable { onBlock(b.key) }.padding(CurodavSpacing.Xs))
            }
        }
    }
}

/** The system-style date dialog; days are exchanged as local dates. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurodavDateDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = initial.toEpochDay() * 86_400_000)
    androidx.compose.material3.DatePickerDialog(onDismissRequest = onDismiss,
        confirmButton = { androidx.compose.material3.TextButton({ state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(it / 86_400_000)) }; onDismiss() }) { Text("OK") } },
        dismissButton = { androidx.compose.material3.TextButton(onDismiss) { Text("Cancel") } }) { androidx.compose.material3.DatePicker(state) }
}

/** A 24-hour time dialog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurodavTimeDialog(initial: java.time.LocalTime, onPick: (java.time.LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = androidx.compose.material3.rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    androidx.compose.material3.AlertDialog(onDismissRequest = onDismiss, text = { androidx.compose.material3.TimePicker(state) },
        confirmButton = { androidx.compose.material3.TextButton({ onPick(java.time.LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("OK") } },
        dismissButton = { androidx.compose.material3.TextButton(onDismiss) { Text("Cancel") } })
}
