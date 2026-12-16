package org.curodav.design

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.curodav.sdk.Connection
import org.curodav.sdk.person
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Settings in every app: one hub, then a page per need. The app's own pages come first (Playback, Reading...), then the
 * same pages in every app: Appearance, Notifications, Downloads and storage, Sync and data, Privacy and lock, Server and
 * account, About. Each row says what is set, so most people never open it.
 */

/** One of the app's own settings pages: its row on the hub (icon, title, what is set) and its rows, or [onOpen] for a screen the app already has. */
class CurodavSettingsPage(val title: String, val icon: ImageVector, val summary: String, val onOpen: (() -> Unit)? = null,
                          val content: @Composable ColumnScope.() -> Unit = {})

/** A shared page's part that only the app knows: the hub summary and the rows, shown above the shared ones. */
class CurodavSettingsSection(val summary: String, val content: @Composable ColumnScope.() -> Unit)

/**
 * What an app downloads: the folders it keeps in [CurodavStorage] (moved together when the place changes), a summary for
 * the hub ("3 waiting") and its queue, drawn under the place and network rows. An app without downloads passes none and
 * gets a Storage page with the cache alone.
 */
class CurodavDownloads(val folders: List<String>, val summary: String, val queue: @Composable ColumnScope.() -> Unit)

/** What signing out costs on this phone; [unsent] changes not yet on the server are named in the warning. */
class CurodavSignOut(val forgets: String, val unsent: Int = 0, val onSignOut: () -> Unit)

/** The one sign-out question, also for apps that sign out from a menu. */
@Composable
fun CurodavSignOutDialog(signOut: CurodavSignOut, dismiss: () -> Unit) =
    CurodavConfirmDialog("Sign out?", if (signOut.unsent == 0) "This phone forgets ${signOut.forgets}."
        else "${signOut.unsent} changes are not on the server yet and are lost if you sign out now.",
        if (signOut.unsent == 0) "Sign out" else "Sign out and lose them", danger = true, onConfirm = { dismiss(); signOut.onSignOut() }, onDismiss = dismiss)

private const val HUB = ""

/**
 * The settings hub and its pages. [mode] and [dynamicColor] stay with the app (it already keeps them); everything else on
 * the shared pages is kept by [CurodavSettingsStore]. [dynamicColor] is null in an app without the wallpaper colours switch.
 */
@Composable
fun CurodavSettingsScreen(
    back: () -> Unit, app: CurodavAppIdentity, connection: Connection?, mode: ThemeMode, onMode: (ThemeMode) -> Unit, signOut: CurodavSignOut?,
    pages: List<CurodavSettingsPage> = emptyList(), dynamicColor: Boolean? = null, onDynamicColor: (Boolean) -> Unit = {},
    downloads: CurodavDownloads? = null, sync: CurodavSettingsSection? = null, privacy: CurodavSettingsSection? = null,
    edgeToEdge: Boolean = true,
) {
    val context = LocalContext.current
    val prefs by CurodavSettingsStore.flow(context).collectAsState()
    var page by rememberSaveable { mutableStateOf(CurodavAvatar.takeStart() ?: HUB) }
    CurodavBackHandler(page != HUB) { page = HUB }
    val serverVersion by produceState(CurodavUpdates.knownServerVersion(context, connection?.baseUrl.orEmpty()), connection) { value = CurodavUpdates.serverVersion(connection?.baseUrl.orEmpty(), context) }
    val update by produceState<CurodavUpdate?>(null) { value = CurodavUpdates.check(context, app.name.lowercase()) }
    val release = remember { CurodavRelease.of(context) }
    val insets = if (edgeToEdge) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets
    val ownPage = pages.firstOrNull { "app:" + it.title == page }
    val title = when (page) {
        HUB -> "Settings"; "appearance" -> "Appearance"; "notifications" -> "Notifications"
        "downloads" -> if (downloads != null) "Downloads and storage" else "Storage"; "sync" -> "Sync and data"
        "privacy" -> "Privacy and lock"; "server" -> "Server and account"; "about" -> "About"
        else -> ownPage?.title ?: "Settings"
    }
    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val hubScroll = rememberScrollState()  // coming back from a page shows the hub where it was left
    Scaffold(contentWindowInsets = insets, topBar = {
        CurodavTopBar(title, onBack = { if (page == HUB) back() else page = HUB }) {
            if (page == "downloads") Box {
                IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Empty the cache") }, { menu = false; scope.launch { CurodavStorage.clearCache(context) } })
                }
            }
        }
    }) { pad ->
        CurodavScreens(page, depth = { if (it == HUB) 0 else 1 }, key = { it }, modifier = Modifier.padding(pad)) { shown ->
            Column(Modifier.fillMaxSize().verticalScroll(if (shown == HUB) hubScroll else rememberScrollState()).padding(bottom = CurodavSpacing.Xl)) {
                when (shown) {
                    HUB -> Hub(app, connection, prefs, pages, downloads, sync, privacy, mode, serverVersion, release, update) { page = it }
                    "appearance" -> AppearancePage(app, prefs, mode, onMode, dynamicColor, onDynamicColor)
                    "notifications" -> NotificationsPage(prefs)
                    "downloads" -> DownloadsPage(app, prefs, downloads)
                    "sync" -> sync?.content?.invoke(this)
                    "privacy" -> PrivacyPage(prefs, privacy)
                    "server" -> ServerPage(connection, serverVersion, release, signOut)
                    "about" -> AboutBody(app, connection?.baseUrl.orEmpty(), serverVersion, release, update)
                    else -> pages.firstOrNull { "app:" + it.title == shown }?.content?.invoke(this)
                }
            }
        }
    }
}

