package org.curodav.pineart

import org.curodav.design.curodavSwipeTabs
import org.curodav.pineart.data.Logic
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
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.foundation.layout.aspectRatio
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
import org.curodav.sdk.art
import org.curodav.sdk.pictureUrl
import org.curodav.pineart.art.ArtState
import org.curodav.pineart.art.ArtViewModel
import org.curodav.pineart.art.PictureScreen
import org.curodav.pineart.art.SaveSheet
import org.curodav.pineart.art.BoardPage
import org.curodav.pineart.art.BoardsPage
import org.curodav.pineart.art.CategoriesPage
import org.curodav.pineart.art.CleanupPage
import org.curodav.pineart.art.CropScreen
import org.curodav.pineart.art.FeedPage
import org.curodav.pineart.art.FoundPage
import org.curodav.pineart.art.KeywordsPage
import org.curodav.pineart.art.Label
import org.curodav.pineart.art.LinksPage
import org.curodav.pineart.art.PageTitle
import org.curodav.pineart.art.ProfileSheet
import org.curodav.pineart.art.RulesPage
import org.curodav.pineart.art.TrashPage
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.core.content.FileProvider
import org.curodav.design.AlertKind
import org.curodav.design.CurodavAlert
import org.curodav.design.CurodavStatusStrip
import org.curodav.design.CurodavProfileRow
import org.curodav.sdk.person

/** What a pushed screen's place on it (scrolled to, page shown) is kept under. */
internal fun screenKey(screens: List<Screen>): String = "${screens.size}:" + when (val screen = screens.last()) {
    is Screen.Pictures -> "pictures:${screen.opened}"
    else -> screen.toString()
}

enum class Tab { Feed, Boards, Links, Keywords }

sealed interface Screen {
    data class Board(val uid: String) : Screen
    /** [opened] tells one opening from the next: the same list opened at another picture starts afresh. */
    data class Pictures(val uids: List<String>, val start: Int, val opened: Long = System.nanoTime()) : Screen
    /** Everything carrying a keyword, wherever it was tapped. */
    data class Found(val keyword: String) : Screen
    data class Crop(val uid: String) : Screen
    data object Settings : Screen
    data object Review : Screen
    data object Statistics : Screen
    data object Categories : Screen
    data object Rules : Screen
    data object Cleanup : Screen
    data object Trash : Screen
    data object About : Screen
}

data class ShellState(val connection: Connection? = null, val tab: Tab = Tab.Feed, val screens: List<Screen> = emptyList(),
                      val loading: Boolean = false, val message: String? = null)

/** Connection, tabs and screens; the pictures themselves live in [ArtViewModel]. */
class ShellViewModel(app: Application) : AndroidViewModel(app) {
    private val connections = ConnectionStore(app)
    val settingsStore = SettingsStore(app)
    private val _state = MutableStateFlow(ShellState(connection = connections.load()))
    val state = _state.asStateFlow()

    /** The server is asked for the pictures before the connection is kept, so a wrong token says so at once. */
    fun connect(connection: Connection) {
        val client = CurodavClient(connection)
        viewModelScope.launch {
            _state.update { it.copy(loading = true, message = null) }
            try {
                client.art()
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
    fun back() = _state.update { if (it.screens.isNotEmpty()) it.copy(screens = it.screens.dropLast(1)) else it.copy(tab = Tab.Feed) }
    fun clearMessage() = _state.update { it.copy(message = null) }
}

private fun explain(e: Exception): String = when {
    e is ApiException && e.status == 401 -> "The server did not accept the token"
    e is ApiException && e.status == 403 -> "This token is not for Pineart: make a new code in Curodav, Settings, Connections"
    e is ApiException && e.status == 404 -> "The server has no art, or is older than the app"
    e is java.io.IOException -> "The server cannot be reached"
    else -> e.message ?: "Something went wrong"
}

@Composable
fun BrandMark(size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(colorResource(R.color.ic_launcher_background))) {
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

class MainActivity : ComponentActivity() {
    private val model: ShellViewModel by viewModels()
    private val art: ArtViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) { pair(intent); receive(intent); widget(intent) }
        setContent {
            val settings by model.settingsStore.flow.collectAsState()
            CurodavTheme(mode = settings.theme, app = org.curodav.design.CurodavApp.Pineart) { PineartTheme(settings.theme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val state by model.state.collectAsState()
                    val covers = remember(state.connection) { state.connection?.let { covers(applicationContext, CurodavClient(it)) } }
                    LaunchedEffect(state.connection) { if (state.connection == null) art.signedOut() else art.connected() }
                    CompositionLocalProvider(LocalCovers provides covers) {
                        if (state.connection == null) ConnectScreen(state, model)
                        else {
                            val pictures by art.state.collectAsState()
                            PineartApp(state, model, art, pictures)
                            if (pictures.incoming.isNotEmpty()) SaveSheet(pictures, art)
                        }
                    }
                }
            } }
        }
    }

    override fun onStart() {
        super.onStart()
        art.came()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) art.left()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pair(intent)
        receive(intent)
        widget(intent)
    }

