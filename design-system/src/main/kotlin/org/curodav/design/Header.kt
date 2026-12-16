package org.curodav.design

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.person
import java.io.File

/*
 * The one header of every app (canon: phone apps, one header). The first line of a main page is the page's search, at most
 * two actions and the avatar; the page's chips sit on one line below. Deeper pages use CurodavTopBar (back, title, ⋯).
 * The avatar opens the account card: who and where, notifications, the app's own places (what the More tab held), the other
 * Curodav apps on the phone, Settings, Statistics, About and Sign out. Notifications have no button of their own any more:
 * the avatar carries their dot.
 */

/** A place of the app that opens from the account card (Contacts, Trash…). [detail] is a short count, or empty. */
class CurodavShortcut(val label: String, val icon: ImageVector, val detail: String = "", val open: () -> Unit)

/**
 * What the account card does in this app: set once when the app starts (MainActivity.onCreate). [places] and [status] are
 * read each time the card opens, so they may read the app's current state.
 */
class CurodavAvatarActions(
    val onSettings: () -> Unit, val onStatistics: (() -> Unit)? = null, val signOut: () -> CurodavSignOut? = { null },
    val app: String = "", val places: () -> List<CurodavShortcut> = { emptyList() }, val status: () -> String? = { null },
)

object CurodavAvatar {
    @Volatile var actions: CurodavAvatarActions? = null
    /** The settings page to open first, set by the card's About row and taken once by CurodavSettingsScreen. */
    @Volatile internal var startPage: String? = null
    internal fun takeStart(): String? = startPage.also { startPage = null }
}

/** The search of a main page as a pill that opens it elsewhere (a search screen or tab). */
@Composable
fun CurodavHeader(hint: String, onSearch: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {},
                  chips: (@Composable () -> Unit)? = null) =
    HeaderFrame(modifier, actions, chips) {
        Surface(onSearch, Modifier.weight(1f).heightIn(min = 52.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.heightIn(min = 52.dp).padding(horizontal = CurodavSpacing.Lg), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                Icon(Icons.Filled.Search, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

/** The search of a main page typed in place: the list below follows [query] as it is typed. */
@Composable
fun CurodavHeader(query: String, onQuery: (String) -> Unit, hint: String, modifier: Modifier = Modifier, onSubmit: (() -> Unit)? = null,
                  trailing: @Composable RowScope.() -> Unit = {}, actions: @Composable RowScope.() -> Unit = {}, chips: (@Composable () -> Unit)? = null) =
    HeaderFrame(modifier, actions, chips) {
        CurodavSearchBar(query, onQuery, hint, Modifier.weight(1f), onSearch = onSubmit, trailing = trailing)
    }

@Composable
private fun HeaderFrame(modifier: Modifier, actions: @Composable RowScope.() -> Unit, chips: (@Composable () -> Unit)?, search: @Composable RowScope.() -> Unit) {
    Column(modifier.fillMaxWidth().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs, top = CurodavSpacing.Sm, bottom = CurodavSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically) {
            search()
            Spacer(Modifier.width(CurodavSpacing.Xs))
            actions()
            CurodavHeaderEnd()
        }
        if (chips != null) CurodavChipRow { chips() }
    }
}

/** The one line of chips under a header: it scrolls sideways, and chips that do not fit fade out at the edge. */
@Composable
fun CurodavChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Box(modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val edge = 24.dp.toPx()
        drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - edge, endX = size.width), blendMode = BlendMode.DstIn)
    }) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xl, bottom = CurodavSpacing.Xs),
            horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/** A chip that opens a short menu ("Space ▾", "Wed 16 Dec ▾"). [selected] colours it while one of its choices narrows the page. */
@Composable
fun CurodavMenuChip(label: String, choices: List<Pair<String, () -> Unit>>, selected: Boolean = false, checked: (String) -> Boolean = { false }) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected, { open = true }, { Text(label, maxLines = 1) }, shape = CircleShape,
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp)) })
        DropdownMenu(open, { open = false }) {
            choices.forEach { (name, pick) ->
                DropdownMenuItem({ Text(name) }, { open = false; pick() }, trailingIcon = if (checked(name)) ({ Icon(Icons.Filled.Check, null) }) else null)
            }
        }
    }
}

/** A plain chip of the header's line. */
@Composable
fun CurodavChip(label: String, selected: Boolean, onClick: () -> Unit) =
    FilterChip(selected, onClick, { Text(label, maxLines = 1) }, shape = CircleShape)

