package org.curodav.sound.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.sdk.Track
import org.curodav.sound.music.QueuedSong.Status

private fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"

/** The Settings row's value: how many songs are on their way, or that none are. */
fun queueSummary(state: MusicState): String {
    val running = state.queue.count { it.status == Status.Downloading }
    val waiting = state.queue.size - running
    val parts = listOfNotNull(running.takeIf { it > 0 }?.let { "$it downloading" }, waiting.takeIf { it > 0 }?.let { "$it waiting" },
        state.failed.size.takeIf { it > 0 }?.let { "$it could not download" })
    return parts.joinToString(", ").ifEmpty { "Empty" }
}

@UnstableApi
@Composable
fun DownloadsPage(state: MusicState, model: MusicViewModel, back: () -> Unit) {
    val byPath = state.tracks.associateBy { it.path }
    val running = state.queue.count { it.status == Status.Downloading }
    val wifi = state.queue.filter { it.status == Status.WaitingForWifi }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Download queue", back)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PageEnd) {
            if (state.queue.isEmpty() && state.failed.isEmpty()) item {
                CurodavEmpty("Nothing waiting. Songs you download show here until they are on the phone.", Modifier.fillMaxWidth())
            }
            if (state.queue.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = CurodavSpacing.Lg).padding(bottom = CurodavSpacing.Sm), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                        Text("${songs(state.queue.size - running)} waiting, $running downloading", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                            if (wifi.isNotEmpty()) Button({ model.downloadNow(wifi.map { it.path }) }) { Text("Download all now") }
                            OutlinedButton(model::cancelQueue) { Text("Cancel all") }
                        }
                    }
                }
                items(state.queue, key = { "q:" + it.path }) { song ->
                    QueueRow(byPath[song.path], song) {
                        if (song.status == Status.WaitingForWifi) IconButton({ model.downloadNow(listOf(song.path)) }) { Icon(Icons.Filled.Download, "Download now") }
                        IconButton({ model.cancelQueued(song.path) }) { Icon(Icons.Filled.Close, "Cancel") }
                    }
                }
            }
            if (state.failed.isNotEmpty()) {
                item { CurodavSectionHeader("Could not download") }
                items(state.failed, key = { "f:" + it.path }) { song ->
                    QueueRow(byPath[song.path], song) { TextButton({ model.downloadNow(listOf(song.path)) }) { Text("Try again") } }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(track: Track?, song: QueuedSong, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        Art(track, Modifier.size(48.dp), 120, MaterialTheme.shapes.small)
        Column(Modifier.weight(1f)) {
            Text(track?.title?.ifBlank { null } ?: song.path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!track?.artist.isNullOrBlank()) Text(track!!.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(when (song.status) {
                Status.Downloading -> "Downloading"
                Status.WaitingForWifi -> "Waiting for Wi-Fi"
                Status.WaitingForConnection -> "Waiting for a connection"
                Status.Failed -> "Could not download"
            }, style = MaterialTheme.typography.labelSmall, color = when (song.status) {
                Status.Downloading -> MaterialTheme.colorScheme.primary
                Status.Failed -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            })
        }
        Row { actions() }
    }
}
