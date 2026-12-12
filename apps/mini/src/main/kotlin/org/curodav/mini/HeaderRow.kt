/** The one header of Mini's tabs: the page's name with its actions at the end, and the filter chips on the line below. */
package org.curodav.mini

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** One of the pages the title can switch to (Tasks and Habits share a tab). */
class TitleChoice(val name: String, val chosen: Boolean, val pick: () -> Unit)

@Composable
fun HeaderRow(title: String, actions: @Composable RowScope.() -> Unit = {}, choices: List<TitleChoice> = emptyList(), filters: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (choices.isEmpty()) Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else {
                    // The title is the switch: "Tasks ▾" opens Tasks or Habits, so the switch needs no row of its own.
                    var open by remember { mutableStateOf(false) }
                    Row(Modifier.clip(MaterialTheme.shapes.small).clickable { open = true }.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
                        Icon(Icons.Filled.ArrowDropDown, "Switch page")
                    }
                    DropdownMenu(open, { open = false }) {
                        choices.forEach { c -> DropdownMenuItem({ Text(c.name) }, { open = false; c.pick() }, trailingIcon = if (c.chosen) ({ Icon(Icons.Filled.Check, null) }) else null) }
                    }
                }
            }
            actions()
            org.curodav.design.CurodavHeaderEnd()
        }
        if (filters != null) {
            // Chips that do not fit fade out at the edge, so it shows there are more; short rows never reach it.
            Box(Modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                val edge = 24.dp.toPx()
                drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - edge, endX = size.width), blendMode = BlendMode.DstIn)
            }) { filters() }
        }
    }
}
