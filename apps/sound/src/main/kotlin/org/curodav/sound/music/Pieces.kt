package org.curodav.sound.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.curodav.design.CurodavSpacing
import org.curodav.design.curodavPress
import org.curodav.sdk.Track
import org.curodav.sdk.trackCoverUrl
import org.curodav.sound.LocalCovers

/** Opens an album, artist, genre, folder, collection or playlist by its key, from anywhere. */
val LocalOpen = staticCompositionLocalOf<(String) -> Unit> { {} }

/** The room left under the last row of a page, so nothing sits against the bars. */
val PageEnd = PaddingValues(bottom = CurodavSpacing.Xl * 2)

/** A track's cover, or a note on a tonal square. */
@Composable
fun Art(track: Track?, modifier: Modifier = Modifier, size: Int = 300, shape: Shape = MaterialTheme.shapes.medium, picture: String? = null) {
    val covers = LocalCovers.current
    Box(modifier.aspectRatio(1f).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.primary)
        val url = picture ?: track?.takeIf { it.has_cover }?.let { covers?.client?.trackCoverUrl(it, size) }
        if (url != null && covers != null) AsyncImage(url, null, covers.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageTitle(title: String, back: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(title = { Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, actions = actions)
}

@Composable
fun SectionTitle(text: String, all: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Sm, top = CurodavSpacing.Lg), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(vertical = CurodavSpacing.Md), style = MaterialTheme.typography.titleMedium)
        if (all != null) TextButton(onClick = all) { Text("All", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** One compact row: something square or round at the front, two lines, and what can be done at the end. */
@Composable
fun Line(title: String, subtitle: String, onClick: () -> Unit, lead: @Composable () -> Unit, current: Boolean = false, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        lead()
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** A cover with its two lines, for shelves and walls. */
@Composable
fun Tile(group: Music.Group, modifier: Modifier = Modifier, round: Boolean = false, subtitle: String = group.subtitle, onClick: () -> Unit) {
    Column(modifier.curodavPress(onClick = onClick), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Art(group.cover, Modifier.fillMaxWidth(), 400, if (round) CircleShape else MaterialTheme.shapes.medium)
        Text(group.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = if (round) TextAlign.Center else TextAlign.Start)
        if (!round && subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Shelf(groups: List<Music.Group>, size: Dp = 112.dp, subtitle: (Music.Group) -> String = { it.subtitle }) {
    val open = LocalOpen.current
    LazyRow(contentPadding = PaddingValues(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        items(groups, key = { it.key }) { g -> Tile(g, Modifier.width(size), subtitle = subtitle(g)) { open(g.key) } }
    }
}
