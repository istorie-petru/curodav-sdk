package org.curodav.captures

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.curodav.captures.cloud.CloudViewModel
import org.curodav.captures.cloud.Source
import org.curodav.captures.data.BackupStore
import org.curodav.captures.data.Local
import org.curodav.captures.data.Logic
import org.curodav.captures.phone.PhoneViewModel
import org.curodav.design.AlertKind
import org.curodav.design.CurodavAboutScreen
import org.curodav.design.CurodavAlert
import org.curodav.design.CurodavAlertHost
import org.curodav.design.CurodavApp
import org.curodav.design.CurodavAppIdentity
import org.curodav.design.CurodavBottomBarSlot
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavConnectScreen
import org.curodav.design.CurodavProfileRow
import org.curodav.design.CurodavScreens
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSettingsScreen
import org.curodav.design.CurodavSettingsPage
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Widgets
import org.curodav.design.CurodavSignOut
import org.curodav.design.CurodavStatisticsPage
import org.curodav.design.CurodavStatusStrip
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTheme
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow
import org.curodav.design.curodavSwipeTabs
import org.curodav.design.rememberCurodavAlerts
import org.curodav.sdk.ApiException
import org.curodav.sdk.Capture
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.Pairing
import org.curodav.sdk.captureTimeline
import org.curodav.sdk.downloadCapture
import org.curodav.sdk.person
import java.io.File

enum class Tab(val label: String) { Photos("Photos"), Phone("On this phone"), Albums("Albums"), Library("Library") }

sealed interface Screen {
    /** [opened] tells one opening from the next, so the same list opened at another picture starts afresh. */
    data class Viewer(val source: Source, val start: Int, val opened: Long = System.nanoTime()) : Screen
    data class PhoneViewer(val start: Int, val opened: Long = System.nanoTime()) : Screen
    data class Album(val uid: String) : Screen
    data class Folder(val path: String) : Screen
    data class Filtered(val title: String, val filters: Map<String, String>) : Screen
    data object Places : Screen
    data object Similar : Screen
    data object Archive : Screen
    data object Bin : Screen
    data object BackupSettings : Screen
    data object Settings : Screen
    data object About : Screen
    data object Statistics : Screen
    data object Review : Screen
}

data class ShellState(val connection: Connection? = null, val tab: Tab = Tab.Photos, val screens: List<Screen> = emptyList(), val loading: Boolean = false,
                      val message: String? = null)

/** The connection, the tabs and the screens pushed over them. */
class ShellViewModel(app: Application) : AndroidViewModel(app) {
    private val connections = ConnectionStore(app)
    val settings = SettingsStore(app)
    private val _state = MutableStateFlow(ShellState(connection = connections.load()))
    val state = _state.asStateFlow()

    /** The server is asked for a page of the timeline before the connection is kept, so a wrong token says so at once. */
    fun connect(connection: Connection) {
        val client = CurodavClient(connection)
        viewModelScope.launch {
            _state.update { it.copy(loading = true, message = null) }
            try {
                client.captureTimeline(limit = 1)
                connections.save(connection)
                _state.update { it.copy(connection = connection, loading = false) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.update { it.copy(loading = false, message = explain(e)) }
            } finally { client.close() }
        }
    }

    fun disconnect() {
        settings.update { it.copy(backup = false) }
        Backup.schedule(getApplication(), settings.value)
        BackupStore.of(getApplication()).clear()
        connections.clear(); _state.value = ShellState()
    }

    fun tab(tab: Tab) = _state.update { it.copy(tab = tab, screens = emptyList()) }
    fun show(screen: Screen) = _state.update { it.copy(screens = it.screens + screen) }
    fun back() = _state.update { if (it.screens.isNotEmpty()) it.copy(screens = it.screens.dropLast(1)) else it.copy(tab = Tab.Photos) }
    fun clearMessage() = _state.update { it.copy(message = null) }
    fun say(text: String) = _state.update { it.copy(message = text) }

    /** Picked in Photos or shared to Captures: made readable for later, then sent by the upload worker. */
    fun upload(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (_state.value.connection == null) { say("Connect to your server first, then share again"); return }
        val app = getApplication<Application>()
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) { Backup.keep(app, uris) }
            Backup.upload(app, items)
            say(when {
                items.isEmpty() -> "These could not be read"
                items.size == 1 -> "Uploading 1 item…"
                else -> "Uploading ${items.size} items…"
            })
        }
    }
}

