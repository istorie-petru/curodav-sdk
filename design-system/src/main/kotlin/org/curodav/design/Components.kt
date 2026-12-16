package org.curodav.design

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Top bar with an optional back arrow and trailing actions; the title is one line. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurodavTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) },
        navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        actions = actions,
    )
}

/** The one top bar for every tab root and folder: medium height, collapses on scroll. Pushed screens use CurodavTopBar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurodavTabTopBar(title: String, scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    androidx.compose.material3.MediumTopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        actions = actions, scrollBehavior = scrollBehavior,
    )
}

/** The big title at the top of a page in Sound and Pineart (a library, a board, a playlist): bold, one line, an optional
 *  back arrow and actions, on the page's own background. Pushed settings-like screens use CurodavTopBar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurodavPageTitle(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
        navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        actions = actions,
        colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
    )
}

@OptIn(ExperimentalFoundationApi::class)
/** One list row: leading icon, title, optional second line, optional trailing text. */
@Composable
fun CurodavListRow(
    title: String, icon: ImageVector, modifier: Modifier = Modifier, subtitle: String = "", trailing: String = "",
    onClick: () -> Unit = {}, onLongClick: (() -> Unit)? = null, leading: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Md),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg),
    ) {
        if (leading != null) leading() else TonalIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (trailing.isNotEmpty()) Text(trailing, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CurodavLoading(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun CurodavEmpty(message: String, modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier.padding(CurodavSpacing.Xl), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun CurodavError(message: String, onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier.padding(CurodavSpacing.Xl), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
            Text(message, textAlign = TextAlign.Center)
            if (onRetry != null) OutlinedButton(onClick = onRetry) { Text("Try again") }
        }
    }
}

@Composable
fun CurodavButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false) {
    Button(onClick, modifier, enabled = enabled, colors = if (danger) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error) else ButtonDefaults.buttonColors()) { Text(text) }
}

@Composable
fun CurodavConfirmDialog(title: String, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun CurodavTextDialog(title: String, label: String, initial: String = "", confirm: String = "Save", onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions.Default) },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


/** A round tinted container with an icon; the app's file and folder marker. */
@Composable
fun TonalIcon(icon: ImageVector, size: Dp = 40.dp, shape: androidx.compose.ui.graphics.Shape = CircleShape, container: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.secondaryContainer,
              tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    Box(Modifier.size(size).clip(shape).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size / 2 + 2.dp), tint = tint)
    }
}

/** A group of rows on a card, under a small heading: the one layout of settings, the account card's pages and lists of places. */
@Composable
fun CurodavGroup(title: String? = null, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) Text(title.uppercase(), Modifier.padding(start = CurodavSpacing.Xl, end = CurodavSpacing.Xl, top = CurodavSpacing.Lg, bottom = CurodavSpacing.Sm),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        androidx.compose.material3.Surface(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Md), shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(content = content) }
    }
}

/** One row of a [CurodavGroup]: an icon in a soft square, the title, a line under it and what sits at the end. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CurodavRow(icon: ImageVector?, title: String, summary: String = "", trailing: String = "", onLongClick: (() -> Unit)? = null,
               leading: (@Composable () -> Unit)? = null, end: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
        when {
            leading != null -> leading()
            icon != null -> TonalIcon(icon, size = 36.dp, shape = RoundedCornerShape(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (summary.isNotEmpty()) Text(summary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing.isNotEmpty()) Text(trailing, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        end?.invoke()
    }
}

@Composable
fun CurodavSectionHeader(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Lg, top = CurodavSpacing.Xl, bottom = CurodavSpacing.Xs))
}

@Composable
fun CurodavSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String = "") {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (subtitle.isNotEmpty()) ({ Text(subtitle) }) else null,
        trailingContent = { Switch(checked, onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

/** A row that shows the current choice and opens `onClick` (a dialog or sheet). */
@Composable
fun CurodavValueRow(title: String, value: String, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(title) }, supportingContent = { Text(value) }, modifier = Modifier.clickable(onClick = onClick))
}

/** A single-choice dialog. */
@Composable
fun <T> CurodavChoiceDialog(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth().clickable { onSelect(value); onDismiss() }.padding(vertical = CurodavSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(value == selected, { onSelect(value); onDismiss() })
                        Text(label, Modifier.padding(start = CurodavSpacing.Sm))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Path crumbs that scroll sideways; `crumbs` pairs a label with the value passed to `onClick`. */
@Composable
fun CurodavBreadcrumbs(crumbs: List<Pair<String, String>>, onClick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Md), verticalAlignment = Alignment.CenterVertically) {
        crumbs.forEachIndexed { i, (label, value) ->
            val last = i == crumbs.lastIndex
            if (i > 0) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, Modifier.clip(MaterialTheme.shapes.small).clickable(enabled = !last) { onClick(value) }.padding(horizontal = 6.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = if (last) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary)
        }
    }
}


/** Container and content colours for a kind of file or area, taken from the scheme so Material You recolours them. */
enum class Kind { Folder, Document, Picture, Media, Other }

@Composable
fun kindColors(kind: Kind): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val c = MaterialTheme.colorScheme
    return when (kind) {
        Kind.Folder -> c.primaryContainer to c.onPrimaryContainer
        Kind.Document -> c.secondaryContainer to c.onSecondaryContainer
        Kind.Picture -> c.tertiaryContainer to c.onTertiaryContainer
        Kind.Media -> c.surfaceContainerHighest to c.primary
        Kind.Other -> c.surfaceContainerHighest to c.onSurfaceVariant
    }
}

/** A cover in a wall or a row: the picture (or a drawn cover with the title while there is none), a progress line and the title. */
@Composable
fun CurodavCover(title: String, modifier: Modifier = Modifier, subtitle: String = "", progress: Float? = null, ratio: Float = 2f / 3f,
                 onClick: () -> Unit, caption: Boolean = true, picture: (@Composable () -> Unit)? = null,
                 placeholder: (@Composable () -> Unit)? = null) {
    Column(modifier.curodavPress(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = listOf(title, subtitle).filter { it.isNotEmpty() }.joinToString(", ") },
        verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            if (placeholder != null) placeholder() else CurodavDrawnCover(title, subtitle)
            picture?.invoke()
            if (progress != null) LinearProgressIndicator({ progress }, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
        }
        if (caption) Text(title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Dark enough for white words; the same title always gets the same one. */
private val Cloths = listOf(Color(0xFF7A3B2E), Color(0xFF3F4A7A), Color(0xFF2F5F6F), Color(0xFF4F6742), Color(0xFF6A4A6F), Color(0xFF7A5A24), Color(0xFF45505A))

/** The cover of something without a picture: a cloth with a spine, its title and who made it. */
@Composable
fun CurodavDrawnCover(title: String, byline: String = "") {
    val cloth = Cloths[Math.floorMod(title.hashCode(), Cloths.size)]
    BoxWithConstraints(Modifier.fillMaxSize().background(cloth)) {
        val small = maxWidth < 72.dp
        Box(Modifier.fillMaxHeight().width(if (small) 4.dp else 8.dp).background(Color.Black.copy(alpha = 0.25f)))
        Column(Modifier.fillMaxSize().padding(start = if (small) 8.dp else 18.dp, end = if (small) 4.dp else 10.dp, top = if (small) 6.dp else 14.dp, bottom = if (small) 4.dp else 10.dp),
            verticalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = Color.White, style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (!small && byline.isNotEmpty()) Text(byline, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One figure with its name, for statistics. */
@Composable
fun CurodavStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(CurodavSpacing.Lg)) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
