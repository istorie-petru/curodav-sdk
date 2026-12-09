/** Settings and About. */
package org.curodav.purse

import org.curodav.design.CurodavSettingsScreen
import org.curodav.design.CurodavSignOut
import org.curodav.design.CurodavAboutScreen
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
    val unlock = rememberCurodavUnlock("Curodav Purse", "Confirm to change the lock")
    val widgets = remember { AppWidgetManager.getInstance(context) }
    CurodavSettingsScreen(model::back, { CurodavProfileRow(shell.connection) { shell.connection?.person() } }, settings.theme, { v -> model.settings.update { it.copy(theme = v) } },
        shell.connection?.baseUrl.orEmpty(), { model.show(Screen.About) }, CurodavSignOut("the server, the token and its copy of your money", state.waiting, model::disconnect),
        edgeToEdge = false) {
        CurodavSectionHeader("Privacy")
        CurodavSwitchRow("Lock with the screen lock", settings.lock, { on -> if (on) model.settings.update { it.copy(lock = true) } else unlock { model.settings.update { it.copy(lock = false) } } },
            if (hasScreenLock(context)) "Asked on opening and after half a minute away; screenshots are blocked" else "This phone has no screen lock yet")
        CurodavSwitchRow("Hide amounts in the widget", settings.hideInWidget, { on -> model.settings.update { it.copy(hideInWidget = on) }; refreshWidgets(context) })
        if (widgets.isRequestPinAppWidgetSupported) {
            CurodavSectionHeader("Home screen")
            CurodavValueRow("Add the add button", "One tap to a new entry") { widgets.requestPinAppWidget(ComponentName(context, AddWidgetReceiver::class.java), null, null) }
            CurodavValueRow("Add the month", "Spent and income this month") { widgets.requestPinAppWidget(ComponentName(context, MonthWidgetReceiver::class.java), null, null) }
        }
        CurodavSectionHeader("Your year")
        CurodavValueRow("Statistics", "Purse Receipts, your year in money") { model.show(Screen.Statistics) }
    }
}

@Composable
fun AboutScreen(shell: Shell, model: PurseViewModel) = CurodavAboutScreen(purseApp(), shell.connection?.baseUrl.orEmpty(), model::back, edgeToEdge = false)