/** The right end of every header: the avatar with the notifications' dot. It opens the account card. */
@Composable
fun CurodavHeaderEnd() {
    val context = LocalContext.current
    val connection = remember { ConnectionStore(context).load() }
    val person = rememberPerson(context, connection)
    val bell = rememberCurodavBell(connection)
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }) {
        BadgedBox(badge = {
            if (bell.unread > 0) Badge(containerColor = MaterialTheme.colorScheme.error)
            else if (bell.running) Badge(containerColor = MaterialTheme.colorScheme.primary)
        }) { Avatar(person, 34) }
    }
    val actions = CurodavAvatar.actions
    if (open && actions != null) AccountCard(connection, person, bell, actions) { open = false }
}

internal class AccountPerson(val name: String, val picture: ImageBitmap?)

/**
 * The account's name and picture: from this process, else from the copy on the phone, then once from the server.
 * [warm] starts reading the phone's copy as the app opens, so the avatar and the Settings profile row show in their first frame.
 */
internal object PersonCache {
    @Volatile var key: String = ""
    @Volatile var person: AccountPerson? = null
    @Volatile var asked = false
    @Volatile private var warming = false
    fun file(context: Context) = File(context.filesDir, "curodav-avatar.png")
    fun prefs(context: Context) = context.getSharedPreferences("curodav_avatar", Context.MODE_PRIVATE)

    fun known(key: String): AccountPerson? = if (this.key == key) person else null

    /** The copy kept on the phone, read off the main thread. */
    fun fromDisk(context: Context, key: String): AccountPerson? {
        known(key)?.let { return it }
        val prefs = prefs(context)
        if (key.isEmpty() || prefs.getString("server", "") != key) return null
        val picture = file(context).takeIf { it.exists() }?.readBytes()?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        return AccountPerson(prefs.getString("name", "").orEmpty(), picture).also { if (this.key.isEmpty() || this.key == key) { this.key = key; person = it } }
    }

    fun warm(context: Context) {
        if (warming || person != null) return
        warming = true
        val app = context.applicationContext
        Thread {
            runCatching { ConnectionStore(app).load()?.let { fromDisk(app, it.baseUrl) } }
            warming = false
        }.apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }.start()
    }
}

@Composable
internal fun rememberPerson(context: Context, connection: Connection?): AccountPerson? {
    val key = connection?.baseUrl.orEmpty()
    val person by produceState(PersonCache.known(key), key) {
        if (connection == null) return@produceState
        if (value == null) withContext(Dispatchers.IO) { PersonCache.fromDisk(context, key) }?.let { value = it }
        if (PersonCache.asked && PersonCache.key == key) { PersonCache.person?.let { value = it }; return@produceState }
        val (name, bytes) = connection.person() ?: return@produceState
        PersonCache.asked = true
        val fresh = withContext(Dispatchers.IO) {
            if (bytes != null) PersonCache.file(context).writeBytes(bytes) else PersonCache.file(context).delete()
            PersonCache.prefs(context).edit().putString("server", key).putString("name", name).apply()
            AccountPerson(name, bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() })
        }
        PersonCache.key = key; PersonCache.person = fresh
        value = fresh
    }
    return person
}

/** The account's picture in a circle, or the plain person icon until there is one. */
@Composable
private fun Avatar(person: AccountPerson?, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        val picture = person?.picture
        if (picture != null) Image(picture, "Your account", Modifier.size(size.dp), contentScale = ContentScale.Crop)
        else Text(person?.name?.firstOrNull()?.uppercase() ?: "", color = MaterialTheme.colorScheme.onPrimary,
            style = if (size > 40) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
    }
}

/** The Curodav apps, in the bar's order, by package. */
private val Apps = listOf("mini" to "Mini", "plack" to "Plack", "sound" to "Sound", "pineart" to "Pineart", "captures" to "Captures", "feeds" to "Feeds", "purse" to "Purse")

private fun iconOf(drawable: android.graphics.drawable.Drawable): ImageBitmap {
    val bitmap = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
    drawable.setBounds(0, 0, 96, 96)
    drawable.draw(android.graphics.Canvas(bitmap))
    return bitmap.asImageBitmap()
}

private class Installed(val name: String, val icon: ImageBitmap, val mine: Boolean, val open: () -> Unit)

