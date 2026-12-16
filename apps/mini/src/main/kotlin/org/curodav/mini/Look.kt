/** The pieces Notes and Files share, so a folder, a file and a note look the same in both. */
package org.curodav.mini

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavSearchBar
import org.curodav.design.CurodavSpacing
import org.curodav.design.TonalIcon

/** One of the pages a chip can switch to (Tasks and Habits share a tab). */
class TitleChoice(val name: String, val chosen: Boolean, val pick: () -> Unit)

/** The square at the start of a file, folder or note row. */
@Composable
fun ItemTile(icon: ImageVector, container: Color, tint: Color, size: Dp = 56.dp) = TonalIcon(icon, size = size, shape = RoundedCornerShape(16.dp), container = container, tint = tint)
