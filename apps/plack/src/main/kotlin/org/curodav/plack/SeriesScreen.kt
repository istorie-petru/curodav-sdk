package org.curodav.plack

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTopBar

/** One series: where to go on, keeping the next volumes on the phone, and every volume with the gaps between them. */
@Composable
fun SeriesScreen(name: String, state: MediaState, model: MediaViewModel) {
    val volumes = remember(state.items, name) { Series.volumes(state.items, name) }
    Scaffold(topBar = { CurodavTopBar("Series", onBack = model::back) }) { pad ->
        if (volumes.isEmpty()) { CurodavEmpty("This series is no longer in the library", Modifier.padding(pad).fillMaxSize()); return@Scaffold }
        val next = remember(volumes) { Series.goOn(volumes) }
        val toKeep = remember(volumes, state.downloads, state.queued) {
            Series.toKeep(volumes, { v -> model.isDownloaded(v) || v.readableFile()?.let { downloadKey(v.uid, it) in state.queued } == true })
        }
        LazyColumn(Modifier.padding(pad).fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = CurodavSpacing.Xl)) {
            item {
                Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                    Text(name, style = MaterialTheme.typography.headlineSmall)
                    val authors = volumes.firstOrNull { it.authors.isNotEmpty() }?.authors?.joinToString(", ").orEmpty()
                    val count = "${volumes.size} ${if (volumes.size == 1) "volume" else "volumes"}, ${volumes.count(Series::isRead)} read"
                    Text(listOf(authors, count).filter { it.isNotBlank() }.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    next?.let { v ->
                        val verb = if ((v.read_fraction ?: 0.0) > 0) "Continue" else "Read"
                        CurodavButton(Series.number(v)?.let { "$verb volume ${Series.label(it)}" } ?: verb, { model.open(v) }, Modifier.fillMaxWidth(), enabled = state.opening == null)
                    }
                    if (toKeep.isNotEmpty()) androidx.compose.material3.OutlinedButton({ toKeep.forEach { v -> v.readableFile()?.let { model.download(v, it) } } }, Modifier.fillMaxWidth()) {
                        Text(if (toKeep.size == 1) "Download the next volume" else "Download the next ${toKeep.size}")
                    }
                }
            }
            items(Series.rows(volumes), key = { it.item?.uid ?: "gap ${it.number}" }) { row ->
                val v = row.item
                if (v == null) {
                    Text("Volume ${Series.label(row.number!!)} · not in your library", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Md),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val kept = remember(v, state.downloads) { model.isDownloaded(v) }
                    val read = when {
                        Series.isRead(v) -> "Read"
                        (v.read_fraction ?: 0.0) > 0 -> "${((v.read_fraction ?: 0.0) * 100).toInt()} % read"
                        v.readableFile() == null -> "No file to read"
                        else -> "Not read"
                    }
                    Row(Modifier.fillMaxWidth().clickable { model.show(Screen.Item(v.uid)) }.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                        Cover(v, Modifier.width(48.dp), subtitle = "", size = 200, caption = false) { model.show(Screen.Item(v.uid)) }
                        Column(Modifier.weight(1f)) {
                            Text(Series.number(v)?.let { "Volume ${Series.label(it)}" } ?: v.title)
                            Text(if (kept) "$read · on this device" else read, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
