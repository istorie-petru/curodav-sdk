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

/** Search and add in one row, at the top of the Notes and Files pages. */
@Composable
fun SearchAddRow(query: String, onQuery: (String) -> Unit, hint: String, addLabel: String, onAdd: () -> Unit, modifier: Modifier = Modifier, onSearch: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Lg, bottom = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
        CurodavSearchBar(query, onQuery, hint, Modifier.weight(1f), onSearch = onSearch)
        FilledIconButton(onAdd, Modifier.size(52.dp)) { Icon(Icons.Filled.Add, addLabel) }
    }
}

/** A folder on a page's first screen: a space of the notes, a collection, a folder of Home or a device. */
@Composable
fun FolderTile(name: String, detail: String, icon: ImageVector, container: Color, tint: Color, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().aspectRatio(1.25f).clickable(onClick = onClick), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = tint)) {
        Column(Modifier.fillMaxSize().padding(CurodavSpacing.Lg), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, null, Modifier.size(32.dp))
            Column {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The square at the start of a file, folder or note row. */
@Composable
fun ItemTile(icon: ImageVector, container: Color, tint: Color, size: Dp = 56.dp) = TonalIcon(icon, size = size, shape = RoundedCornerShape(16.dp), container = container, tint = tint)
