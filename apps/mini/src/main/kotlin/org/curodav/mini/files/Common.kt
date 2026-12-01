package org.curodav.mini.files

import androidx.compose.runtime.remember
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavListRow
import org.curodav.design.Kind
import org.curodav.design.TonalIcon
import org.curodav.design.kindColors
import org.curodav.sdk.FileItem

internal fun ext(item: FileItem) = item.name.substringAfterLast('.', "").lowercase()
internal fun isImage(item: FileItem) = !item.isFolder && ext(item) in FilesViewModel.IMAGES

internal fun kindOf(item: FileItem): Kind = when {
    item.isFolder -> Kind.Folder
    isImage(item) -> Kind.Picture
    ext(item) in setOf("mp3", "flac", "ogg", "opus", "m4a", "wav", "mp4", "mkv", "webm", "mov") -> Kind.Media
    ext(item) in setOf("pdf", "txt", "md", "doc", "docx", "odt", "epub", "tex", "csv") -> Kind.Document
    else -> Kind.Other
}

internal fun iconFor(item: FileItem): ImageVector = when {
    item.isFolder -> Icons.Filled.Folder
    isImage(item) -> Icons.Filled.Image
    ext(item) in setOf("mp3", "flac", "ogg", "opus", "m4a", "wav") -> Icons.Filled.AudioFile
    ext(item) in setOf("mp4", "mkv", "webm", "mov") -> Icons.Filled.Movie
    ext(item) in setOf("pdf", "txt", "md", "doc", "docx", "odt", "epub", "tex", "csv") -> Icons.Filled.Description
    else -> Icons.Filled.InsertDriveFile
}

internal fun areaIcon(name: String): ImageVector = when (name.lowercase()) {
    "documents" -> Icons.Filled.Description
    "pictures" -> Icons.Filled.Image
    "music" -> Icons.Filled.MusicNote
    "videos" -> Icons.Filled.Movie
    "downloads" -> Icons.Filled.Download
    else -> Icons.Filled.Folder
}

internal fun areaKind(name: String): Kind = when (name.lowercase()) {
    "documents" -> Kind.Document
    "pictures" -> Kind.Picture
    "music", "videos" -> Kind.Media
    "downloads" -> Kind.Other
    else -> Kind.Folder
}

internal fun sizeText(n: Long): String = when {
    n < 1024 -> "$n B"
    n < 1024 * 1024 -> "%.1f KB".format(n / 1024.0)
    n < 1024L * 1024 * 1024 -> "%.1f MB".format(n / 1024.0 / 1024.0)
    else -> "%.1f GB".format(n / 1024.0 / 1024.0 / 1024.0)
}

/** The picture of a file when it has one, else a tinted tile with its icon; a check mark when selected. */
@Composable
internal fun FileThumb(item: FileItem, model: FilesViewModel, size: Dp = 56.dp, corner: Dp = 16.dp, selected: Boolean = false) {
    val bmp by produceState(model.cachedThumbnail(item), item.path) { if (value == null) value = model.thumbnail(item) }
    val (container, tint) = kindColors(kindOf(item))
    val shape = RoundedCornerShape(corner)
    val b = bmp
    if (selected) TonalIcon(Icons.Filled.Check, size = size, shape = shape, container = MaterialTheme.colorScheme.primary, tint = MaterialTheme.colorScheme.onPrimary)
    else if (b != null) Image(b, null, Modifier.size(size).clip(shape), contentScale = ContentScale.Crop)
    else TonalIcon(iconFor(item), size = size, shape = shape, container = container, tint = tint)
}

/** A file or folder row. Long-press starts selection; while selecting, a tap toggles. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileRow(
    item: FileItem, marks: RowMarks, model: FilesViewModel, settings: AppSettings, onMenu: (FileItem) -> Unit,
    showFolder: Boolean = false, onOpen: (FileItem) -> Unit,
) {
    val (selecting, selected, saved) = marks
    val detail = remember(item, marks, settings.showDetails, showFolder) {
        buildList {
            if (showFolder) add(item.path.substringBeforeLast('/', "").removePrefix("Home").trim('/').ifEmpty { "Home" })
            if (settings.showDetails) { if (!item.isFolder) add(sizeText(item.size)); if (!showFolder && item.modified.length >= 10) add(item.modified.take(10)) }
            if (saved) add("saved on this device")
        }.joinToString(" · ")
    }
    Box {
        CurodavListRow(item.name, iconFor(item), subtitle = detail, leading = { FileThumb(item, model, selected = selected) },
            onClick = { if (selecting) model.toggleSelect(item.path) else onOpen(item) },
            onLongClick = { model.toggleSelect(item.path) })
        if (!selecting) IconButton(onClick = { onMenu(item) }, Modifier.align(Alignment.CenterEnd)) { Icon(Icons.Filled.MoreVert, "Actions for ${item.name}") }
    }
}
