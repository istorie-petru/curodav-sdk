/** Settings and About. */
package org.curodav.feeds

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.time.format.DateTimeFormatter
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavProfileRow
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTimeDialog
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow
import org.curodav.design.ThemeMode
import org.curodav.sdk.person

@Composable
fun SettingsScreen(shell: Shell, model: FeedsViewModel) {
    val settings by model.settings.flow.collectAsState()
    val state by model.state.collectAsState()
    val plan = settings.plan
    var theme by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableStateOf(false) }
    val clock = DateTimeFormatter.ofPattern("HH:mm")
    Scaffold(topBar = { CurodavTopBar("Settings", onBack = model::back) }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            CurodavProfileRow(shell.connection) { shell.connection?.person() }
            CurodavSectionHeader("Digest")
            CurodavSwitchRow("Quiet digest", plan.on, { on -> model.settings.update { it.copy(plan = it.plan.copy(on = on)) } },
                "One notification in the morning and one in the evening. Only high-importance feeds; medium ones when there are none; low never")
            CurodavValueRow("Morning", plan.morning.format(clock)) { time = "morning" }
            CurodavValueRow("Evening", plan.evening.format(clock)) { time = "evening" }
            CurodavValueRow("Articles in a digest", "${plan.count}") { count = true }
            CurodavSectionHeader("App")
            CurodavValueRow("Appearance", settings.theme.name) { theme = true }
            CurodavValueRow("Server", shell.connection?.baseUrl.orEmpty()) {}
            CurodavValueRow("About", "Version and licence") { model.push(Screen.About) }
            CurodavValueRow("Sign out", "Forget the server and the copy on this phone") { leaving = true }
        }
    }
    if (theme) CurodavChoiceDialog("Appearance", ThemeMode.entries.map { it to it.name }, settings.theme, { v -> model.settings.update { it.copy(theme = v) } }, { theme = false })
    if (count) CurodavChoiceDialog("Articles in a digest", (1..5).map { it to "$it" }, plan.count, { v -> model.settings.update { it.copy(plan = it.plan.copy(count = v)) } }, { count = false })
    time?.let { which ->
        CurodavTimeDialog(if (which == "morning") plan.morning else plan.evening, { t -> model.settings.update { it.copy(plan = if (which == "morning") it.plan.copy(morning = t) else it.plan.copy(evening = t)) } }, { time = null })
    }
    if (leaving) CurodavConfirmDialog("Sign out?", if (state.waiting == 0) "This phone forgets the server, the token and its copy of your articles."
        else "${state.waiting} changes are not on the server yet and are lost if you sign out now.", "Sign out", danger = true,
        onConfirm = { leaving = false; model.disconnect() }, onDismiss = { leaving = false })
}

@Composable
fun AboutScreen(shell: Shell, model: FeedsViewModel) {
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    @Composable
    fun line(label: String, value: String, url: String? = null) =
        ListItem(headlineContent = { Text(label) }, supportingContent = { Text(value) }, modifier = if (url != null) Modifier.clickable { open(url) } else Modifier)
    Scaffold(topBar = { CurodavTopBar("About", onBack = model::back) }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally) {
                BrandMark()
                Text("Curodav Feeds", Modifier.padding(top = CurodavSpacing.Lg), style = MaterialTheme.typography.headlineMedium)
                Text("Version $version", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            line("Author", "István")
            line("Source code", "github.com/istorie-petru/curodav-sdk", "https://github.com/istorie-petru/curodav-sdk")
            line("Licence", "GNU Affero General Public License v3.0", "https://www.gnu.org/licenses/agpl-3.0.html")
            line("Server", shell.connection?.baseUrl.orEmpty())
        }
    }
}