@Composable
private fun HubRow(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) = CurodavRow(icon, title, summary, onClick = onClick)

@Composable
private fun Hub(app: CurodavAppIdentity, connection: Connection?, prefs: CurodavPrefs, pages: List<CurodavSettingsPage>, downloads: CurodavDownloads?,
                sync: CurodavSettingsSection?, privacy: CurodavSettingsSection?, mode: ThemeMode, serverVersion: String, release: CurodavRelease,
                update: CurodavUpdate?, open: (String) -> Unit) {
    val context = LocalContext.current
    CurodavProfileRow(connection) { connection?.person() }
    if (pages.isNotEmpty()) CurodavGroup(app.name) {
        pages.forEach { p -> HubRow(p.icon, p.title, p.summary) { p.onOpen?.invoke() ?: open("app:" + p.title) } }
    }
    CurodavGroup("General") {
    HubRow(Icons.Outlined.Palette, "Appearance", lookSummary(prefs, mode)) { open("appearance") }
    val channels = remember { CurodavSettingsStore.channels(context) }
    HubRow(Icons.Outlined.Notifications, "Notifications", notifySummary(context, prefs, channels)) { open("notifications") }
    val place = remember(prefs.location) { CurodavStorage.place(context) }
    if (downloads != null) HubRow(Icons.Outlined.Download, "Downloads and storage",
        listOf(downloads.summary, "${place.label}, ${Formatter.formatShortFileSize(context, place.free)} free").filter { it.isNotBlank() }.joinToString(" · ")) { open("downloads") }
    else HubRow(Icons.Outlined.SdStorage, "Storage", "Cache and what this app keeps") { open("downloads") }
    if (sync != null) HubRow(Icons.Outlined.Sync, "Sync and data", sync.summary) { open("sync") }
    HubRow(Icons.Outlined.Lock, "Privacy and lock",
        listOfNotNull(privacy?.summary?.takeIf { it.isNotBlank() }, if (prefs.secure) "Hidden in recent apps" else null).joinToString(" · ").ifBlank { "Nothing hidden" }) { open("privacy") }
    HubRow(Icons.Outlined.Dns, "Server and account",
        listOf(connection?.baseUrl?.let(::host).orEmpty(), when {
            serverVersion.isBlank() -> ""
            !CurodavVersion.serverIsEnough(serverVersion, release.minServer) -> "Curodav $serverVersion, too old"
            else -> "Curodav $serverVersion" }).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Not connected" }) { open("server") }
    HubRow(Icons.Outlined.Info, "About", "Version ${release.title}" + if (update != null) " · update available" else "") { open("about") }
    }
}

private fun host(url: String) = runCatching { Uri.parse(url).host }.getOrNull() ?: url

private fun lookSummary(prefs: CurodavPrefs, mode: ThemeMode): String {
    val theme = if (prefs.look == "account") "As on the web (${prefs.shownLook.label})" else prefs.shownLook.label
    val m = when (prefs.shownLook.forcedDark) { true -> "dark"; false -> "light"; null -> when (mode) { ThemeMode.System -> "follows the phone"; ThemeMode.Light -> "light"; ThemeMode.Dark -> "dark" } }
    return "$theme, $m"
}

private fun notifySummary(context: Context, prefs: CurodavPrefs, channels: List<CurodavChannel>): String {
    if (!CurodavNotify.allowed(context)) return "Off for this app in Android"
    if (channels.isEmpty()) return if (prefs.quietOn) "Quiet ${clock(prefs.quietFrom)} to ${clock(prefs.quietTo)}" else "Sound, silent or off for each kind"
    val on = channels.count { prefs.rule(it.id) != NotifyRule.Off }
    val quiet = if (prefs.quietOn) " · quiet ${clock(prefs.quietFrom)} to ${clock(prefs.quietTo)}" else ""
    return "$on of ${channels.size} on$quiet"
}

private fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

// ---- Appearance ----

@Composable
private fun ColumnScope.AppearancePage(app: CurodavAppIdentity, prefs: CurodavPrefs, mode: ThemeMode, onMode: (ThemeMode) -> Unit,
                                       dynamicColor: Boolean?, onDynamicColor: (Boolean) -> Unit) {
    val context = LocalContext.current
    var asking by remember { mutableStateOf("") }
    CurodavSectionHeader("Theme")
    // The swatches wrap onto a second line rather than run off the screen.
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm),
        horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
        val account = CurodavLook.of(prefs.accountTheme)
        Swatch("As on the web", account.swatch, prefs.look == "account", web = true) { CurodavSettingsStore.update(context) { it.copy(look = "account") } }
        CurodavLook.entries.forEach { look ->
            Swatch(look.label, look.swatch, prefs.look == look.key) { CurodavSettingsStore.update(context) { it.copy(look = look.key) } }
        }
    }
    CurodavSectionHeader("Mode")
    val forced = prefs.shownLook.forcedDark
    if (forced != null) Text("${prefs.shownLook.label} is always ${if (forced) "dark" else "light"}.", Modifier.padding(horizontal = CurodavSpacing.Lg),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    else SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm)) {
        val modes = listOf(ThemeMode.System to "Phone", ThemeMode.Light to "Light", ThemeMode.Dark to "Dark")
        modes.forEachIndexed { i, (m, label) ->
            SegmentedButton(mode == m, { onMode(m) }, SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(label) }
        }
    }
    CurodavSectionHeader("Colour")
    CurodavValueRow("Accent", if (prefs.accent == "account") "As on the web" + (if (prefs.accountAccent.isBlank()) ", not known yet" else "") else "${app.name}'s own colour") { asking = "accent" }
    if (dynamicColor != null) CurodavSwitchRow("Colours from your wallpaper", dynamicColor, onDynamicColor, "Android 12 and later; replaces the theme's colours")
    CurodavSectionHeader("Reading")
    CurodavValueRow("Text size", textSizes.firstOrNull { it.first == prefs.textScale }?.second ?: "As the phone") { asking = "text" }
    when (asking) {
        "accent" -> CurodavChoiceDialog("Accent", listOf("app" to "${app.name}'s own colour", "account" to "As on the web"), prefs.accent,
            { v -> CurodavSettingsStore.update(context) { it.copy(accent = v) } }) { asking = "" }
        "text" -> CurodavChoiceDialog("Text size", textSizes, prefs.textScale, { v -> CurodavSettingsStore.update(context) { it.copy(textScale = v) } }) { asking = "" }
    }
}

