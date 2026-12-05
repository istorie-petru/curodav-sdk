package org.curodav.sound

import org.curodav.design.curodavSwipeTabs
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.curodav.design.AskForNotifications
import org.curodav.design.CurodavAlertHost
import org.curodav.design.CurodavBottomBarSlot
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavChoices
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavScanButton
import org.curodav.design.CurodavScreens
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavStat
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTabTopBar
import org.curodav.design.CurodavTheme
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow
import org.curodav.design.ThemeMode
import org.curodav.design.rememberCurodavAlerts
import org.curodav.sdk.ApiException
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.pairingConnection
import org.curodav.sdk.tracks
import org.curodav.sound.music.MiniPlayer
import org.curodav.sound.music.Music
import org.curodav.sound.music.AlbumsPage
import org.curodav.sound.music.ArtistPage
import org.curodav.sound.music.ArtistsPage
import org.curodav.sound.music.EqualiserPage
import org.curodav.sound.music.FolderPage
import org.curodav.sound.music.GenresPage
import org.curodav.sound.music.GroupPage
import org.curodav.sound.music.HomePage
import org.curodav.sound.music.LibraryPage
import org.curodav.sound.music.LocalOpen
import org.curodav.sound.music.PlaylistsPage
import org.curodav.sound.music.SearchPage
import org.curodav.sound.music.SongsPage
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material.icons.filled.Equalizer
import org.curodav.design.CurodavMotion
import org.curodav.sound.music.MusicState
import org.curodav.sound.music.MusicViewModel
import org.curodav.sound.music.PlayerScreen
import org.curodav.sound.music.PlaylistScreen
import org.curodav.design.CurodavProfileRow
import org.curodav.sdk.person

enum class Tab { Home, Search, Playlists, Library }

sealed interface Screen {
    /** An album, genre or automatic collection. */
    data class Songs(val key: String) : Screen
    data class Artist(val name: String) : Screen
    data class Playlist(val uid: String) : Screen
    /** A page of the library: artists, albums, recent, songs, favourites, kept, genres, playlists. */
    data class Section(val name: String) : Screen
    data class Folder(val path: String) : Screen
    data object Equaliser : Screen
    data object Statistics : Screen
    data object Settings : Screen
    data object About : Screen
}

/** The screen a key leads to. */
fun screenFor(key: String): Screen = when (key.substringBefore(':')) {
    "playlist" -> Screen.Playlist(key.substringAfter(':'))
    "artist" -> Screen.Artist(key.substringAfter(':'))
    "dir" -> Screen.Folder(key.substringAfter(':'))
    "list" -> Screen.Section(key.substringAfter(':'))
    else -> Screen.Songs(key)
}

data class ShellState(val connection: Connection? = null, val tab: Tab = Tab.Home, val screens: List<Screen> = emptyList(),
                      val loading: Boolean = false, val message: String? = null)

/** Connection, tabs and screens; the music itself lives in [MusicViewModel]. */
class ShellViewModel(app: Application) : AndroidViewModel(app) {
    private val connections = ConnectionStore(app)
    val settingsStore = SettingsStore(app)
    private val _state = MutableStateFlow(ShellState(connection = connections.load()))
    val state = _state.asStateFlow()

    /** The server is asked for the song list before the connection is kept, so a wrong token says so at once. */
    fun connect(connection: Connection) {
        val client = CurodavClient(connection)
        viewModelScope.launch {
            _state.update { it.copy(loading = true, message = null) }
            try {
                client.tracks()
                connections.save(connection)
                _state.update { it.copy(connection = connection, loading = false) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(loading = false, message = explain(e)) }
            } finally { client.close() }
        }
    }

    fun disconnect() { connections.clear(); _state.value = ShellState() }
    fun tab(tab: Tab) = _state.update { it.copy(tab = tab, screens = emptyList()) }
    fun show(screen: Screen) = _state.update { it.copy(screens = it.screens + screen) }
    fun back() = _state.update { if (it.screens.isNotEmpty()) it.copy(screens = it.screens.dropLast(1)) else it.copy(tab = Tab.Home) }
    fun clearMessage() = _state.update { it.copy(message = null) }
}

private fun explain(e: Exception): String = when {
    e is ApiException && e.status == 401 -> "The server did not accept the token"
    e is ApiException && e.status == 403 -> "The token needs the media switches: make a new code in Settings, Connections"
    e is ApiException && e.status == 404 -> "The server has no music, or is older than the app"
    e is java.io.IOException -> "The server cannot be reached"
    else -> e.message ?: "Something went wrong"
}

/** The bottom sheet and choice chips the music screens use, from the shared design. */
@Composable
fun ReaderSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = CurodavSheet(title, onDismiss, content = content)

