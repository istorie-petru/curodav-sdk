/** Home: search, then playlists, mixes and songs that play with one tap, with albums and artists further down. */
package org.curodav.sound.music

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.filled.History
import org.curodav.design.CurodavRecapCard
import org.curodav.design.recapSeason
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import java.time.LocalDate
import org.curodav.design.CurodavEmpty
import org.curodav.design.curodavPress
import org.curodav.sdk.Track
import org.curodav.sdk.playlistPictureUrl
import org.curodav.sound.LocalCovers

/** The side margin and the air between two parts of a page. */
val Side = 20.dp
private val Between = 28.dp

/** Something Home can play at once or open. */
private data class Shortcut(val name: String, val open: String, val tracks: List<Track>, val picture: String? = null) {
    val cover get() = tracks.firstOrNull { it.has_cover }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
fun HomePage(state: MusicState, model: MusicViewModel, search: () -> Unit, settings: () -> Unit, all: (String) -> Unit, review: () -> Unit = {}) {
    val open = LocalOpen.current
    val covers = LocalCovers.current
    val year = LocalDate.now().year
    val day = remember { LocalDate.now().toEpochDay() }
    // One seed while the app lives, so songs keep their places on coming back to the page.
    val seed = rememberSaveable { System.currentTimeMillis() }
    LaunchedEffect(Unit) { model.refreshCollections() }
    val byPath = remember(state.tracks) { state.tracks.associateBy { it.path } }
    fun songs(paths: List<String>) = paths.mapNotNull { byPath[it] }
    val playlists = remember(state.playlists, byPath) {
        state.playlists.items.map { p -> Shortcut(p.name, "playlist:${p.uid}", songs(p.tracks), p.picture.takeIf { it.isNotEmpty() }?.let { covers?.client?.playlistPictureUrl(p) }) }
    }
    val albums = remember(state.tracks, seed) { Music.albums(state.tracks).shuffled(kotlin.random.Random(day)).take(12) }
    val heard = remember(state.tracks) { Music.heard(state.tracks).take(12) }
    val fresh = remember(state.tracks) { Music.recentAlbums(state.tracks).take(12) }
    val artists = remember(state.tracks) { Music.artists(state.tracks).sortedByDescending { g -> g.tracks.sumOf { it.plays } }.take(12) }
    // Favourites and the playlists with songs; albums heard lately fill the four places when there are few.
    val tiles = remember(state.tracks, playlists, heard) {
        buildList {
            state.tracks.filter { it.favourite }.takeIf { it.isNotEmpty() }?.let { add(Shortcut("Favourites", "list:favourites", it)) }
            addAll(playlists.filter { it.tracks.isNotEmpty() }.sortedByDescending { p -> p.tracks.maxOf { it.last_played.orEmpty() } })
            addAll((heard + fresh).distinctBy { it.key }.map { Shortcut(it.title, it.key, it.tracks) })
        }.take(4)
    }
    val made = remember(state.tracks, state.playlists, day, tiles) {
        listOf(Shortcut("Daily mix", "", Picks.daily(state.tracks, day))) +
            state.playlists.collections.map { Shortcut(it.name, "collection:${it.key}", songs(it.tracks)) }
    }.filter { it.tracks.isNotEmpty() }
    val grid = remember(state.tracks, seed) { Picks.grid(state.tracks, seed) }
    fun play(s: Shortcut) { model.player.play(s.tracks.map { it.path }) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = Side, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = search).padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Artists, albums, songs", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = settings, Modifier.padding(start = 6.dp)) { Icon(Icons.Outlined.Settings, "Settings") }
        }
        PullToRefreshBox(state.refreshing, model::refresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            if (state.tracks.isEmpty()) item { CurodavEmpty(NO_MUSIC, Modifier.fillMaxWidth()) }
            if (recapSeason() && state.tracks.isNotEmpty()) item { CurodavRecapCard("Your Sound Replay $year is in", review, Modifier.padding(horizontal = Side, vertical = 8.dp)) }
            // A tap plays; holding opens.
            item {
                Column(Modifier.padding(horizontal = Side, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    tiles.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { s ->
                                Row(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
                                    .combinedClickable(onClickLabel = "Play ${s.name}", onLongClickLabel = "Open ${s.name}", onLongClick = { open(s.open) }) { play(s) },
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Art(s.cover, Modifier.size(56.dp), 160, RoundedCornerShape(0.dp), s.picture)
                                    Text(s.name, Modifier.padding(end = 8.dp, top = 6.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            if (made.isNotEmpty()) {
                item { Heading("Made for you") }
                item { Covers(made, { play(it) }, { if (it.open.isNotEmpty()) open(it.open) }) }
            }
            if (grid.isNotEmpty()) {
                item { Heading("Songs") }
                item {
                    Column(Modifier.padding(horizontal = Side), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        grid.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEach { (track, why) ->
                                    Row(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
                                        .combinedClickable(onClickLabel = "Play ${track.title}") {
                                            // The song, then songs like it.
                                            model.player.play(Picks.similar(state.tracks.shuffled().take(60).filter { it.path != track.path } + track, track).map { it.path })
                                        }.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Art(track, Modifier.size(48.dp), 120, MaterialTheme.shapes.small)
                                        Column {
                                            Text(track.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                if (why == Picks.Why.Forgotten) Icon(Icons.Filled.History, "Not heard for a while", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(track.artist.ifBlank { "Unknown artist" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            if (playlists.isNotEmpty()) {
                item { Heading("Your playlists") { all("playlists") } }
                item { Covers(playlists, { open(it.open) }, { play(it) }) }
            }
            if (albums.isNotEmpty()) { item { Heading("Albums for you") { all("albums") } }; item { Albums(albums) } }
            if (artists.isNotEmpty()) {
                item { Heading("Artists for you") { all("artists") } }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = Side), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(artists, key = { it.key }) { g ->
                            Column(Modifier.width(96.dp).curodavPress { open(g.key) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Art(g.cover, Modifier.size(96.dp), 300, CircleShape)
                                Text(g.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
            if (fresh.isNotEmpty()) { item { Heading("New in your library") { all("recent") } }; item { Albums(fresh) } }
        }
        }
    }
}

@Composable
private fun Heading(text: String, all: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = Side, end = 8.dp, top = Between, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (all != null) TextButton(onClick = all) { Text("All") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Covers(list: List<Shortcut>, onClick: (Shortcut) -> Unit, onHold: (Shortcut) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = Side), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(list, key = { it.open.ifEmpty { it.name } }) { s ->
            Column(Modifier.width(128.dp).combinedClickable(onLongClick = { onHold(s) }) { onClick(s) }) {
                Art(s.cover, Modifier.size(128.dp), 400, MaterialTheme.shapes.large, s.picture)
                Text(s.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Albums(groups: List<Music.Group>) {
    val open = LocalOpen.current
    LazyRow(contentPadding = PaddingValues(horizontal = Side), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(groups, key = { it.key }) { g -> Tile(g, Modifier.width(128.dp)) { open(g.key) } }
    }
}