private val textSizes = listOf(0.9f to "Smaller", 1f to "As the phone", 1.15f to "Larger", 1.3f to "Largest")

@Composable
private fun Swatch(label: String, colours: Pair<Color, Color>, selected: Boolean, web: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.width(64.dp).clickable(onClick = onClick).padding(CurodavSpacing.Xs), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
        Box(Modifier.size(44.dp).clip(CircleShape)
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight().background(colours.first))
                Box(Modifier.weight(1f).fillMaxHeight().background(colours.second))
            }
            // "As on the web" wears a globe, so it does not look like the theme it happens to show.
            if (web) Icon(Icons.Outlined.Language, null, Modifier.align(Alignment.Center).size(22.dp), tint = Color.White)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// ---- Notifications ----

@Composable
private fun ColumnScope.NotificationsPage(prefs: CurodavPrefs) {
    val context = LocalContext.current
    val channels = remember { CurodavSettingsStore.channels(context) }
    var choosing by remember { mutableStateOf<CurodavChannel?>(null) }
    var time by remember { mutableStateOf("") }
    fun systemSettings() = runCatching {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
    if (!CurodavNotify.allowed(context)) CurodavValueRow("Notifications are off", "Android blocks them for this app. Tap to allow them") { systemSettings() }
    CurodavSectionHeader("What tells you, and how")
    if (channels.isEmpty()) Text("Each kind of notification appears here, with its own Sound, Silent or Off, after this app first sends one.", Modifier.padding(horizontal = CurodavSpacing.Lg),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    channels.forEach { c ->
        ListItem(headlineContent = { Text(c.name) }, supportingContent = { Text(c.description) },
            trailingContent = { CurodavPill(prefs.rule(c.id).label, prefs.rule(c.id) == NotifyRule.Sound) },
            modifier = Modifier.clickable { choosing = c })
    }
    CurodavSectionHeader("Quiet hours")
    CurodavSwitchRow("Silence everything at night", prefs.quietOn, { on -> CurodavSettingsStore.update(context) { it.copy(quietOn = on) } }, "Everything arrives silently in these hours")
    if (prefs.quietOn) {
        CurodavValueRow("From", clock(prefs.quietFrom)) { time = "from" }
        CurodavValueRow("To", clock(prefs.quietTo)) { time = "to" }
    }
    CurodavSectionHeader("Android")
    CurodavValueRow("Sounds and vibration", "In Android's settings for this app") { systemSettings() }
    choosing?.let { c ->
        CurodavChoiceDialog(c.name, NotifyRule.entries.map { it to it.label }, prefs.rule(c.id),
            { v -> CurodavSettingsStore.update(context) { it.copy(rules = it.rules + (c.id to v)) } }) { choosing = null }
    }
    if (time.isNotEmpty()) {
        val now = if (time == "from") prefs.quietFrom else prefs.quietTo
        CurodavTimeDialog(java.time.LocalTime.of(now / 60, now % 60), { t ->
            val m = t.hour * 60 + t.minute
            CurodavSettingsStore.update(context) { if (time == "from") it.copy(quietFrom = m) else it.copy(quietTo = m) }
        }) { time = "" }
    }
}

/** A short state word on a tinted pill: colour marks the state, the text itself stays plain. */
@Composable
fun CurodavPill(text: String, strong: Boolean = false) {
    Surface(shape = RoundedCornerShape(12.dp), color = if (strong) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall,
            color = if (strong) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
    }
}

// ---- Downloads and storage ----

@Composable
private fun ColumnScope.DownloadsPage(app: CurodavAppIdentity, prefs: CurodavPrefs, downloads: CurodavDownloads?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf("") }
    var moving by remember { mutableStateOf<Float?>(null) }
    var problem by remember { mutableStateOf("") }
    // Asking Android for its cards is slow: the page opens with the place in use and learns of a card off the main thread.
    val places by produceState(listOf(remember(prefs.location) { CurodavStorage.place(context) }), prefs.location, moving) {
        value = withContext(Dispatchers.IO) { CurodavStorage.places(context) }
    }
    val place = places.firstOrNull { it.key == prefs.location } ?: places.first()
    val folders = downloads?.folders.orEmpty()
    val mine by produceState(0L, prefs.location, moving) { value = withContext(Dispatchers.IO) { CurodavStorage.appData(context, folders) } }
    val cache by produceState(0L, moving) { value = withContext(Dispatchers.IO) { CurodavStorage.cacheSize(context) } }
    StorageCard(app, place, mine + if (place.key == "phone") cache else 0L)
    if (downloads != null) {
        CurodavValueRow("Location", if (places.size == 1) "Phone · no SD card in this phone" else place.label + " · " +
            places.filter { it.key != place.key }.joinToString { "${it.label} has ${Formatter.formatShortFileSize(context, it.free)} free" }) {
            if (places.size > 1 && moving == null) asking = "place"
        }
        moving?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm)) }
        if (problem.isNotBlank()) Text(problem, Modifier.padding(horizontal = CurodavSpacing.Lg), color = MaterialTheme.colorScheme.error)
        CurodavValueRow("Download on", if (prefs.wifiOnly) "Wi-Fi only" else "Any network") { asking = "network" }
        CurodavValueRow("Always leave free", Formatter.formatShortFileSize(context, prefs.keepFreeMb * 1024L * 1024L)) { asking = "free" }
        downloads.queue(this)
        CurodavSectionHeader("Kept on this phone")
        CurodavValueRow("Downloads", Formatter.formatShortFileSize(context, mine)) {}
    }
    CurodavValueRow("Cache", Formatter.formatShortFileSize(context, cache) + " · pictures and covers, made again when needed") {}
    when (asking) {
        "place" -> CurodavChoiceDialog("Keep downloads on", places.map { it.key to "${it.label}, ${Formatter.formatShortFileSize(context, it.free)} free" }, place.key, { to ->
            problem = ""
            moving = 0f
            scope.launch {
                problem = CurodavStorage.move(context, to, folders) { done, total -> moving = if (total == 0L) 1f else done.toFloat() / total }.orEmpty()
                moving = null
            }
        }) { asking = "" }
        "network" -> CurodavChoiceDialog("Download on", listOf(true to "Wi-Fi only", false to "Any network"), prefs.wifiOnly,
            { v -> CurodavSettingsStore.update(context) { it.copy(wifiOnly = v) } }) { asking = "" }
        "free" -> CurodavChoiceDialog("Always leave free", listOf(512, 1024, 2048, 5120, 10240).map { it to Formatter.formatShortFileSize(context, it * 1024L * 1024L) },
            prefs.keepFreeMb, { v -> CurodavSettingsStore.update(context) { it.copy(keepFreeMb = v) } }) { asking = "" }
    }
}