@Composable
fun <T> Choices(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) = CurodavChoices(label, options, selected, onSelect)

@Composable
fun BrandMark(size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(colorResource(R.color.ic_launcher_background))) {
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@UnstableApi
class MainActivity : ComponentActivity() {
    private val model: ShellViewModel by viewModels()
    private val music: MusicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) pair(intent)
        setContent {
            val settings by model.settingsStore.flow.collectAsState()
            CurodavTheme(dynamicColor = settings.dynamicColor, mode = settings.theme, app = org.curodav.design.CurodavApp.Sound) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val state by model.state.collectAsState()
                    val covers = remember(state.connection) { state.connection?.let { covers(applicationContext, CurodavClient(it)) } }
                    LaunchedEffect(state.connection) { if (state.connection == null) music.signedOut() else music.connected() }
                    CompositionLocalProvider(LocalCovers provides covers) {
                        if (state.connection == null) ConnectScreen(state, model) else SoundApp(state, model, music)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        music.refreshIfOld()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pair(intent)
    }

    private fun pair(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "curodav" || data.host !in setOf("pair", "pair-all")) return
        org.curodav.sdk.Pairing.open(this, data.toString(), model::connect)
    }
}

@Composable
fun ConnectScreen(state: ShellState, model: ShellViewModel) {
    var url by rememberSaveable { mutableStateOf(if (BuildConfig.DEBUG) "http://10.0.2.2:8464" else "https://") }
    var token by rememberSaveable { mutableStateOf("") }
    Scaffold { pad ->
        Column(Modifier.padding(pad).padding(CurodavSpacing.Xl).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            BrandMark(CurodavSpacing.Xl * 3)
            Text("Connect to Curodav", style = MaterialTheme.typography.headlineMedium)
            Text("In Curodav on the web, open Settings > Connections and press Connect all. Scan the code, open its link on this phone, or paste the address and the token here.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val pairContext = androidx.compose.ui.platform.LocalContext.current
            CurodavScanButton("That code does not connect Curodav", !state.loading) { text -> org.curodav.sdk.Pairing.read(pairContext, text)?.also { model.connect(it) } != null }
            OutlinedTextField(url, { url = it }, label = { Text("Server address") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(token, { token = it.trim() }, label = { Text("Access token") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            CurodavButton("Connect", { model.connect(Connection(url.trim(), token)) }, enabled = token.isNotEmpty() && url.isNotBlank() && !state.loading)
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@UnstableApi
@Composable
fun SoundApp(state: ShellState, model: ShellViewModel, music: MusicViewModel) {
    AskForNotifications()
    val alerts = rememberCurodavAlerts()
    val songs by music.state.collectAsState()
    val playing by music.player.playing.collectAsState()
    var player by rememberSaveable { mutableStateOf(false) }
    var review by rememberSaveable { mutableStateOf(false) }
    val current = playing.path
    val open: (String) -> Unit = { model.show(screenFor(it)) }
    // While the full player is up it shows the messages itself.
    LaunchedEffect(songs.message, player) { if (!player) songs.message?.let { music.clearMessage(); alerts.show(it) } }
    LaunchedEffect(songs.removed) {
        val gone = songs.removed ?: return@LaunchedEffect
        alerts.show(org.curodav.design.CurodavAlert("“${gone.name}” deleted", org.curodav.design.AlertKind.Undo, "Undo", music::undoDelete, music::forgetRemoved))
    }
    LaunchedEffect(state.message) { state.message?.let { alerts.show(it); model.clearMessage() } }
    BackHandler(enabled = state.screens.isNotEmpty() || state.tab != Tab.Home) { model.back() }
    val saved = rememberSaveableStateHolder()
    CompositionLocalProvider(LocalOpen provides open) {
        Box {
            Scaffold(
                snackbarHost = { CurodavAlertHost(alerts) },
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    // The mini player and the tabs stay through every page, so the music is always one tap away.
                    Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                        val track = remember(songs.tracks, current) { songs.tracks.firstOrNull { it.path == current } }
                        MiniPlayer(playing, track, music) { player = true }
                        val kept = remember(songs.files, songs.tracks, songs.offline) { if (songs.offline) songs.tracks.count { music.store.file(it).exists() } else 0 }
                        org.curodav.design.CurodavStatusStrip(songs.offline, onRetry = music::refresh,
                            offlineText = if (kept == 0) "Offline, no songs on this phone" else "Offline, $kept ${if (kept == 1) "song" else "songs"} on this phone",
                            offlineAction = if (kept == 0) null else "Play them" to { music.player.play(songs.tracks.filter { music.store.file(it).exists() }.map { it.path }, shuffle = true) })
                        NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                            val icons = mapOf(Tab.Home to (Icons.Filled.Home to Icons.Outlined.Home), Tab.Search to (Icons.Filled.Search to Icons.Filled.Search),
                                Tab.Playlists to (Icons.AutoMirrored.Filled.QueueMusic to Icons.AutoMirrored.Filled.QueueMusic),
                                Tab.Library to (Icons.Filled.LibraryMusic to Icons.Outlined.LibraryMusic))
                            Tab.entries.forEach { tab ->
                                NavigationBarItem(state.tab == tab, { model.tab(tab) }, { Icon(icons.getValue(tab).let { if (state.tab == tab) it.first else it.second }, null) }, label = { Text(tab.name) })
                            }
                        }
                    }
                },
            ) { pad ->
                CurodavScreens(state.tab to state.screens, { it.second.size }, { (tab, screens) -> if (screens.isEmpty()) tab else "${screens.size}:${screens.last()}" },
                    Modifier.padding(pad).fillMaxSize().curodavSwipeTabs(state.tab.ordinal, Tab.entries.size, state.screens.isEmpty()) { model.tab(Tab.entries[it]) },
                    order = { it.first.ordinal }) { (tab, screens) ->
                    val screen = screens.lastOrNull()
                    val all: (String) -> Unit = { name -> model.show(if (name == "folders") Screen.Folder("") else Screen.Section(name)) }
                    saved.SaveableStateProvider(if (screen == null) tab.name else "${screens.size}:$screen".take(120)) {
                        when (screen) {
                            null -> when (tab) {
                                Tab.Home -> HomePage(songs, music, { model.tab(Tab.Search) }, { model.show(Screen.Settings) }, all)
                                Tab.Search -> SearchPage(songs, music, current)
                                Tab.Playlists -> PlaylistsPage(songs, music)
                                Tab.Library -> LibraryPage(songs, music, all)
                            }
                            is Screen.Songs -> GroupPage(screen.key, songs, music, current, model::back)
                            is Screen.Artist -> ArtistPage(screen.name, songs, music, current, model::back)
                            is Screen.Playlist -> PlaylistScreen(screen.uid, songs, music, current, model::back)
                            is Screen.Folder -> FolderPage(screen.path, songs, music, current, model::back)
                            is Screen.Section -> when (screen.name) {
                                "artists" -> ArtistsPage(songs, model::back)
                                "albums" -> AlbumsPage(songs, model::back)
                                "recent" -> AlbumsPage(songs, model::back, newest = true)
                                "genres" -> GenresPage(songs, model::back)
                                "playlists" -> PlaylistsPage(songs, music, model::back)
                                else -> SongsPage(screen.name, songs, music, current, model::back)
                            }
                            Screen.Equaliser -> EqualiserPage(songs, music, model::back)
                            Screen.Statistics -> StatisticsScreen(songs, music, model) { review = true }
                            Screen.Settings -> SettingsScreen(state, model, songs, music)
                            Screen.About -> AboutScreen(state, model)
                        }
                    }
                }
            }
            AnimatedVisibility(player && current != null, enter = slideInVertically(CurodavMotion.offset) { it }, exit = slideOutVertically(CurodavMotion.offset) { it }) {
                PlayerScreen(playing, songs, music) { player = false }
            }
            if (review) org.curodav.sound.music.SoundReview(songs, music) { review = false }
        }
    }
}

private fun time(seconds: Int) = when {
    seconds == 0 -> "0 min"
    seconds < 60 -> "under a minute"
    seconds < 3600 -> "${seconds / 60} min"
    else -> "${seconds / 3600} h ${seconds % 3600 / 60} min"
}

@UnstableApi
@Composable
fun StatisticsScreen(songs: MusicState, music: MusicViewModel, model: ShellViewModel, review: () -> Unit) {
    var range by rememberSaveable { mutableStateOf("month") }
    LaunchedEffect(range) { music.loadStats(range) }
    Scaffold(topBar = { CurodavTopBar("Statistics", onBack = model::back) }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            org.curodav.design.CurodavRecapCard("Your Sound Replay ${java.time.LocalDate.now().year}", review)
            Choices("Period", listOf("week" to "Week", "month" to "Month", "year" to "Year", "all" to "All time"), range) { range = it }
            val listened = songs.stats?.takeIf { it.first == range }?.second ?: return@Column
            Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                CurodavStat(time(listened.seconds), "listened", Modifier.weight(1f)); CurodavStat("${listened.plays}", "songs played", Modifier.weight(1f))
            }
            listOf("Top songs" to listened.songs.map { it.title.ifBlank { it.path } to it.plays }, "Top artists" to listened.artists.map { it.artist to it.plays },
                "Top albums" to listened.albums.map { it.album to it.plays }).forEach { (title, rows) ->
                if (rows.isNotEmpty()) CurodavSectionHeader(title)
                rows.forEach { (name, plays) -> Row(Modifier.fillMaxWidth().padding(vertical = CurodavSpacing.Xs)) { Text(name, Modifier.weight(1f)); Text("$plays", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            }
        }
    }
}

@UnstableApi
@Composable
fun SettingsScreen(state: ShellState, model: ShellViewModel, songs: MusicState, music: MusicViewModel) {
    val settings by model.settingsStore.flow.collectAsState()
    var theme by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    Scaffold(topBar = { CurodavTopBar("Settings", onBack = model::back) }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = CurodavSpacing.Xl * 2)) {
            CurodavProfileRow(state.connection) { state.connection?.person() }
            ListItem(headlineContent = { Text("Statistics") }, leadingContent = { Icon(Icons.Filled.BarChart, null) }, modifier = Modifier.clickable { model.show(Screen.Statistics) })
            ListItem(headlineContent = { Text("Equaliser") }, leadingContent = { Icon(Icons.Filled.Equalizer, null) }, modifier = Modifier.clickable { model.show(Screen.Equaliser) })
            CurodavSectionHeader("Appearance")
            CurodavValueRow("Theme", settings.theme.name) { theme = true }
            CurodavSwitchRow("Material You colours", settings.dynamicColor, { v -> model.settingsStore.update { it.copy(dynamicColor = v) } },
                "Off: the Curodav Fidelity theme. On: colours from your wallpaper (Android 12 and later)")
            CurodavSectionHeader("Playing")
            CurodavSwitchRow("Even loudness (ReplayGain)", songs.settings.replayGain, music::replayGain, "Turns loud tracks down, when the files carry the value")
            LaunchedEffect(Unit) { music.readLyricsOnline() }
            CurodavSwitchRow("Look for lyrics online", songs.online ?: (songs.lyrics?.second?.online == true), { music.lyricsOnline(it) },
                "The server asks LRCLIB, sending a song's artist, title, album and length.")
            CurodavSwitchRow("Keep playlist songs on this phone", songs.settings.keepPlaylists, music::keepPlaylists,
                "Songs of your playlists download by themselves on Wi-Fi. Turning this off removes nothing.")
            CurodavValueRow("Music on this device", Formatter.formatShortFileSize(LocalContext.current, music.store.downloadedBytes())) {}
            CurodavSectionHeader("Account")
            CurodavValueRow("Server", state.connection?.baseUrl.orEmpty()) {}
            CurodavValueRow("Refresh the music list", "${songs.tracks.size} songs") { music.refresh() }
            ListItem(headlineContent = { Text("About") }, leadingContent = { Icon(Icons.Filled.Info, null) }, modifier = Modifier.clickable { model.show(Screen.About) })
            ListItem(headlineContent = { Text("Sign out") }, leadingContent = { Icon(Icons.AutoMirrored.Filled.Logout, null) }, modifier = Modifier.clickable { leaving = true })
        }
    }
    if (leaving) CurodavConfirmDialog("Sign out?", "This phone forgets the server, the token and the songs kept on it.", "Sign out", danger = true,
        onConfirm = { leaving = false; model.disconnect() }, onDismiss = { leaving = false })
    if (theme) CurodavChoiceDialog("Theme", ThemeMode.entries.map { it to it.name }, settings.theme, { v -> model.settingsStore.update { it.copy(theme = v) } }, { theme = false })
}

@Composable
fun AboutScreen(state: ShellState, model: ShellViewModel) {
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    @Composable
    fun line(label: String, value: String, url: String? = null) =
        ListItem(headlineContent = { Text(label) }, supportingContent = { Text(value) }, modifier = if (url != null) Modifier.clickable { open(url) } else Modifier)
    Scaffold(topBar = { CurodavTopBar("About", onBack = model::back) }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally) {
                BrandMark(80.dp)
                Text("Curodav Sound", Modifier.padding(top = CurodavSpacing.Lg), style = MaterialTheme.typography.headlineMedium)
                Text("Version $version", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            line("Author", "István")
            line("Source code", "github.com/istorie-petru/curodav-sdk", "https://github.com/istorie-petru/curodav-sdk")
            line("Licence", "GNU Affero General Public License v3.0", "https://www.gnu.org/licenses/agpl-3.0.html")
            line("Server", state.connection?.baseUrl.orEmpty())
            line("Built with", "Kotlin, Jetpack Compose, Material 3, Media3, Ktor, Coil (Apache 2.0)")
        }
    }
}
