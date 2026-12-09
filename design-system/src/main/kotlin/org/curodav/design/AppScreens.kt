package org.curodav.design

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp

/*
 * The screens every Curodav app has in the same shape: connecting to the server, About, and the App part of Settings
 * (appearance, server, about, sign out). Each app passes its name, its mark and what it alone adds, so a fix here reaches all of them.
 */

/** Who an app is: its name after "Curodav" ("Purse"), the colour and glyph of its launcher icon, and the libraries it is built with. */
class CurodavAppIdentity(val name: String, val background: Color, val foreground: Painter, val builtWith: String = "Kotlin, Jetpack Compose, Material 3, Ktor (Apache 2.0)") {
    val fullName get() = "Curodav $name"
}

/** The app's mark on its squircle, the size of the About and Connect screens unless told otherwise. */
@Composable
fun CurodavAppMark(app: CurodavAppIdentity, size: Dp = CurodavSpacing.Xl * 3) = CurodavBrandMark(app.background, app.foreground, size)

/**
 * Pairing with a server: scan the code from Settings > Connections, or type the address and token. [onScanned] answers whether the
 * text was a pairing for this app; [before] is a step the user must take first, such as switching a module on.
 */
@Composable
fun CurodavConnectScreen(app: CurodavAppIdentity, connecting: Boolean, message: String?, startUrl: String, onScanned: (String) -> Boolean,
                         onConnect: (url: String, token: String) -> Unit, before: String = "") {
    var url by rememberSaveable { mutableStateOf(startUrl) }
    var token by rememberSaveable { mutableStateOf("") }
    Scaffold { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(CurodavSpacing.Xl), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            CurodavAppMark(app)
            Text("Connect to Curodav", style = MaterialTheme.typography.headlineMedium)
            Text("In Curodav on the web, ${if (before.isBlank()) "" else "$before, then "}open Settings > Connections and press Connect all. " +
                "Scan the code, open its link on this phone, or paste the address and the ${app.name} token here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            CurodavScanButton("That code does not connect ${app.fullName}", !connecting, onScanned)
            OutlinedTextField(url, { url = it }, label = { Text("Server address") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(token, { token = it.trim() }, label = { Text("Access token") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            CurodavButton("Connect", { onConnect(url.trim(), token) }, enabled = token.isNotEmpty() && url.isNotBlank() && !connecting)
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** Name, version, author, source, licence, server and libraries. [edgeToEdge] when the app's own frame already pads the system bars. */
@Composable
fun CurodavAboutScreen(app: CurodavAppIdentity, server: String, back: () -> Unit, edgeToEdge: Boolean = true) {
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    @Composable
    fun line(label: String, value: String, url: String? = null) =
        ListItem(headlineContent = { Text(label) }, supportingContent = { Text(value) }, modifier = if (url != null) Modifier.clickable { open(url) } else Modifier)
    Scaffold(topBar = { CurodavTopBar("About", onBack = back) }, contentWindowInsets = if (edgeToEdge) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally) {
                CurodavAppMark(app, CurodavSpacing.Xl * 3)
                Text(app.fullName, Modifier.padding(top = CurodavSpacing.Lg), style = MaterialTheme.typography.headlineMedium)
                Text("Version $version", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            line("Author", "István")
            line("Source code", "github.com/istorie-petru/curodav-sdk", "https://github.com/istorie-petru/curodav-sdk")
            line("Licence", "GNU Affero General Public License v3.0", "https://www.gnu.org/licenses/agpl-3.0.html")
            line("Server", server)
            line("Built with", app.builtWith)
        }
    }
}

/** What signing out costs on this phone; [unsent] changes not yet on the server are named in the warning. */
class CurodavSignOut(val forgets: String, val unsent: Int = 0, val onSignOut: () -> Unit)

/**
 * Settings in the same order in every app: the profile row, the app's own sections, then App (appearance, server, about, sign out).
 * [dynamicColor] is null in an app without a Material You switch.
 */
@Composable
fun CurodavSettingsScreen(back: () -> Unit, profile: @Composable () -> Unit, theme: ThemeMode, onTheme: (ThemeMode) -> Unit, server: String, onAbout: () -> Unit,
                          signOut: CurodavSignOut?, dynamicColor: Boolean? = null, onDynamicColor: (Boolean) -> Unit = {}, edgeToEdge: Boolean = true,
                          content: @Composable ColumnScope.() -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    Scaffold(topBar = { CurodavTopBar("Settings", onBack = back) }, contentWindowInsets = if (edgeToEdge) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = CurodavSpacing.Xl)) {
            profile()
            content()
            CurodavSectionHeader("App")
            CurodavValueRow("Appearance", theme.name) { choosing = true }
            if (dynamicColor != null) CurodavSwitchRow("Material You colours", dynamicColor, onDynamicColor,
                "Off: the Curodav Fidelity theme. On: colours from your wallpaper (Android 12 and later)")
            CurodavValueRow("Server", server) {}
            CurodavValueRow("About", "Version and licence", onAbout)
            if (signOut != null) CurodavValueRow("Sign out", "Forget the server on this phone") { leaving = true }
        }
    }
    if (choosing) CurodavChoiceDialog("Appearance", ThemeMode.entries.map { it to it.name }, theme, onTheme) { choosing = false }
    if (leaving && signOut != null) CurodavSignOutDialog(signOut) { leaving = false }
}

/** The one sign-out question, also for apps that sign out from a More page. */
@Composable
fun CurodavSignOutDialog(signOut: CurodavSignOut, dismiss: () -> Unit) =
    CurodavConfirmDialog("Sign out?", if (signOut.unsent == 0) "This phone forgets ${signOut.forgets}."
        else "${signOut.unsent} changes are not on the server yet and are lost if you sign out now.",
        if (signOut.unsent == 0) "Sign out" else "Sign out and lose them", danger = true, onConfirm = { dismiss(); signOut.onSignOut() }, onDismiss = dismiss)

/** The periods every statistics page offers. */
val CurodavStatPeriods = listOf("week" to "Week", "month" to "Month", "year" to "Year", "all" to "All time")

/** An app's statistics page (Sound, Plack): its year-in-review card, the period chips, then the app's own numbers.
 *  Until [ready] it shows the loading line instead of an empty page. */
@Composable
fun CurodavStatisticsScreen(back: () -> Unit, recap: String, onRecap: () -> Unit, period: String, onPeriod: (String) -> Unit, ready: Boolean,
                            edgeToEdge: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(topBar = { CurodavTopBar("Statistics", onBack = back) }, contentWindowInsets = if (edgeToEdge) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Lg),
            verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            CurodavRecapCard(recap, onRecap)
            CurodavChoices("Period", CurodavStatPeriods, period, onPeriod)
            if (ready) content() else CurodavLoading(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl))
        }
    }
}

/** One row of a "top" list on a statistics page: the name, and its count or time at the end. */
@Composable
fun CurodavRankRow(name: String, value: String, onClick: (() -> Unit)? = null) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = CurodavSpacing.Sm)) {
        Text(name, Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
