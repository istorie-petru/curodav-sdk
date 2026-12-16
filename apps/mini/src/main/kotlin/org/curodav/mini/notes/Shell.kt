package org.curodav.mini.notes

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import org.curodav.design.CurodavScreens
import org.curodav.design.CurodavStatusStrip
import org.curodav.design.CurodavAlertHost
import org.curodav.design.rememberCurodavAlerts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import org.curodav.design.CurodavBottomBarSlot
import org.curodav.design.CurodavAction
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavChoices
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavListRow
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTabTopBar
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow
import org.curodav.design.ThemeMode
import org.curodav.design.CurodavScanButton
import org.curodav.sdk.Connection
import org.curodav.sdk.pairingConnection

/** A screen's place among the others: a note keeps one whether it is read or written, any other screen is its whole self. */
internal fun screenKey(screens: List<Screen>): String = "${screens.size}:" + when (val screen = screens.last()) {
    is Screen.Editor -> "editor:${screen.uid}"
    else -> screen.toString()
}

@Composable
fun NotesApp(state: UiState, model: NotesViewModel, bar: @Composable (root: Boolean, offline: Boolean, syncing: Boolean) -> Unit, showInFiles: (String) -> Unit = {}) {
    val snapshot by model.store.snapshot.collectAsState()
    val library = remember(snapshot.library, snapshot.edits) { org.curodav.mini.notes.data.NoteStore.overlay(snapshot) }
    val alerts = rememberCurodavAlerts()
    LaunchedEffect(state.message) { state.message?.let { model.clearMessage(); alerts.show(it) } }
    org.curodav.design.CurodavBackHandler(enabled = state.screens.isNotEmpty() || state.tab != Tab.Explore) { model.back() }
    val saved = rememberSaveableStateHolder()
    val screen = state.screens.lastOrNull()
    Scaffold(
        snackbarHost = { CurodavAlertHost(alerts) }, contentWindowInsets = WindowInsets(0),
        bottomBar = { bar(screen == null, state.offline, state.syncing) },
    ) { pad ->
        CurodavScreens(state.tab to state.screens, { it.second.size }, { (tab, screens) -> if (screens.isEmpty()) tab else screenKey(screens) },
            Modifier.padding(pad).fillMaxSize()) { (tab, screens) ->
            val screen = screens.lastOrNull()
            if (screen == null) saved.SaveableStateProvider(tab.name) {
                val chips: @Composable () -> Unit = {
                    listOf(Tab.Explore to "All", Tab.Journal to "Journal", Tab.Citations to "Citations", Tab.Entries to "Entries").forEach { (part, name) ->
                        org.curodav.design.CurodavChip(name, tab == part || part == Tab.Explore && tab == Tab.Notes) { model.tab(part) }
                    }
                    // Spaces are a menu now, not a wall of tiles; a space missing from the server's list still shows.
                    val spaces = remember(snapshot.index.spaces, snapshot.notes) {
                        val named = snapshot.index.spaces.map { it.name }
                        named + snapshot.ordinary().map { it.meta.space }.filter { s -> s.isNotEmpty() && named.none { it.equals(s, ignoreCase = true) } }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
                    }
                    org.curodav.design.CurodavMenuChip("Space", spaces.map { name -> name to { model.show(Screen.Folder(name)) } } +
                        listOf("Unfiled" to { model.show(Screen.Folder("")) }, "Show in Files" to { showInFiles(org.curodav.mini.notes.data.Paths.ROOT) }))
                }
                when (tab) {
                    Tab.Explore -> ExploreTab(state, snapshot, model, chips)
                    Tab.Journal -> JournalTab(snapshot, model, chips)
                    Tab.Notes -> LibraryTab(0, snapshot, library, model, chips)
                    Tab.Citations -> LibraryTab(1, snapshot, library, model, chips)
                    Tab.Entries -> LibraryTab(2, snapshot, library, model, chips)
                }
            } else saved.SaveableStateProvider("${screens.size}:$screen") {
                when (screen) {
                    is Screen.Editor -> androidx.compose.runtime.key(screen.uid) { NoteScreen(screen, state, snapshot, library, model) }
                    is Screen.Folder -> FolderScreen(screen, snapshot, model, showInFiles)
                    is Screen.SourceView -> SourceScreen(screen.uid, state, snapshot, library, model)
                    is Screen.SourceEdit -> SourceEditor(screen.uid, library, model)
                    is Screen.EntryView -> EntryScreen(screen.uid, snapshot, library, model)
                    is Screen.EntryEdit -> EntryEditor(screen.uid, library, model)
                    Screen.Templates -> TemplatesScreen(snapshot, model)
                }
            }
        }
    }
    state.creating?.let { (space, tag) -> NewNoteSheet(space, tag, snapshot, model) }
    state.shared?.let { ShareSheet(it, snapshot, model) }
}

