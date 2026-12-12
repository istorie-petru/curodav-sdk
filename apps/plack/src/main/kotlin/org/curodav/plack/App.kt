package org.curodav.plack

import org.curodav.design.curodavSwipeTabs
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import org.curodav.design.CurodavScreens
import org.curodav.design.CurodavStatusStrip
import org.curodav.design.CurodavAlertHost
import org.curodav.design.CurodavAlert
import org.curodav.design.AlertKind
import org.curodav.design.rememberCurodavAlerts
import org.curodav.design.CurodavBottomBarSlot

@Composable
fun MediaApp(state: MediaState, model: MediaViewModel) {
    org.curodav.design.AskForNotifications()
    val alerts = rememberCurodavAlerts()
    LaunchedEffect(state.message) { state.message?.let { alerts.show(it); model.clearMessage() } }
    BackHandler(enabled = state.screens.isNotEmpty() || state.tab != Tab.Home) { model.back() }
    // Each tab keeps its scroll place while another screen is shown.
    val saved = rememberSaveableStateHolder()
    // Wide screens: a rail instead of the bottom bar, and an item opens in the right panel beside its list.
    val wide = org.curodav.design.curodavWide()
    val icons = mapOf(Tab.Home to (Icons.Filled.Home to Icons.Outlined.Home),
        Tab.Library to (Icons.AutoMirrored.Filled.LibraryBooks to Icons.AutoMirrored.Outlined.LibraryBooks),
        Tab.Tracking to (Icons.Filled.Checklist to Icons.Outlined.Checklist),
        Tab.More to (Icons.Filled.Menu to Icons.Filled.Menu))
    val panel = if (wide && state.screens.isNotEmpty() && state.screens.all { it is Screen.Item }) state.screens.last() as Screen.Item else null
    val stack = if (panel != null) emptyList() else state.screens
    Scaffold(
        snackbarHost = { CurodavAlertHost(alerts) },
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Column {
            Box(if (state.screens.isEmpty() || !state.offline) Modifier else Modifier.navigationBarsPadding()) {
                CurodavStatusStrip(state.offline, syncing = state.loading, onRetry = model::refresh)
            }
            CurodavBottomBarSlot(state.screens.isEmpty() && !wide) { NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(state.tab == tab, { model.tab(tab) }, { Icon(icons.getValue(tab).let { if (state.tab == tab) it.first else it.second }, null) }, label = { Text(tab.name) })
                }
            } }
            }
        },
    ) { pad ->
        org.curodav.design.CurodavRailFrame(wide, {
            org.curodav.design.CurodavRail(Tab.entries.map { org.curodav.design.CurodavNavItem(it.name, icons.getValue(it).second, icons.getValue(it).first) }, state.tab.ordinal) { model.tab(Tab.entries[it]) }
        }) {
        CurodavScreens(state.tab to stack, { it.second.size }, { (tab, screens) -> if (screens.isEmpty()) tab else "${screens.size}:${screens.last()}" },
            Modifier.padding(pad).fillMaxSize().curodavSwipeTabs(state.tab.ordinal, Tab.entries.size, state.screens.isEmpty()) { model.tab(Tab.entries[it]) },
            order = { it.first.ordinal }) { (tab, screens) ->
            when (val screen = screens.lastOrNull()) {
                null -> org.curodav.design.CurodavListDetail(panel?.let { p -> { ItemScreen(p.uid, state, model) } }) {
                    saved.SaveableStateProvider(tab.name) {
                        when (tab) {
                            Tab.Home -> HomeTab(state, model)
                            Tab.Library -> LibraryTab(state, model)
                            Tab.Tracking -> TrackingTab(state, model)
                            Tab.More -> MoreTab(state, model)
                        }
                    }
                }
                is Screen.Item -> ItemScreen(screen.uid, state, model)
                is Screen.Series -> SeriesScreen(screen.name, state, model)
                Screen.Add -> AddScreen(model)
                Screen.Statistics -> StatisticsScreen(state, model)
                Screen.Review -> PlackReview(state, model)
                Screen.Downloads -> DownloadsScreen(state, model)
                Screen.Settings -> SettingsScreen(state, model)
                Screen.About -> AboutScreen(state, model)
            }
        }
        }
    }
}