    /** A widget's picture opens over the collection; one the app is not showing right now is not opened. */
    private fun widget(intent: Intent?) {
        val link = intent?.dataString?.takeIf { it.startsWith(PICTURE_LINK) } ?: return
        val state = art.state.value
        val uids = Logic.visible(state.art.items, state.art.keywords, state.nsfw).map { it.uid }
        val at = uids.indexOf(link.removePrefix(PICTURE_LINK))
        // The tapped picture leads the list, so each tap is a page of its own.
        if (at >= 0) { model.tab(Tab.Feed); model.show(Screen.Pictures(uids.drop(at) + uids.take(at), 0)) }
    }

    private fun pair(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "curodav" || data.host !in setOf("pair", "pair-all")) return
        org.curodav.sdk.Pairing.open(this, data.toString(), model::connect)
    }

    /** Pictures another app shares are held until the user says how to save them. */
    private fun receive(intent: Intent?) {
        intent ?: return
        if (intent.type?.startsWith("image/") != true) return
        @Suppress("DEPRECATION")
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) art.receive(uris)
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
            Text("In Curodav on the web, open Settings > Connections and press Connect all. Scan the code, open its link on this phone, or paste the address and the Pineart token here.",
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

@Composable
fun PineartApp(state: ShellState, model: ShellViewModel, art: ArtViewModel, pictures: ArtState) {
    val alerts = rememberCurodavAlerts()
    val context = LocalContext.current
    fun open(uids: List<String>, start: Int) = model.show(Screen.Pictures(uids, start))
    val keyword: (String) -> Unit = { model.show(Screen.Found(it)) }
    val add = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris -> if (uris.isNotEmpty()) art.receive(uris) }
    LaunchedEffect(pictures.message) { pictures.message?.let { art.clearMessage(); alerts.show(it) } }
    LaunchedEffect(pictures.binned) {
        val n = pictures.binned.size
        if (n > 0) alerts.show(CurodavAlert(if (n == 1) "Moved to the trash" else "$n moved to the trash", AlertKind.Undo, "Undo", art::undoBin, art::forgetBinned))
    }
    LaunchedEffect(pictures.share) {
        val file = pictures.share ?: return@LaunchedEffect
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(send, null)) }
        art.shared()
    }
    LaunchedEffect(state.message) { state.message?.let { alerts.show(it); model.clearMessage() } }
    BackHandler(enabled = state.screens.isNotEmpty() || state.tab != Tab.Feed) { model.back() }
    val saved = rememberSaveableStateHolder()
    var kept by rememberSaveable { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(state.screens) {
        val open = state.screens.indices.map { screenKey(state.screens.subList(0, it + 1)) }
        (kept - open.toSet()).forEach(saved::removeState)
        kept = open
    }
    val settings = { model.show(Screen.Settings) }
    Scaffold(
        // Without the bar under it, an alert has to stay clear of the gesture area itself.
        snackbarHost = { CurodavAlertHost(alerts, if (state.screens.isEmpty()) Modifier else Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Column(if (state.screens.isEmpty() || !pictures.offline) Modifier else Modifier.navigationBarsPadding()) {
                CurodavStatusStrip(pictures.offline, offlineText = "Offline, showing what this phone saved", onRetry = art::refresh)
                CurodavBottomBarSlot(state.screens.isEmpty()) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                        val icons = mapOf(Tab.Feed to Icons.Filled.GridView, Tab.Boards to Icons.Filled.Dashboard, Tab.Links to Icons.Filled.Link, Tab.Keywords to Icons.Filled.Sell)
                        Tab.entries.forEach { tab ->
                            // Tapping the feed again shuffles it.
                            NavigationBarItem(state.tab == tab, { if (tab == Tab.Feed && state.tab == tab) art.reshuffle() else { model.tab(tab); art.refreshIfOld() } },
                                { Icon(icons.getValue(tab), null) }, label = { Text(tab.name) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer))
                        }
                    }
                }
            }
        },
    ) { pad ->
        CurodavScreens(state.tab to state.screens, { it.second.size }, { (tab, screens) -> if (screens.isEmpty()) tab else screenKey(screens) },
            Modifier.padding(pad).fillMaxSize().curodavSwipeTabs(state.tab.ordinal, Tab.entries.size, state.screens.isEmpty()) { model.tab(Tab.entries[it]); art.refreshIfOld() },
            order = { it.first.ordinal }) { (tab, screens) ->
            val screen = screens.lastOrNull()
            saved.SaveableStateProvider(if (screen == null) tab.name else screenKey(screens)) {
                when (screen) {
                    null -> when (tab) {
                        Tab.Feed -> FeedPage(pictures, art, { add.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, settings, ::open)
                        Tab.Boards -> BoardsPage(pictures, art, settings) { model.show(Screen.Board(it)) }
                        Tab.Links -> LinksPage(pictures, art)
                        Tab.Keywords -> KeywordsPage(pictures, art, keyword)
                    }
                    is Screen.Board -> BoardPage(screen.uid, pictures, art, model::back, ::open)
                    is Screen.Pictures -> PictureScreen(screen.uids, screen.start, art, pictures, model::back, ::open, keyword) { model.show(Screen.Crop(it)) }
                    is Screen.Found -> FoundPage(screen.keyword, pictures, art, model::back, ::open)
                    is Screen.Crop -> CropScreen(screen.uid, pictures, art, model::back)
                    Screen.Settings -> SettingsScreen(state, model, pictures, art)
                    Screen.Review -> PineartReview(pictures.art, model::back)
                    Screen.Statistics -> org.curodav.design.CurodavStatisticsPage("Pineart Gallery Night ${java.time.LocalDate.now().year}", model::back) { model.show(Screen.Review) }
                    Screen.Categories -> CategoriesPage(pictures, art, model::back)
                    Screen.Rules -> RulesPage(pictures, art, model::back)
                    Screen.Cleanup -> CleanupPage(pictures, art, model::back, ::open)
                    Screen.Trash -> TrashPage(pictures, art, model::back)
                    Screen.About -> AboutScreen(state, model)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(state: ShellState, model: ShellViewModel, pictures: ArtState, art: ArtViewModel) {
    val settings by model.settingsStore.flow.collectAsState()
    var theme by remember { mutableStateOf(false) }
    var profile by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Settings", model::back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = CurodavSpacing.Xl * 2)) {
            CurodavProfileRow(state.connection) { state.connection?.person() }
            Label("Collection")
            val unlock = org.curodav.design.rememberCurodavUnlock("Curodav Pineart", "NSFW mode is locked")
            CurodavSwitchRow("NSFW mode", pictures.nsfw, { on -> if (on && pictures.locked) unlock { art.nsfw(true) } else art.nsfw(on) }, "On shows only NSFW; off hides it")
            CurodavSwitchRow("Lock NSFW mode", pictures.locked, { on -> if (on) art.lock(true) else unlock { art.lock(false) } },
                "Turning it on asks for the phone's screen lock, and it switches off after a minute away")
            CurodavValueRow("Statistics", "Gallery Night, your year in pictures") { model.show(Screen.Statistics) }
            CurodavValueRow("Profile", pictures.art.profile["display_name"].orEmpty().ifBlank { "Name and text; crop a picture for the avatar and banner" }) { profile = true }
            CurodavValueRow("Appearance", settings.theme.name) { theme = true }
            val context = LocalContext.current
            val widgets = remember { android.appwidget.AppWidgetManager.getInstance(context) }
            if (widgets.isRequestPinAppWidgetSupported) {
                Label("Home screen")
                fun pin(receiver: Class<*>) { widgets.requestPinAppWidget(android.content.ComponentName(context, receiver), null, null) }
                CurodavValueRow("Add a picture widget", "A different picture every half hour; hold it to choose a board") { pin(PictureWidgetReceiver::class.java) }
                CurodavValueRow("Add a newest pictures widget", "Your latest pictures side by side") { pin(MosaicWidgetReceiver::class.java) }
            }
            CurodavValueRow("Categories", pictures.art.categories.joinToString(", ") { it.name }.ifBlank { "None" }) { model.show(Screen.Categories) }
            CurodavValueRow("Graph rules", if (pictures.art.rules.size == 1) "1 rule" else "${pictures.art.rules.size} rules") { model.show(Screen.Rules) }
            CurodavValueRow("Cleanup", "Unused keywords and look-alike pictures") { model.show(Screen.Cleanup) }
            Label("Data")
            CurodavValueRow("Trash", if (pictures.art.trash.size == 1) "1 picture" else "${pictures.art.trash.size} pictures") { model.show(Screen.Trash) }
            CurodavValueRow("Pineart sync", if (pictures.art.synced.isEmpty()) "Set it up in Curodav on the web, Settings, Library" else "Last read ${pictures.art.synced.take(16).replace('T', ' ')} UTC") { art.refresh() }
            CurodavValueRow("Server", state.connection?.baseUrl.orEmpty()) {}
            CurodavValueRow("About", "Version and licence") { model.show(Screen.About) }
            CurodavValueRow("Sign out", "Forget the server on this phone") { leaving = true }
        }
    }
    if (theme) CurodavChoiceDialog("Appearance", ThemeMode.entries.map { it to it.name }, settings.theme, { v -> model.settingsStore.update { it.copy(theme = v) } }, { theme = false })
    if (profile) ProfileSheet(pictures, art) { profile = false }
    if (leaving) CurodavConfirmDialog("Sign out?", "This phone forgets the server and the token.", "Sign out", danger = true,
        onConfirm = { leaving = false; model.disconnect() }, onDismiss = { leaving = false })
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
                Text("Curodav Pineart", Modifier.padding(top = CurodavSpacing.Lg), style = MaterialTheme.typography.headlineMedium)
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
