/** The three tabs, the reader above them, and the lists. */
package org.curodav.feeds

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.curodav.design.AskForNotifications
import org.curodav.design.CurodavAlertHost
import org.curodav.design.CurodavBottomBarSlot
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavScreens
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSegments
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavStatusStrip
import org.curodav.design.CurodavTopBar
import org.curodav.design.curodavSwipeTabs
import org.curodav.design.rememberCurodavAlerts
import org.curodav.feeds.data.FeedsState
import org.curodav.feeds.data.Format
import org.curodav.feeds.data.Marks
import org.curodav.sdk.FeedItem

@Composable
fun FeedsApp(shell: Shell, model: FeedsViewModel) {
    AskForNotifications()
    val state by model.state.collectAsState()
    val alerts = rememberCurodavAlerts()
    LaunchedEffect(shell.message) { shell.message?.let { alerts.show(it); model.clearMessage() } }
    val root = shell.screens.isEmpty()
    BackHandler(enabled = !root || shell.tab != Tab.Articles || shell.source.isNotEmpty() || shell.group.isNotEmpty()) { model.back() }
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { CurodavAlertHost(alerts) },
        bottomBar = {
            Column(if (root) Modifier else Modifier.navigationBarsPadding()) {
                if (root && (state.offline || state.syncing || state.needsPairing)) CurodavStatusStrip(state.offline, syncing = state.syncing, waiting = state.waiting,
                    offlineText = "Offline, showing what this phone saved", onRetry = model::refresh)
                CurodavBottomBarSlot(root) {
                    NavigationBar {
                        listOf(Triple(Tab.Articles, Icons.AutoMirrored.Filled.Article, "Articles"), Triple(Tab.Feeds, Icons.Filled.RssFeed, "Feeds"), Triple(Tab.Links, Icons.Filled.BookmarkBorder, "Links")).forEach { (tab, icon, name) ->
                            NavigationBarItem(shell.tab == tab, { model.tab(tab) }, { Icon(icon, null) }, label = { Text(name) })
                        }
                    }
                }
            }
        },
    ) { pad ->
        CurodavScreens(shell.tab to shell.screens, { it.second.size }, { (tab, screens) -> if (screens.isEmpty()) tab else "${screens.size}:${screens.last()::class.simpleName}" },
            Modifier.padding(pad).fillMaxSize().curodavSwipeTabs(shell.tab.ordinal, Tab.entries.size, root) { model.tab(Tab.entries[it]) }, order = { it.first.ordinal }) { (tab, screens) ->
            when (val screen = screens.lastOrNull()) {
                null -> when (tab) {
                    Tab.Articles -> ArticlesTab(shell, state, model)
                    Tab.Feeds -> FeedsTab(state, model)
                    Tab.Links -> LinksTab(state, model)
                }
                is Screen.Reader -> ReaderScreen(state.items.firstOrNull { it.uid == screen.uid }, model)
                Screen.Settings -> SettingsScreen(shell, model)
                Screen.About -> AboutScreen(shell, model)
            }
        }
    }
}

@Composable
private fun ArticlesTab(shell: Shell, state: FeedsState, model: FeedsViewModel) {
    val sources = state.kept.sources
    val shown = Format.visible(state.items, sources, shell.show.name, shell.source, shell.group, shell.query)
    val title = when { shell.source.isNotEmpty() -> sources.firstOrNull { it.uid == shell.source }?.title.orEmpty(); shell.group.isNotEmpty() -> shell.group; else -> "Articles" }
    Scaffold(topBar = {
        CurodavTopBar(title, onBack = if (shell.source.isNotEmpty() || shell.group.isNotEmpty()) model::back else null) {
            IconButton({ model.markAllRead() }) { Icon(Icons.Filled.DoneAll, "Mark all read") }
            IconButton({ model.push(Screen.Settings) }) { Icon(Icons.Filled.Settings, "Settings") }
        }
    }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            CurodavSegments(listOf(Show.Unread to "Unread", Show.Starred to "Starred", Show.All to "All"), shell.show, model::show, Modifier.padding(horizontal = CurodavSpacing.Lg))
            OutlinedTextField(shell.query, model::search, Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), singleLine = true, label = { Text("Search") },
                trailingIcon = { if (shell.query.isNotEmpty()) IconButton({ model.search("") }) { Icon(Icons.Filled.Close, "Clear") } })
            if (shown.isEmpty()) CurodavEmpty(when {
                sources.isEmpty() -> "No feeds yet. Add them in Curodav on the web, in the Feeds folder of the explorer."
                shell.show == Show.Unread -> "Nothing unread"
                shell.show == Show.Starred -> "Nothing starred"
                else -> "Nothing found"
            })
            else LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.uid }) { item -> ArticleRow(item, { model.open(item.uid) }, { model.mark(item.uid, starred = !item.starred) }); HorizontalDivider() }
            }
        }
    }
}