@Composable
private fun AccountCard(connection: Connection?, person: AccountPerson?, bell: CurodavBellState, actions: CurodavAvatarActions, dismiss: () -> Unit) {
    val context = LocalContext.current
    var leaving by remember { mutableStateOf(false) }
    val signOut = remember { actions.signOut() }
    val places = remember { actions.places() }
    val status = remember { actions.status() }
    val update by produceState<CurodavUpdate?>(null) { if (actions.app.isNotBlank()) value = CurodavUpdates.check(context, actions.app.lowercase()) }
    val release = remember { CurodavRelease.of(context) }
    val apps by produceState(emptyList<Installed>()) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            Apps.mapNotNull { (id, name) ->
                val pkg = "org.curodav.$id"
                val launch = pm.getLaunchIntentForPackage(pkg) ?: return@mapNotNull null
                val icon = runCatching { iconOf(pm.getApplicationIcon(pkg)) }.getOrNull() ?: return@mapNotNull null
                Installed(name, icon, pkg == context.packageName) { runCatching { context.startActivity(launch) } }
            }
        }
    }
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    fun close(then: () -> Unit = {}) { dismiss(); then() }
    Dialog({ close() }, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { close() }.padding(CurodavSpacing.Sm), contentAlignment = Alignment.TopCenter) {
            AnimatedVisibility(shown, enter = slideInVertically(CurodavMotion.offset) { -it / 6 } + fadeIn(CurodavMotion.enter()),
                exit = slideOutVertically(CurodavMotion.offset) { -it / 6 } + fadeOut(CurodavMotion.exit())) {
                Surface(Modifier.widthIn(max = 480.dp).fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) {},
                    shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 6.dp) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = CurodavSpacing.Sm)) {
                        // Who and where.
                        Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Xl, vertical = CurodavSpacing.Md), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
                            Avatar(person, 52)
                            Column(Modifier.weight(1f)) {
                                Text(person?.name?.ifBlank { null } ?: "Your account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val host = connection?.baseUrl?.let { runCatching { android.net.Uri.parse(it).host }.getOrNull() }.orEmpty()
                                if (host.isNotBlank()) Text(host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (status != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                    Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        // The newest notification; the whole list opens from here.
                        if (connection != null) Surface({ close { bell.show() } }, Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Md),
                            shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                            Row(Modifier.padding(CurodavSpacing.Md), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                                Icon(Icons.Outlined.Notifications, null, Modifier.size(20.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Notifications", style = MaterialTheme.typography.titleSmall)
                                    val newest = bell.newest
                                    Text(newest?.title ?: if (bell.running) "Something is running on the server" else "Nothing new",
                                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (newest != null) Text(whenText(newest.created_at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (bell.unread > 0) Badge(containerColor = MaterialTheme.colorScheme.error) { Text(if (bell.unread > 99) "99+" else "${bell.unread} new") }
                            }
                        }
                        if (places.isNotEmpty()) {
                            CardHeading(if (actions.app.isBlank()) "Places" else "In ${actions.app}")
                            Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Sm)) {
                                places.forEach { p ->
                                    Tile(Modifier.weight(1f), p.label + if (p.detail.isNotBlank()) ": ${p.detail}" else "", { close(p.open) }) {
                                        TonalIcon(p.icon, size = 44.dp, shape = RoundedCornerShape(14.dp))
                                    }
                                }
                            }
                        }
                        if (apps.size > 1) {
                            CardHeading("Your apps")
                            Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Sm)) {
                                apps.forEach { a ->
                                    Tile(Modifier.weight(1f), a.name, { close(a.open) }, enabled = !a.mine) {
                                        Box(Modifier.size(44.dp).then(if (a.mine) Modifier.background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp)) else Modifier),
                                            contentAlignment = Alignment.Center) { Image(a.icon, null, Modifier.size(40.dp)) }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = CurodavSpacing.Sm))
                        CardRow(Icons.Outlined.Settings, "Settings", "Look, notifications, storage, server") { close(actions.onSettings) }
                        actions.onStatistics?.let { stats -> CardRow(Icons.Outlined.BarChart, "Statistics", "Your year in review") { close(stats) } }
                        CardRow(Icons.Outlined.Info, "About and updates", release.title, if (update != null) "Update" else "") {
                            close { CurodavAvatar.startPage = "about"; actions.onSettings() }
                        }
                        if (signOut != null) {
                            HorizontalDivider(Modifier.padding(vertical = CurodavSpacing.Sm))
                            CardRow(Icons.AutoMirrored.Outlined.Logout, "Sign out", "") { leaving = true }
                        }
                    }
                }
            }
        }
    }
    if (leaving && signOut != null) CurodavSignOutDialog(signOut) { leaving = false; dismiss() }
}

@Composable
private fun CardHeading(text: String) = Text(text.uppercase(), Modifier.padding(start = CurodavSpacing.Xl, end = CurodavSpacing.Xl, top = CurodavSpacing.Lg, bottom = CurodavSpacing.Sm),
    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)

@Composable
private fun Tile(modifier: Modifier, label: String, onClick: () -> Unit, enabled: Boolean = true, icon: @Composable () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = CurodavSpacing.Sm),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        icon()
        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CardRow(icon: ImageVector, title: String, detail: String, pill: String = "", onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = CurodavSpacing.Xl, vertical = CurodavSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
        Icon(icon, null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (pill.isNotBlank()) CurodavPill(pill, strong = true)
    }
}
