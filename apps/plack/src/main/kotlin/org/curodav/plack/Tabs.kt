package org.curodav.plack

import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavChoices
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.curodav.design.CurodavMoreOptions
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTabTopBar
import org.curodav.sdk.MediaItem

private val CoverWidth = 108.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryTab(state: MediaState, model: MediaViewModel) {
    val walls = Catalogue.Wall.entries
    val pager = rememberPagerState { walls.size }
    val scope = rememberCoroutineScope()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(Catalogue.Sort.Added) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf("") }
    var filters by remember { mutableStateOf(false) }
    var tag by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    var series by rememberSaveable { mutableStateOf("") }
    val narrow = Catalogue.Narrow(tag, author, series)
    Column(Modifier.fillMaxSize()) {
            if (searching) SearchRow(query, { query = it }, "Search the library") { searching = false; query = "" }
            else TopRow("Library", walls.mapIndexed { i, wall -> i to wall.label }, pager.currentPage, { i -> scope.launch { pager.animateScrollToPage(i) } }) {
                IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, "Search") }
                IconButton(onClick = { filters = true }) { Icon(Icons.Filled.FilterList, "Sort and filter", tint = if (status != null || narrow.any) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }
                IconButton(onClick = { model.show(Screen.Add) }) { Icon(Icons.Filled.Add, "Add to the library") }
            }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                val wall = walls[page]
                val shown = remember(state.items, query, sort, status, kind, wall, narrow) {
                    Catalogue.sorted(state.items.filter { item -> Catalogue.inWall(item, wall) && (status == null || item.status == status) &&
                        (wall != Catalogue.Wall.Books || kind.isEmpty() || item.type == kind) && narrow.keeps(item) && Catalogue.matches(item, query) }, sort)
                }
                androidx.compose.material3.pulltorefresh.PullToRefreshBox(state.loading, model::refresh, Modifier.fillMaxSize()) {
                LazyVerticalGrid(GridCells.Adaptive(CoverWidth), Modifier.fillMaxSize(), contentPadding = PaddingValues(Side),
                    horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
                    if (wall == Catalogue.Wall.Books) item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                            listOf("" to "Everything", "book" to "Books", "manga" to "Manga").forEach { (key, name) -> FilterChip(kind == key, { kind = key }, { Text(name) }) }
                        }
                    }
                    if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        CurodavEmpty(when {
                            query.isNotBlank() || status != null || narrow.any -> "Nothing matches"
                            else -> "Nothing here yet"
                        }, Modifier.fillMaxWidth())
                    } else item(span = { GridItemSpan(maxLineSpan) }) { Text(if (shown.size == 1) "1 entry" else "${shown.size} entries", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(shown, key = { it.uid }) { Cover(it) { model.show(Screen.Item(it.uid)) } }
                }
                }
            }
    }
    if (filters) CurodavSheet("Sort and filter", { filters = false }) {
        CurodavChoices("Sort by", Catalogue.Sort.entries.map { it to it.label }, sort) { sort = it }
        CurodavChoices("Status", listOf(null to "Any", "planned" to "Planned", "current" to "In progress", "finished" to "Finished", "paused" to "On hold", "dropped" to "Dropped"), status) { status = it }
        // Each list offers what the wall in view holds.
        val here = state.items.filter { Catalogue.inWall(it, walls[pager.currentPage]) }
        CurodavMoreOptions("Tag, author and series", open = tag.isNotEmpty() || author.isNotEmpty() || series.isNotEmpty()) {
            listOf(Triple("Tag", Catalogue.frequent(here.flatMap { it.tags }), tag), Triple("Author", Catalogue.frequent(here.flatMap { it.authors }), author),
                Triple("Series", Catalogue.frequent(here.map { it.series }), series)).forEach { (name, values, chosen) ->
                val offered = (listOf(chosen) + values).filter { it.isNotEmpty() }.distinct()
                if (offered.isNotEmpty()) CurodavChoices(name, listOf("" to "Any") + offered.map { it to it }, chosen) { when (name) { "Tag" -> tag = it; "Author" -> author = it; else -> series = it } }
            }
        }
    }
}