/** The place in use: the app's share, everything else and what is free, as one bar with a legend. */
@Composable
private fun StorageCard(app: CurodavAppIdentity, place: CurodavPlace, mine: Long) {
    val context = LocalContext.current
    val total = place.total.coerceAtLeast(1L)
    val free = place.free
    val other = (total - free - mine).coerceAtLeast(0L)
    Surface(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), shape = RoundedCornerShape(CurodavRadius.Lg),
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            Row(Modifier.fillMaxWidth()) {
                Text(place.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text("${Formatter.formatShortFileSize(context, free)} free of ${Formatter.formatShortFileSize(context, place.total)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                val a = (mine.toFloat() / total).coerceIn(0f, 1f); val b = (other.toFloat() / total).coerceIn(0f, 1f - a)
                if (a > 0f) Box(Modifier.weight(a).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                if (b > 0f) Box(Modifier.weight(b).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
                if (1f - a - b > 0.001f) Spacer(Modifier.weight(1f - a - b))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
                Legend(MaterialTheme.colorScheme.primary, "${app.name} ${Formatter.formatShortFileSize(context, mine)}")
                Legend(MaterialTheme.colorScheme.outline, "Other ${Formatter.formatShortFileSize(context, other)}")
                Legend(MaterialTheme.colorScheme.surfaceContainerHighest, "Free")
            }
        }
    }
}

@Composable
private fun Legend(colour: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(colour))
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---- Privacy, server, about ----

@Composable
private fun ColumnScope.PrivacyPage(prefs: CurodavPrefs, privacy: CurodavSettingsSection?) {
    val context = LocalContext.current
    privacy?.content?.invoke(this)
    CurodavSectionHeader("This screen")
    CurodavSwitchRow("Hide in recent apps", prefs.secure, { on -> CurodavSettingsStore.update(context) { it.copy(secure = on) } },
        "Recent apps shows a blank card, and screenshots are blocked")
}

@Composable
private fun ColumnScope.ServerPage(connection: Connection?, serverVersion: String, release: CurodavRelease, signOut: CurodavSignOut?) {
    var leaving by remember { mutableStateOf(false) }
    CurodavValueRow("Server", connection?.baseUrl ?: "Not connected") {}
    CurodavValueRow("Curodav on the server", serverLine(serverVersion, release)) {}
    if (signOut != null) ListItem(headlineContent = { Text("Sign out") }, supportingContent = { Text("Forget the server on this phone") },
        leadingContent = { Icon(Icons.AutoMirrored.Outlined.Logout, null) }, modifier = Modifier.clickable { leaving = true })
    if (leaving && signOut != null) CurodavSignOutDialog(signOut) { leaving = false }
}

private fun serverLine(version: String, release: CurodavRelease): String = when {
    version.isBlank() -> "Its version is not known" + if (release.minServer.isNotBlank()) "; this app needs ${release.minServer} or later" else ""
    !CurodavVersion.serverIsEnough(version, release.minServer) -> "$version, too old: this app needs ${release.minServer} or later"
    else -> "$version" + if (release.minServer.isNotBlank()) " · this app needs ${release.minServer} or later" else ""
}

private fun releasedOn(day: String): String = runCatching {
    LocalDate.parse(day).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))
}.getOrDefault("")

