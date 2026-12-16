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
            CurodavButton("Connect", { onConnect(org.curodav.sdk.serverAddress(url), token) }, enabled = token.isNotEmpty() && url.isNotBlank() && !connecting)
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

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