private fun explain(e: Exception): String = when {
    e is ApiException && e.status == 401 -> "The server did not accept the token"
    e is ApiException && e.status == 403 -> "This token is not for Captures: make a new code in Curodav, Settings, Connections"
    e is ApiException && e.status == 404 -> "The server has no Captures: switch the module on in Settings, Modules, or update the server"
    e is java.io.IOException -> "The server cannot be reached"
    else -> e.message ?: "Something went wrong"
}

@Composable
fun capturesApp() = CurodavAppIdentity("Captures", colorResource(R.color.ic_launcher_background), painterResource(R.drawable.ic_launcher_foreground),
    "Kotlin, Jetpack Compose, Material 3, Ktor, Coil, Media3 (Apache 2.0)")

class MainActivity : ComponentActivity() {
    private val model: ShellViewModel by viewModels()
    private val cloud: CloudViewModel by viewModels()
    private val phone: PhoneViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Backup.channels(this)
        if (savedInstanceState == null) { pair(intent); opened(intent); shared(intent) }
        org.curodav.design.CurodavAvatar.actions = org.curodav.design.CurodavAvatarActions({ model.show(Screen.Settings) }, { model.show(Screen.Statistics) }, { capturesSignOut(model) })
        setContent {
            val settings by model.settings.flow.collectAsState()
            CurodavTheme(mode = settings.theme, app = CurodavApp.Captures) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val state by model.state.collectAsState()
                    val loader = remember(state.connection) { state.connection?.let { pictureLoader(applicationContext, CurodavClient(it)) } }
                    LaunchedEffect(state.connection) { state.connection?.let { cloud.connected(it); Backup.schedule(applicationContext, model.settings.value) } ?: cloud.signedOut() }
                    CompositionLocalProvider(LocalPictures provides loader) {
                        if (state.connection == null) ConnectScreen(state, model) else CapturesApp(state, settings, model, cloud, phone)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        phone.reload()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pair(intent)
        opened(intent)
        shared(intent)
    }

    /** Share to Captures: pictures and videos sent from another app go to the server, and Photos shows them when they are in. */
    private fun shared(intent: Intent?) {
        val uris = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.parcelable(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.parcelables(Intent.EXTRA_STREAM)
            else -> return
        }
        model.tab(Tab.Photos)
        model.upload(uris)
    }

    /** The backup notification opens the phone tab; an On this day or Newest widget opens that day's pictures. */
    private fun opened(intent: Intent?) {
        if (intent?.action == OPEN_PHONE) model.tab(Tab.Phone)
        val day = intent?.dataString?.takeIf { it.startsWith(DAY_LINK) }?.removePrefix(DAY_LINK) ?: return
        model.tab(Tab.Photos)
        model.show(Screen.Filtered(Logic.dayLabel(day), mapOf("from" to day, "to" to day)))
    }

    private fun pair(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "curodav" || data.host !in setOf("pair", "pair-all")) return
        Pairing.open(this, data.toString(), model::connect)
    }

    companion object { const val OPEN_PHONE = "org.curodav.captures.OPEN_PHONE" }
}

@Suppress("DEPRECATION")
private fun Intent.parcelable(key: String): Uri? =
    if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(key, Uri::class.java) else getParcelableExtra(key) as? Uri

@Suppress("DEPRECATION")
private fun Intent.parcelables(key: String): List<Uri> =
    (if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(key, Uri::class.java) else getParcelableArrayListExtra<Uri>(key)).orEmpty().filterNotNull()

@Composable
fun ConnectScreen(state: ShellState, model: ShellViewModel) {
    val context = LocalContext.current
    CurodavConnectScreen(capturesApp(), state.loading, state.message, if (BuildConfig.DEBUG) "http://10.0.2.2:8464" else "https://",
        { text -> Pairing.read(context, text)?.also { model.connect(it) } != null }, { url, token -> model.connect(Connection(url, token)) },
        before = "switch Captures on in Settings, Modules")
}

