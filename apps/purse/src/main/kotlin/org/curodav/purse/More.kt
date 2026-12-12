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
import org.curodav.design.CurodavSettingsPage
import org.curodav.design.CurodavSettingsSection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Widgets
import org.curodav.sdk.person

/** Signing out of Purse, for Settings and the avatar menu. */
fun purseSignOut(state: PurseState, model: PurseViewModel) = CurodavSignOut("the server, the token and its copy of your money", state.waiting, model::disconnect)

@Composable
fun SettingsScreen(shell: Shell, state: PurseState, model: PurseViewModel) {
    val settings by model.settings.flow.collectAsState()
    val context = LocalContext.current
    val unlock = rememberCurodavUnlock("Curodav Purse", "Confirm to change the lock")
    val widgets = remember { AppWidgetManager.getInstance(context) }
    val pages = if (!widgets.isRequestPinAppWidgetSupported) emptyList() else listOf(
        CurodavSettingsPage("Widgets", Icons.Outlined.Widgets, "Add button and month on the home screen") {
            CurodavValueRow("Add the add button", "One tap to a new entry") { widgets.requestPinAppWidget(ComponentName(context, AddWidgetReceiver::class.java), null, null) }
            CurodavValueRow("Add the month", "Spent and income this month") { widgets.requestPinAppWidget(ComponentName(context, MonthWidgetReceiver::class.java), null, null) }
        })
    CurodavSettingsScreen(model::back, purseApp(), shell.connection, settings.theme, { v -> model.settings.update { it.copy(theme = v) } }, purseSignOut(state, model),
        pages = pages,
        sync = CurodavSettingsSection(if (state.waiting == 0) "Everything is on the server" else "${state.waiting} entries waiting") {
            CurodavValueRow("Entries waiting", if (state.waiting == 0) "None" else "${state.waiting} not yet on the server") {}
        },
        privacy = CurodavSettingsSection(listOfNotNull(if (settings.lock) "Locked" else null, if (settings.hideInWidget) "amounts hidden in the widget" else null).joinToString(", ")) {
            CurodavSectionHeader("Purse")
            CurodavSwitchRow("Lock with the screen lock", settings.lock, { on -> if (on) model.settings.update { it.copy(lock = true) } else unlock { model.settings.update { it.copy(lock = false) } } },
                if (hasScreenLock(context)) "Asked on opening and after half a minute away; screenshots are blocked" else "This phone has no screen lock yet")
            CurodavSwitchRow("Hide amounts in the widget", settings.hideInWidget, { on -> model.settings.update { it.copy(hideInWidget = on) }; refreshWidgets(context) })
        }, edgeToEdge = false)
}

@Composable
fun AboutScreen(shell: Shell, model: PurseViewModel) = CurodavAboutScreen(purseApp(), shell.connection?.baseUrl.orEmpty(), model::back, edgeToEdge = false)
