/** Settings and About. */
package org.curodav.purse

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow
import org.curodav.design.ThemeMode
import org.curodav.design.hasScreenLock
import org.curodav.design.rememberCurodavUnlock
import org.curodav.purse.data.PurseState
import org.curodav.design.CurodavProfileRow
import org.curodav.sdk.person

@Composable
fun SettingsScreen(shell: Shell, state: PurseState, model: PurseViewModel) {
    val settings by model.settings.flow.collectAsState()
    val context = LocalContext.current
    var theme by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val unlock = rememberCurodavUnlock("Curodav Purse", "Confirm to change the lock")
    val widgets = remember { AppWidgetManager.getInstance(context) }
    Scaffold(topBar = { CurodavTopBar("Settings", onBack = model::back) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            CurodavProfileRow(shell.connection) { shell.connection?.person() }
            CurodavSectionHeader("Privacy")
            CurodavSwitchRow("Lock with the screen lock", settings.lock, { on -> if (on) model.settings.update { it.copy(lock = true) } else unlock { model.settings.update { it.copy(lock = false) } } },
                if (hasScreenLock(context)) "Asked on opening and after half a minute away; screenshots are blocked" else "This phone has no screen lock yet")
            CurodavSwitchRow("Hide amounts in the widget", settings.hideInWidget, { on -> model.settings.update { it.copy(hideInWidget = on) }; refreshWidgets(context) })
            CurodavSwitchRow("Remind me of payments", settings.reminders, { on -> model.settings.update { it.copy(reminders = on) } }, "The day before a scheduled payment")
            if (widgets.isRequestPinAppWidgetSupported) {
                CurodavSectionHeader("Home screen")
                CurodavValueRow("Add the add button", "One tap to a new entry") { widgets.requestPinAppWidget(ComponentName(context, AddWidgetReceiver::class.java), null, null) }
                CurodavValueRow("Add the month", "Spent, income and the next payment") { widgets.requestPinAppWidget(ComponentName(context, MonthWidgetReceiver::class.java), null, null) }
            }
            CurodavSectionHeader("App")
            CurodavValueRow("Statistics", "Purse Receipts, your year in money") { model.show(Screen.Statistics) }
            CurodavValueRow("Appearance", settings.theme.name) { theme = true }
            CurodavValueRow("Server", shell.connection?.baseUrl.orEmpty()) {}
            CurodavValueRow("About", "Version and licence") { model.show(Screen.About) }
            CurodavValueRow("Sign out", "Forget the server and the copy on this phone") { leaving = true }
        }
    }
    if (theme) CurodavChoiceDialog("Appearance", ThemeMode.entries.map { it to it.name }, settings.theme, { v -> model.settings.update { it.copy(theme = v) } }, { theme = false })
    if (leaving) CurodavConfirmDialog("Sign out?", if (state.waiting == 0) "This phone forgets the server, the token and its copy of your money."
        else "${state.waiting} changes are not on the server yet and are lost if you sign out now.", "Sign out", danger = true,
        onConfirm = { leaving = false; model.disconnect() }, onDismiss = { leaving = false })
}

@Composable
fun AboutScreen(shell: Shell, model: PurseViewModel) {
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    @Composable
    fun line(label: String, value: String, url: String? = null) =
        ListItem(headlineContent = { Text(label) }, supportingContent = { Text(value) }, modifier = if (url != null) Modifier.clickable { open(url) } else Modifier)
    Scaffold(topBar = { CurodavTopBar("About", onBack = model::back) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally) {
                BrandMark()
                Text("Curodav Purse", Modifier.padding(top = CurodavSpacing.Lg), style = MaterialTheme.typography.headlineMedium)
                Text("Version $version", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            line("Author", "István")
            line("Source code", "github.com/istorie-petru/curodav-sdk", "https://github.com/istorie-petru/curodav-sdk")
            line("Licence", "GNU Affero General Public License v3.0", "https://www.gnu.org/licenses/agpl-3.0.html")
            line("Server", shell.connection?.baseUrl.orEmpty())
        }
    }
}