@Composable
fun CapturesApp(state: ShellState, settings: AppSettings, model: ShellViewModel, cloud: CloudViewModel, phone: PhoneViewModel) {
    val alerts = rememberCurodavAlerts()
    val context = LocalContext.current
    val pictures by cloud.state.collectAsState()
    val phoneState by phone.state.collectAsState()
    val memory by phone.backup.flow.collectAsState()
    val loader = LocalPictures.current
    LaunchedEffect(loader, memory.replaced) { loader?.versions = memory.replaced }
    var picking by remember { mutableStateOf<List<String>?>(null) }
    var oldDelete by remember { mutableStateOf<org.curodav.captures.data.LocalMedia?>(null) }
    val columns = settings.columns
    val onColumns: (Int) -> Unit = { n -> model.settings.update { it.copy(columns = n) } }
    val open: (Source, Int) -> Unit = { source, index -> model.show(Screen.Viewer(source, index)) }
    val addToAlbum: (List<String>) -> Unit = { picking = it }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun fetch(item: Capture, then: (File) -> Unit) = scope.launch {
        val client = state.connection?.let { CurodavClient(it) } ?: return@launch
        try {
            val file = File(context.cacheDir, "share/${item.name.ifBlank { item.uid }}").apply { parentFile?.mkdirs() }
            withContext(Dispatchers.IO) { client.downloadCapture(item.uid, file) }
            then(file)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            alerts.show("Could not fetch the original")
        } finally { client.close() }
    }
    val share: (Capture) -> Unit = { item ->
        alerts.show("Fetching the original…")
        fetch(item) { file ->
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            val send = Intent(Intent.ACTION_SEND).setType(item.mime.ifBlank { "image/*" }).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { context.startActivity(Intent.createChooser(send, null)) }
        }
    }
    val save: (Capture) -> Unit = { item ->
        fetch(item) { file -> alerts.show(if (saveToPhone(context, file, item)) "Saved in Pictures/Curodav" else "This phone's Android is too old to save here") }
    }
    LaunchedEffect(pictures.message) { pictures.message?.let { cloud.clearMessage(); alerts.show(it) } }
    LaunchedEffect(pictures.binned) {
        val n = pictures.binned.size
        if (n > 0) alerts.show(CurodavAlert(if (n == 1) "Moved to the bin" else "$n moved to the bin", AlertKind.Undo, "Undo", cloud::undoBin, cloud::forgetBinned))
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris -> model.upload(uris) }
    val uploaded by phone.backup.uploaded.collectAsState()
    LaunchedEffect(uploaded) {
        val done = uploaded ?: return@LaunchedEffect
        phone.backup.uploaded.value = null
        if (done.sent > 0) cloud.refresh()
        alerts.show(when {
            done.error.isNotEmpty() -> done.error
            done.sent == done.asked -> if (done.sent == 1) "Uploaded 1 item" else "Uploaded ${done.sent} items"
            else -> "Uploaded ${done.sent} of ${done.asked}; the rest could not be read"
        })
    }
    LaunchedEffect(pictures.dated) {
        pictures.dated?.let { d -> alerts.show(CurodavAlert(d.text, AlertKind.Undo, "Undo", cloud::undoDates, cloud::forgetDated)) }
    }
    var redating by remember { mutableStateOf<List<String>?>(null) }
    // Several of the server's originals at once: fetched to the cache, then one share, or saved one by one to Pictures/Curodav.
    fun fetchAll(items: List<Capture>, then: (List<Pair<Capture, File>>) -> Unit) = scope.launch {
        val client = state.connection?.let { CurodavClient(it) } ?: return@launch
        alerts.show(if (items.size == 1) "Fetching the original…" else "Fetching ${items.size} originals…")
        try {
            val files = withContext(Dispatchers.IO) {
                items.mapNotNull { item ->
                    val file = File(context.cacheDir, "share/${item.uid}/${item.name.ifBlank { item.uid }}").apply { parentFile?.mkdirs() }
                    runCatching { client.downloadCapture(item.uid, file); item to file }.getOrNull()
                }
            }
            if (files.size < items.size) alerts.show("${items.size - files.size} could not be fetched")
            if (files.isNotEmpty()) then(files)
        } finally { client.close() }
    }
    val actions = remember(state.connection) {
        CloudActions(shareMany = { items ->
            fetchAll(items) { files ->
                val uris = ArrayList(files.map { (_, f) -> FileProvider.getUriForFile(context, context.packageName + ".files", f) })
                val send = Intent(Intent.ACTION_SEND_MULTIPLE).setType(if (files.all { it.first.video }) "video/*" else if (files.none { it.first.video }) "image/*" else "*/*")
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { context.startActivity(Intent.createChooser(send, null)) }
            }
        }, saveMany = { items ->
            fetchAll(items) { files ->
                val saved = files.count { (item, f) -> saveToPhone(context, f, item) }
                alerts.show(if (saved == 0) "This phone's Android is too old to save here" else if (saved == 1) "Saved in Pictures/Curodav" else "$saved saved in Pictures/Curodav")
            }
        }, redate = { redating = it })
    }
    LaunchedEffect(state.message) { state.message?.let { alerts.show(it); model.clearMessage() } }
    BackHandler(enabled = state.screens.isNotEmpty() || state.tab != Tab.Photos) { model.back() }
    val saved = rememberSaveableStateHolder()
    val viewer = state.screens.lastOrNull().let { it is Screen.Viewer || it is Screen.PhoneViewer }
    // Wide screens: a rail instead of the bottom bar; the grid keeps the full width.
    val wide = org.curodav.design.curodavWide()
    CompositionLocalProvider(LocalCloudActions provides actions) {
    Scaffold(
        snackbarHost = { CurodavAlertHost(alerts, if (state.screens.isEmpty()) Modifier else Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (!viewer) Column {
                CurodavStatusStrip(pictures.offline, offlineText = "Offline, showing what this phone saved", onRetry = cloud::refresh)
                CurodavBottomBarSlot(state.screens.isEmpty() && !wide) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                        val icons = mapOf(Tab.Photos to Icons.Filled.PhotoLibrary, Tab.Phone to Icons.Filled.PhoneAndroid, Tab.Albums to Icons.Filled.Collections,
                            Tab.Library to Icons.AutoMirrored.Filled.ViewList)
                        Tab.entries.forEach { tab ->
                            NavigationBarItem(state.tab == tab, { model.tab(tab) }, { Icon(icons.getValue(tab), null) }, label = { Text(tab.label, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer))
                        }
                    }
                }
            }
        },
    ) { pad ->
        org.curodav.design.CurodavRailFrame(wide && !viewer, {
            org.curodav.design.CurodavRail(listOf(
                org.curodav.design.CurodavNavItem(Tab.Photos.label, Icons.Filled.PhotoLibrary), org.curodav.design.CurodavNavItem(Tab.Phone.label, Icons.Filled.PhoneAndroid),
                org.curodav.design.CurodavNavItem(Tab.Albums.label, Icons.Filled.Collections), org.curodav.design.CurodavNavItem(Tab.Library.label, Icons.AutoMirrored.Filled.ViewList),
            ), state.tab.ordinal) { model.tab(Tab.entries[it]) }
        }) {
        CurodavScreens(state.tab to state.screens, { it.second.size }, { (tab, screens) -> if (screens.isEmpty()) tab else "${screens.size}:${screens.last()}" },
            Modifier.padding(pad).fillMaxSize().curodavSwipeTabs(state.tab.ordinal, Tab.entries.size, state.screens.isEmpty()) { model.tab(Tab.entries[it]) },
            order = { it.first.ordinal }) { (tab, screens) ->
            val screen = screens.lastOrNull()
            saved.SaveableStateProvider(if (screen == null) tab.name else "${screens.size}:$screen") {
                val back = model::back
                when (screen) {
                    null -> when (tab) {
                        Tab.Photos -> PhotosTab(pictures, cloud, columns, onColumns, open, addToAlbum,
                            { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }) { model.show(Screen.Settings) }
                        Tab.Phone -> PhoneTab(phone, settings, model.settings, columns, onColumns, { model.show(Screen.PhoneViewer(it)) },
                            { model.show(Screen.BackupSettings) }) { alerts.show(it) }
                        Tab.Albums -> AlbumsTab(pictures, cloud, { model.show(Screen.Album(it)) }) { model.show(Screen.Settings) }
                        Tab.Library -> LibraryTab(pictures, cloud, model::show)
                    }
                    is Screen.Viewer -> CloudViewer(screen.source, screen.start, pictures, cloud, back, share, save, addToAlbum)
                    is Screen.PhoneViewer -> {
                        val items = remember(phoneState, memory) { shownOnPhone(phoneState, memory) }
                        PhoneViewer(items, screen.start, { !Logic.backedUp(it, memory.hashes, memory.onServer) }, back,
                            { item -> Backup.upload(context, listOf(Logic.Upload(item.uri, item.hashKey))); alerts.show("Uploading 1 item…") }) { item ->
                            // To Android's trash where there is one; older phones ask here first, since nothing could bring it back.
                            val trash = Local.trashRequest(context, listOf(item))
                            if (trash != null) runCatching { (context as? android.app.Activity)?.startIntentSenderForResult(trash.intentSender, 41, null, 0, 0, 0) }
                            else oldDelete = item
                        }
                    }
                    is Screen.Album -> AlbumPage(screen.uid, pictures, cloud, columns, onColumns, back, open, addToAlbum)
                    is Screen.Folder -> FolderPage(screen.path, pictures, cloud, columns, onColumns, back, open, addToAlbum, model::show)
                    is Screen.Filtered -> FilteredPage(screen.title, screen.filters, pictures, cloud, columns, onColumns, back, open, addToAlbum)
                    Screen.Places -> PlacesPage(pictures, cloud, back, model::show)
                    Screen.Similar -> SimilarPage(pictures, cloud, back, open)
                    Screen.Archive -> CloudGridPage("Archive", Source.Archive, pictures, cloud, columns, onColumns, back, open, addToAlbum,
                        "Nothing archived. Archived pictures stay on the server but leave the timeline.")
                    Screen.Bin -> CloudGridPage("Bin", Source.Bin, pictures, cloud, columns, onColumns, back, open, addToAlbum, "The bin is empty")
                    Screen.BackupSettings -> BackupSettingsScreen(settings, model, phoneState.folders, back)
                    Screen.Settings -> SettingsScreen(state, settings, model, phone.backup.flow.value.lastRun, back)
                    Screen.About -> CurodavAboutScreen(capturesApp(), state.connection?.baseUrl.orEmpty(), back)
                    Screen.Statistics -> CurodavStatisticsPage("Captures Contact Sheet", back) { model.show(Screen.Review) }
                    Screen.Review -> CapturesReview(state.connection, back)
                }
            }
        }
        }
    }
    }
    picking?.let { uids -> AlbumPicker(uids, pictures, cloud) { picking = null } }
    redating?.let { uids ->
        val first = pictures.feeds.values.asSequence().flatMap { it.items }.firstOrNull { it.uid in uids }?.taken_day.orEmpty()
        DateSheet(uids, first, cloud) { redating = null }
    }
    oldDelete?.let { item ->
        CurodavConfirmDialog("Delete from this phone?", "This phone's Android has no trash, so it is deleted for good here. Its copy on your server is not touched.",
            "Delete", danger = true, onConfirm = {
                oldDelete = null
                Local.deleteRequest(context, listOf(item))?.let { request ->
                    runCatching { (context as? android.app.Activity)?.startIntentSenderForResult(request.intentSender, 41, null, 0, 0, 0) }
                } ?: phone.deleted()
            }, onDismiss = { oldDelete = null })
    }
}

