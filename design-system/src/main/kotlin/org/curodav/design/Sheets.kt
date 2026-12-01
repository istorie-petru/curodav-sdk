package org.curodav.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

/** A titled bottom sheet, opened whole. `scroll` is off for sheets that hold their own list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurodavSheet(title: String, onDismiss: () -> Unit, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column((if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).animateContentSize(CurodavMotion.spring()).padding(horizontal = CurodavSpacing.Xl).padding(bottom = CurodavSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = CurodavSpacing.Xs))
            content()
        }
    }
}

/** One labelled set of choices, wrapping so that all are in sight. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> CurodavChoices(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
        options.forEach { (value, name) -> FilterChip(value == selected, { onSelect(value) }, { Text(name) }) }
    }
}

/** A line of a menu inside a sheet. */
@Composable
fun CurodavAction(label: String, icon: ImageVector? = null, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = CurodavSpacing.Md), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = color)
        Text(label, color = color)
    }
}

/** The app's mark on its squircle. */
@Composable
fun CurodavBrandMark(background: androidx.compose.ui.graphics.Color, foreground: androidx.compose.ui.graphics.painter.Painter, size: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.layout.Box(Modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(size * 0.27f)).background(background)) {
        androidx.compose.foundation.Image(foreground, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
    }
}