@Composable
fun TemplatesScreen(snapshot: org.curodav.mini.notes.data.Snapshot, model: NotesViewModel) {
    val templates = snapshot.notes.values.filter { it.meta.template }.sortedBy { it.meta.title.lowercase() }
    Scaffold(topBar = { CurodavTopBar("Templates", onBack = model::back) }) { pad ->
        if (templates.isEmpty()) CurodavEmpty("No templates. They are made in the web app.", Modifier.padding(pad).fillMaxSize())
        else LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            items(templates, key = { it.uid }) { t ->
                CurodavListRow(t.meta.title, Icons.Filled.Description, subtitle = "Start a note from this", onClick = {
                    val uid = model.createNote(t.meta.title, t.uid, model.settings.flow.value.defaultTag, "")
                    model.show(Screen.Editor(uid, editing = true))
                })
            }
        }
    }
}

/** The writing and storage rows of the app's settings. */
@Composable
fun NotesSettings(model: NotesViewModel) {
    val snapshot by model.store.snapshot.collectAsState()
    val settings by model.settings.flow.collectAsState()
    val context = LocalContext.current
    var pick by remember { mutableStateOf<String?>(null) }
    fun reschedule() = ReminderWorker.schedule(context)
    val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    val used = remember(snapshot.notes) { (Notes.pictures(context).walkTopDown() + File(context.filesDir, "notebook").walkTopDown()).filter { it.isFile }.sumOf { it.length() } }
    CurodavSectionHeader("Writing")
    CurodavValueRow("Tag for new notes", settings.defaultTag.ifEmpty { "None" }) { pick = "tag" }
    CurodavSwitchRow("Weekly journal reminder", settings.reminder, { v -> model.settings.update { it.copy(reminder = v) }; reschedule() }, "Only when the week's page is empty")
    if (settings.reminder) {
        CurodavValueRow("Day", days[settings.reminderDay - 1]) { pick = "day" }
        CurodavValueRow("Time", "%02d:00".format(settings.reminderHour)) { pick = "hour" }
    }
    CurodavSectionHeader("On this phone")
    CurodavSwitchRow("Download pictures on mobile data", settings.picturesOnMobile, { v -> model.settings.update { it.copy(picturesOnMobile = v) } }, "Off: only on Wi-Fi")
    CurodavValueRow("Storage used", Formatter.formatShortFileSize(context, used)) {}
    when (pick) {
        "day" -> CurodavChoiceDialog("Day", days.mapIndexed { i, d -> (i + 1) to d }, settings.reminderDay, { v -> model.settings.update { it.copy(reminderDay = v) }; reschedule() }, { pick = null })
        "hour" -> CurodavSheet("Time", { pick = null }) { CurodavChoices("", (7..23).map { it to "%02d:00".format(it) }, settings.reminderHour) { v -> model.settings.update { it.copy(reminderHour = v) }; reschedule(); pick = null } }
        "tag" -> CurodavSheet("Tag for new notes", { pick = null }) {
            CurodavAction("None") { model.settings.update { it.copy(defaultTag = "") }; pick = null }
            snapshot.index.spaces.forEach { s -> CurodavChoices(s.name, s.tags.map { it to it }, settings.defaultTag) { t -> model.settings.update { it.copy(defaultTag = t) }; pick = null } }
        }
    }
}