@Composable
private fun AboutBody(app: CurodavAppIdentity, server: String, serverVersion: String, release: CurodavRelease, update: CurodavUpdate?) {
    val context = LocalContext.current
    fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
        CurodavAppMark(app, CurodavSpacing.Xl * 3)
        Text(app.fullName, Modifier.padding(top = CurodavSpacing.Md), style = MaterialTheme.typography.headlineSmall)
        Text("Version ${release.title}", style = MaterialTheme.typography.bodyLarge)
        Text(releasedOn(release.released).let { if (it.isBlank()) "Development build" else "Released $it" },
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(CurodavSpacing.Xs))
        if (update != null) Box(Modifier.clickable { open(update.link) }) { CurodavPill("Update available: ${update.title}", strong = true) }
        // "Up to date" only when GitHub was really asked; a development build has no release to compare with.
        else if (release.released.isNotBlank() && CurodavUpdates.lastChecked(context) > 0) CurodavPill("Up to date")
    }
    if (update != null) CurodavValueRow("Get ${update.version.text}", "Downloads the APK; Android asks before installing it") { open(update.link) }
    if (release.released.isNotBlank()) CurodavValueRow("What's new in ${release.version}", "The release notes on GitHub") {
        open("https://github.com/istorie-petru/curodav-sdk/releases/tag/v${release.version}")
    }
    CurodavSectionHeader("Server")
    CurodavValueRow(server.ifBlank { "Not connected" }, serverLine(serverVersion, release)) {}
    CurodavSectionHeader("Build")
    CurodavValueRow("Build number", release.build.toString()) {}
    CurodavValueRow("Goes with", "Curodav ${release.web}") {}
    CurodavSectionHeader("Project")
    CurodavValueRow("Author", "István") {}
    CurodavValueRow("Source code", "github.com/istorie-petru/curodav-sdk") { open("https://github.com/istorie-petru/curodav-sdk") }
    CurodavValueRow("Licence", "GNU Affero General Public License v3.0") { open("https://www.gnu.org/licenses/agpl-3.0.html") }
    CurodavValueRow("Built with", app.builtWith) {}
}

/** About as a screen of its own, for apps that still open it from elsewhere. */
@Composable
fun CurodavAboutScreen(app: CurodavAppIdentity, server: String, back: () -> Unit, edgeToEdge: Boolean = true) {
    val context = LocalContext.current
    val release = remember { CurodavRelease.of(context) }
    val serverVersion by produceState(CurodavUpdates.knownServerVersion(context, server), server) { value = CurodavUpdates.serverVersion(server, context) }
    val update by produceState<CurodavUpdate?>(null) { value = CurodavUpdates.check(context, app.name.lowercase()) }
    Scaffold(topBar = { CurodavTopBar("About", onBack = back) }, contentWindowInsets = if (edgeToEdge) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = CurodavSpacing.Xl)) {
            AboutBody(app, server, serverVersion, release, update)
        }
    }
}