@Composable
private fun ArticleRow(item: FeedItem, open: () -> Unit, star: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(start = CurodavSpacing.Lg, top = CurodavSpacing.Sm, bottom = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(Format.head(item), fontWeight = if (item.read) FontWeight.Normal else FontWeight.SemiBold, color = if (item.read) colors.onSurfaceVariant else colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.summary.isNotBlank()) Text(item.summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(item.source_title, Format.ago(item.published)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
        }
        IconButton(star) { Icon(if (item.starred) Icons.Filled.Star else Icons.Filled.StarBorder, if (item.starred) "Unstar" else "Star", tint = if (item.starred) colors.primary else colors.onSurfaceVariant) }
    }
}

@Composable
private fun FeedsTab(state: FeedsState, model: FeedsViewModel) {
    val unread = Marks.unread(state.items)
    val groups = state.kept.sources.groupBy { it.keyword.ifBlank { "No keyword" } }.toSortedMap(compareBy { if (it == "No keyword") "￿" else it.lowercase() })
    Scaffold(topBar = { CurodavTopBar("Feeds") { IconButton({ model.push(Screen.Settings) }) { Icon(Icons.Filled.Settings, "Settings") } } }, contentWindowInsets = WindowInsets(0)) { pad ->
        if (groups.isEmpty()) CurodavEmpty("No feeds yet. Add them in Curodav on the web, in the Feeds folder of the explorer.", Modifier.padding(pad).fillMaxSize())
        else LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            groups.forEach { (group, sources) ->
                item(key = "g$group") {
                    Row(Modifier.fillMaxWidth().clickable { model.filter(group = if (group == "No keyword") "" else group) }.padding(end = CurodavSpacing.Lg), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { CurodavSectionHeader(group) }
                        Text("${sources.sumOf { unread[it.uid] ?: 0 }}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(sources, key = { it.uid }) { s ->
                    Row(Modifier.fillMaxWidth().clickable { model.filter(source = s.uid) }.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.title, fontWeight = if ((unread[s.uid] ?: 0) > 0) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val note = when { s.failures > 2 -> "Not answering: ${s.last_error}"; else -> "Importance: ${s.importance}" }
                            Text(note, style = MaterialTheme.typography.bodySmall, color = if (s.failures > 2) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("${unread[s.uid] ?: 0}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun LinksTab(state: FeedsState, model: FeedsViewModel) {
    val context = LocalContext.current
    Scaffold(topBar = { CurodavTopBar("Links") { IconButton({ model.push(Screen.Settings) }) { Icon(Icons.Filled.Settings, "Settings") } } }, contentWindowInsets = WindowInsets(0)) { pad ->
        if (state.kept.links.isEmpty()) CurodavEmpty("No saved links. Share a page from the browser to Curodav Feeds, or save it in the Feeds folder on the web.", Modifier.padding(pad).fillMaxSize())
        else LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            items(state.kept.links, key = { it.uid }) { l ->
                Column(Modifier.fillMaxWidth().clickable { openPage(context, l.url) }.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm)) {
                    Text(if (l.keywords.isEmpty()) l.title.ifBlank { l.url } else l.keywords.first() + " - " + l.title.ifBlank { l.url }, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (l.summary.isNotBlank()) Text(l.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(android.net.Uri.parse(l.url).host.orEmpty(), l.keywords.drop(1).joinToString(", ")).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
            }
        }
    }
}

fun openPage(context: android.content.Context, url: String) {
    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