/** Saves a fetched original in Pictures/Curodav (Android 10 and later; older phones would need a storage permission for it). */
fun saveToPhone(context: Context, file: File, item: Capture): Boolean {
    if (Build.VERSION.SDK_INT < 29) return false
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, item.name.ifBlank { file.name })
        put(MediaStore.MediaColumns.MIME_TYPE, item.mime.ifBlank { if (item.video) "video/mp4" else "image/jpeg" })
        put(MediaStore.MediaColumns.RELATIVE_PATH, (if (item.video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Curodav")
    }
    val collection = if (item.video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val uri = context.contentResolver.insert(collection, values) ?: return false
    return runCatching { context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null }.getOrDefault(false)
}

@Composable
fun BackupSettingsScreen(settings: AppSettings, model: ShellViewModel, folders: List<org.curodav.captures.data.LocalFolder>, back: () -> Unit) {
    val context = LocalContext.current
    fun change(edit: (AppSettings) -> AppSettings) { model.settings.update(edit); Backup.schedule(context, model.settings.value) }
    val chosen = settings.folders ?: Logic.defaultFolders(folders)
    val battery = rememberBatteryAsk()
    var editsChoice by remember { mutableStateOf(false) }
    var keepChoice by remember { mutableStateOf(false) }
    var explain by remember { mutableStateOf(false) }
    Scaffold(topBar = { CurodavTopBar("Backup", onBack = back) }, contentWindowInsets = WindowInsets(0)) { pad ->
        androidx.compose.foundation.lazy.LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            item { CurodavSwitchRow("Back up this phone", settings.backup, { on ->
                change { it.copy(backup = on, folders = it.folders ?: chosen) }
                if (on && !model.settings.value.batteryAsked) { model.settings.update { it.copy(batteryAsked = true) }; battery.ask() }
            }, "Sends new pictures and videos to your server every hour when the conditions below are met") }
            item { BatteryRow(battery) }
            item { CurodavValueRow("When a picture is edited on the phone", Logic.editsLabel(settings.edits)) { editsChoice = true } }
            item { CurodavValueRow("Remove phone copies", if (Local.hasTrash) "Never anything from the last ${settings.keepDays} days · how it works" else
                "Not offered: this phone's Android has no trash") { if (Local.hasTrash) explain = true } }
            if (Local.hasTrash) item { CurodavValueRow("Always keep on the phone", "Pictures from the last ${settings.keepDays} days") { keepChoice = true } }
            item { CurodavSwitchRow("Only on Wi-Fi", settings.wifiOnly, { on -> change { it.copy(wifiOnly = on) } }, "Off also uses mobile data") }
            item { CurodavSwitchRow("Only while charging", settings.charging, { on -> change { it.copy(charging = on) } }, "Back up now ignores this") }
            item { CurodavSwitchRow("Videos too", settings.videos, { on -> change { it.copy(videos = on) } }) }
            item { CurodavSectionHeader("Folders to back up") }
            items(folders.size) { i ->
                val f = folders[i]
                CurodavSwitchRow(f.name, f.id in chosen, { on -> change { it.copy(folders = if (on) chosen + f.id else chosen - f.id) } },
                    "${f.count} items · ${Logic.size(f.size)}")
            }
        }
    }
    if (editsChoice) CurodavChoiceDialog("When a picture is edited on the phone", listOf("copy", "replace").map { it to Logic.editsLabel(it) }, settings.edits,
        { v -> change { it.copy(edits = v) } }) { editsChoice = false }
    if (keepChoice) CurodavChoiceDialog("Always keep on the phone", Logic.KEEP_DAYS.map { it to "The last $it days" }, settings.keepDays,
        { v -> change { it.copy(keepDays = v) } }) { keepChoice = false }
    if (explain) CurodavConfirmDialog("Remove phone copies", Logic.removeExplained(settings.keepDays), "OK", onConfirm = { explain = false }, onDismiss = { explain = false })
}

/** Signing out of Captures, for Settings and the avatar menu. */
fun capturesSignOut(model: ShellViewModel) = CurodavSignOut("the server, the token and what backup remembers; nothing on the server changes", onSignOut = model::disconnect)

@Composable
fun SettingsScreen(state: ShellState, settings: AppSettings, model: ShellViewModel, lastRun: Long, back: () -> Unit) {
    var density by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val widgets = remember { android.appwidget.AppWidgetManager.getInstance(context) }
    fun pin(receiver: Class<*>) { widgets.requestPinAppWidget(android.content.ComponentName(context, receiver), null, null) }
    val pages = listOfNotNull(
        CurodavSettingsPage("Backup", androidx.compose.material.icons.Icons.Outlined.Backup,
            if (!settings.backup) "Off" else if (lastRun == 0L) "On, not run yet" else "On, last run " + Logic.dayLabel(Logic.localDay(lastRun)),
            onOpen = { model.show(Screen.BackupSettings) }),
        CurodavSettingsPage("Grid", androidx.compose.material.icons.Icons.Outlined.GridView, "${settings.columns} per row") {
            CurodavValueRow("Pictures per row", "${settings.columns}; pinch a grid to change it") { density = true }
        },
        if (!widgets.isRequestPinAppWidgetSupported) null else CurodavSettingsPage("Widgets", androidx.compose.material.icons.Icons.Outlined.Widgets, "On this day, Newest") {
            CurodavValueRow("Add On this day", "Pictures from this day in earlier years, a new one every half hour") { pin(DayWidgetReceiver::class.java) }
            CurodavValueRow("Add Newest", "Your latest pictures side by side") { pin(NewestWidgetReceiver::class.java) }
        },
    )
    CurodavSettingsScreen(back, capturesApp(), state.connection, settings.theme, { v -> model.settings.update { it.copy(theme = v) } }, capturesSignOut(model), pages = pages)
    if (density) CurodavChoiceDialog("Pictures per row", (2..Logic.MAX_COLUMNS).map { it to "$it" }, settings.columns, { n -> model.settings.update { it.copy(columns = n) } }) { density = false }
}
