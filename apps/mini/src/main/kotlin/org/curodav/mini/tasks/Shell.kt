package org.curodav.mini.tasks

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyListScope
import org.curodav.design.CurodavSegments
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavScreens
import org.curodav.design.CurodavStatusStrip
import org.curodav.design.CurodavAlertBar
import org.curodav.design.CurodavAlert
import org.curodav.design.AlertKind
import org.curodav.design.CurodavSwap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import org.curodav.design.CurodavBottomBarSlot
import org.curodav.design.CurodavBrandMark
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTabTopBar
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow
import org.curodav.design.ThemeMode
import org.curodav.design.CurodavScanButton

/** Today, Tasks and Habits, and the screens above them. `bar` is the app's bottom bar, shown at the root. */
@Composable
fun TasksApp(state: UiState, model: TasksViewModel, bar: @Composable (root: Boolean, offline: Boolean, syncing: Boolean) -> Unit, afterToday: LazyListScope.() -> Unit) {
    BackHandler(enabled = state.screens.isNotEmpty()) { model.back() }
    val saved = rememberSaveableStateHolder()
    val screen = state.screens.lastOrNull()
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = {
            // Notices time themselves in the view model; they wear the shared alert look.
            CurodavSwap(state.notice, key = { it?.id }) { notice ->
                if (notice != null) CurodavAlertBar(CurodavAlert(notice.text, if (notice.undo != null) AlertKind.Undo else AlertKind.Info, notice.undo?.let { "Undo" }),
                    onAction = { notice.undo?.invoke() }, onDismiss = model::dismiss)
            }
        },
        bottomBar = { bar(screen == null, state.offline, state.syncing || state.saving) },
    ) { pad ->
        CurodavScreens(state.tab to state.screens, { it.second.size }, { (tab, screens) -> if (screens.isEmpty()) tab else "${screens.size}:${screens.last()::class.simpleName}" },
            Modifier.padding(pad).fillMaxSize()) { (tab, screens) ->
            val screen = screens.lastOrNull()
            if (screen == null) saved.SaveableStateProvider(tab.name) {
                val switch: @Composable () -> Unit = {
                    Row(Modifier.padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                        listOf(Tab.Tasks to "Tasks", Tab.Habits to "Habits").forEach { (part, name) -> FilterChip(tab == part, { model.tab(part) }, { Text(name) }) }
                    }
                }
                when (tab) {
                    Tab.Agenda -> AgendaTab(state, model, afterToday)
                    Tab.Tasks -> TasksTab(state, model, switch)
                    Tab.Habits -> HabitsTab(state, model, switch)
                }
            } else androidx.compose.runtime.key(screens.size, screen) {
                when (screen) {
                    is Screen.Task -> TaskForm(screen, state, model)
                    is Screen.Event -> EventForm(screen, state, model)
                    is Screen.HabitDetail -> HabitScreen(screen.uid, state, model)
                }
            }
        }
    }
    state.adding?.let { QuickAddSheet(it, state, model) }
}

@Composable
fun NewButton(model: TasksViewModel) = ExtendedFloatingActionButton(onClick = { model.add() }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New") })

/** Used when an event has no reminder of its own. */
private val leads = listOf(0 to "At the start", 5 to "5 minutes", 10 to "10 minutes", 15 to "15 minutes", 30 to "30 minutes", 60 to "1 hour")

/** The calendar and reminder rows of the app's settings. */
@Composable
fun TasksSettings(model: TasksViewModel) {
    val settings by model.settings.flow.collectAsState()
    var pick by remember { mutableStateOf<String?>(null) }
    CurodavSectionHeader("Calendar")
    CurodavValueRow("Week starts on", if (settings.sundayFirst) "Sunday" else "Monday") { pick = "week" }
    CurodavValueRow("Agenda opens as", settings.defaultView.label) { pick = "view" }
    CurodavSectionHeader("Reminders")
    val context = androidx.compose.ui.platform.LocalContext.current
    var lead by remember { mutableStateOf(PhoneReminders.lead(context)) }
    CurodavValueRow("Before an event", leads.first { it.first == lead }.second) { pick = "lead" }
    Text("Which reminders come, the morning digest time and the quiet hours follow Settings on the web. Each kind can be silenced in the phone's notification settings.",
        Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (pick == "lead") CurodavChoiceDialog("Before an event", leads, lead, { v -> lead = v; PhoneReminders.setLead(context, v) }, { pick = null })
    when (pick) {
        "week" -> CurodavChoiceDialog("Week starts on", listOf(false to "Monday", true to "Sunday"), settings.sundayFirst, { v -> model.settings.update { it.copy(sundayFirst = v) } }, { pick = null })
        "view" -> CurodavChoiceDialog("Agenda opens as", AgendaView.entries.map { it to it.label }, settings.defaultView, { v -> model.settings.update { it.copy(defaultView = v) } }, { pick = null })
    }
}
