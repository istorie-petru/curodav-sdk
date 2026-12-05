package org.curodav.plack

import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.statusBarsPadding
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavListRow
import org.curodav.design.CurodavLoading
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavStat
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTabTopBar
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow
import org.curodav.design.ThemeMode
import org.curodav.design.CurodavProfileRow
import org.curodav.sdk.person

/** The brand squircle with the mark, drawn from the same vector the launcher icon uses. */
@Composable
fun BrandMark(size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(colorResource(R.color.ic_launcher_background))) {
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

private fun time(seconds: Int) = when {
    seconds == 0 -> "0 min"
    seconds < 60 -> "under a minute"
    seconds < 3600 -> "${seconds / 60} min"
    else -> "${seconds / 3600} h ${seconds % 3600 / 60} min"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreTab(state: MediaState, model: MediaViewModel) {
    var confirm by remember { mutableStateOf(false) }
    Scaffold(contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally) {
                BrandMark(80.dp)
                Text("Curodav Plack", Modifier.padding(top = CurodavSpacing.Lg), style = MaterialTheme.typography.headlineMedium)
                Text("Your books and films from Curodav, on your phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            listOf(Triple("Downloads", Icons.Filled.DownloadDone, Screen.Downloads),
                Triple("Settings", Icons.Filled.Settings, Screen.Settings), Triple("About", Icons.Filled.Info, Screen.About)).forEach { (name, icon, screen) ->
                ListItem(headlineContent = { Text(name) }, leadingContent = { Icon(icon, null) }, modifier = Modifier.clickable { model.show(screen) })
            }
            ListItem(headlineContent = { Text("Refresh the library") }, supportingContent = { Text("${state.items.size} entries") },
                leadingContent = { Icon(Icons.Filled.Refresh, null) }, modifier = Modifier.clickable { model.refresh() })
            ListItem(headlineContent = { Text("Sign out") }, supportingContent = { Text(state.connection?.baseUrl.orEmpty()) },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.Logout, null) }, modifier = Modifier.clickable { confirm = true })
        }
    }
    if (confirm) CurodavConfirmDialog("Sign out?", "This phone forgets the server and token. Books kept on the device stay until you remove them.", "Sign out", danger = true,
        onConfirm = { confirm = false; model.disconnect() }, onDismiss = { confirm = false })
}

@Composable
fun StatisticsScreen(state: MediaState, model: MediaViewModel) {
    var range by rememberSaveable { mutableStateOf("month") }
    LaunchedEffect(range) { model.loadStats(range) }
    Scaffold(topBar = { CurodavTopBar("Statistics", onBack = model::back) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            org.curodav.design.CurodavRecapCard("Your Plack Marginalia ${java.time.LocalDate.now().year}", { model.show(Screen.Review) })
            Choices("Period", listOf("week" to "Week", "month" to "Month", "year" to "Year", "all" to "All time"), range) { range = it }
            CurodavSectionHeader("Reading")
            val stats = state.stats?.takeIf { it.first == range }?.second
            if (stats == null) { CurodavLoading(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl)); return@Column }
            listOf(time(stats.seconds) to "time read", "${stats.days_read}" to "days with reading", "${stats.books_read}" to "books read in",
                "${stats.finished.total}" to "finished", "${stats.streak.current}" to "day streak", "${stats.streak.longest}" to "longest streak").chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) { pair.forEach { (value, label) -> CurodavStat(value, label, Modifier.weight(1f)) } }
            }
            if (stats.top_books.isNotEmpty()) CurodavSectionHeader("Most time")
            stats.top_books.forEach { b ->
                Row(Modifier.fillMaxWidth().clickable { model.show(Screen.Item(b.uid)) }.padding(vertical = CurodavSpacing.Sm)) {
                    Text(b.title, Modifier.weight(1f))
                    Text(time(b.seconds), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(state: MediaState, model: MediaViewModel) {
    val context = LocalContext.current
    val kept = remember(state.downloads, state.items) { model.downloaded() }
    Scaffold(topBar = { CurodavTopBar("Downloads", onBack = model::back) }) { pad ->
        if (kept.isEmpty()) CurodavEmpty("No books on this device. Open one, or keep it from its page.", Modifier.padding(pad).fillMaxSize())
        else LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            item { CurodavSectionHeader("${kept.size} files, ${Formatter.formatShortFileSize(context, kept.sumOf { it.third })}") }
            items(kept, key = { it.first.uid + it.second.edition + it.second.format }) { (item, file, size) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        CurodavListRow(item.title, Icons.Filled.DownloadDone, subtitle = "${file.format} · ${Formatter.formatShortFileSize(context, size)}", onClick = { model.show(Screen.Item(item.uid)) })
                    }
                    IconButton(onClick = { model.removeDownload(item, file) }) { Icon(Icons.Filled.Delete, "Remove ${item.title} from this device") }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(state: MediaState, model: MediaViewModel) {
    val settings by model.settingsStore.flow.collectAsState()
    var theme by remember { mutableStateOf(false) }
    Scaffold(topBar = { CurodavTopBar("Settings", onBack = model::back) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            CurodavProfileRow(state.connection) { state.connection?.person() }
            CurodavValueRow("Statistics", "Your reading, and Plack Marginalia") { model.show(Screen.Statistics) }
            CurodavSectionHeader("Appearance")
            CurodavValueRow("Theme", settings.theme.name) { theme = true }
            CurodavSwitchRow("Material You colours", settings.dynamicColor, { v -> model.settingsStore.update { it.copy(dynamicColor = v) } },
                "Off: the Curodav Fidelity theme. On: colours from your wallpaper (Android 12 and later)")
            CurodavSectionHeader("Reading")
            Text("Text, page and comic settings are inside the readers: tap the middle of a page.", Modifier.padding(horizontal = CurodavSpacing.Lg),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CurodavSectionHeader("Account")
            CurodavValueRow("Server", state.connection?.baseUrl.orEmpty()) {}
        }
    }
    if (theme) CurodavChoiceDialog("Theme", ThemeMode.entries.map { it to it.name }, settings.theme, { v -> model.settingsStore.update { it.copy(theme = v) } }, { theme = false })
}

@Composable
fun AboutScreen(state: MediaState, model: MediaViewModel) {
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    @Composable
    fun line(label: String, value: String, url: String? = null) =
        ListItem(headlineContent = { Text(label) }, supportingContent = { Text(value) }, modifier = if (url != null) Modifier.clickable { open(url) } else Modifier)
    Scaffold(topBar = { CurodavTopBar("About", onBack = model::back) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally) {
                BrandMark(80.dp)
                Text("Curodav Plack", Modifier.padding(top = CurodavSpacing.Lg), style = MaterialTheme.typography.headlineMedium)
                Text("Version $version", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            line("Author", "István")
            line("Source code", "github.com/istorie-petru/curodav-sdk", "https://github.com/istorie-petru/curodav-sdk")
            line("Licence", "GNU Affero General Public License v3.0", "https://www.gnu.org/licenses/agpl-3.0.html")
            line("Server", state.connection?.baseUrl.orEmpty())
            line("Built with", "Kotlin, Jetpack Compose, Material 3, Ktor, Coil (Apache 2.0)")
        }
    }
}
