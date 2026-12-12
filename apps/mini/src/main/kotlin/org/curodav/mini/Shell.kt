package org.curodav.mini

import org.curodav.design.CurodavAppIdentity
import org.curodav.design.CurodavConnectScreen
import org.curodav.design.curodavSwipeTabs
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import org.curodav.design.AskForNotifications
import org.curodav.design.CurodavAction
import org.curodav.design.CurodavBottomBarSlot
import org.curodav.design.CurodavBrandMark
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavScanButton
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavStatusStrip
import org.curodav.mini.files.FilesApp
import org.curodav.mini.files.FilesViewModel
import org.curodav.mini.notes.NoteRow
import org.curodav.mini.notes.NotesApp
import org.curodav.mini.notes.NotesViewModel
import org.curodav.mini.notes.ordinary
import org.curodav.mini.tasks.TasksApp
import org.curodav.mini.tasks.TasksViewModel
import org.curodav.sdk.Connection
import org.curodav.sdk.Pairing
import org.curodav.mini.files.Tab as FileTab
import org.curodav.mini.notes.Screen as NoteScreen
import org.curodav.mini.notes.Tab as NoteTab
import org.curodav.mini.tasks.Tab as TaskTab

@Composable
fun miniApp() = CurodavAppIdentity("Mini", colorResource(R.color.ic_launcher_background), painterResource(R.drawable.ic_launcher_foreground),
    "Kotlin, Jetpack Compose, Material 3 and Ktor (Apache 2.0), Tiptap, ProseMirror and Prism (MIT)")

@Composable
fun ConnectScreen(state: MiniState, connect: (Connection) -> Unit) {
    val context = LocalContext.current
    CurodavConnectScreen(miniApp(), state.connecting, state.message, if (BuildConfig.DEBUG) "http://10.0.2.2:8464" else "https://",
        { text -> Pairing.read(context, text)?.also(connect) != null }, { url, token -> connect(Connection(url, token)) })
}

@Composable
fun MiniApp(state: MiniState, mini: MiniViewModel, tasks: TasksViewModel, notes: NotesViewModel, files: FilesViewModel, contacts: org.curodav.mini.contacts.ContactsViewModel) {
    val agenda by tasks.state.collectAsState()
    androidx.compose.runtime.LaunchedEffect(agenda.data.events) { contacts.eventsRead(agenda.data.events) }
    AskForNotifications()
    val taskState by tasks.state.collectAsState()
    val noteState by notes.state.collectAsState()
    val fileState by files.state.collectAsState()
    val fileSettings by files.settings.collectAsState()
    val snapshot by notes.store.snapshot.collectAsState()
    // Back from another part's first screen leads to Today; each part handles its own screens before this.
    BackHandler(enabled = state.place != Place.Today) { mini.go(Place.Today); tasks.tab(TaskTab.Agenda) }

    fun go(place: Place) {
        when (place) {
            Place.Today -> tasks.tab(TaskTab.Agenda)
            Place.Tasks -> tasks.tab(TaskTab.Tasks)
            Place.Notes -> notes.tab(NoteTab.Explore)
            Place.Files -> files.selectTab(FileTab.Explore)
            Place.More -> Unit
        }
        mini.go(place)
    }

    // Notes and the tasks wait on the phone; they are counted when they cannot go.
    val offline = taskState.offline || noteState.offline || fileState.offline
    val waiting = if (!offline) 0 else taskState.pending.size + remember(snapshot) { snapshot.unsent().size + snapshot.edits.size }
    var atRoot by remember { mutableStateOf(true) } // the bar knows whether its part shows a first screen
    // Wide screens: a rail on the left instead of the bottom bar (design-system Adaptive.kt).
    val wide = org.curodav.design.curodavWide()
    val places = listOf(Place.Today to (Icons.Filled.Today to Icons.Outlined.Today), Place.Tasks to (Icons.Filled.CheckCircle to Icons.Outlined.CheckCircle),
        Place.Notes to (Icons.Filled.Description to Icons.Outlined.Description), Place.Files to (Icons.Filled.Folder to Icons.Outlined.Folder),
        Place.More to (Icons.Filled.Menu to Icons.Filled.Menu))
    val bar: @Composable (Boolean, Boolean, Boolean) -> Unit = { root, partOffline, syncing ->
        SideEffect { atRoot = root }
        val away = partOffline || waiting > 0
        Column(if (root || !away) Modifier else Modifier.navigationBarsPadding()) {
            CurodavStatusStrip(partOffline, syncing = syncing, waiting = waiting, offlineText = "Offline, showing what this phone saved",
                onRetry = { tasks.refresh(); notes.refresh(); files.refresh() })
            if (!wide) CurodavBottomBarSlot(root) {
                NavigationBar {
                    listOf(Place.Today to (Icons.Filled.Today to Icons.Outlined.Today), Place.Tasks to (Icons.Filled.CheckCircle to Icons.Outlined.CheckCircle),
                        Place.Notes to (Icons.Filled.Description to Icons.Outlined.Description), Place.Files to (Icons.Filled.Folder to Icons.Outlined.Folder),
                        Place.More to (Icons.Filled.Menu to Icons.Filled.Menu)).forEach { (place, icons) ->
                        NavigationBarItem(state.place == place, { go(place) }, { Icon(if (state.place == place) icons.first else icons.second, null) }, label = { Text(place.name) })
                    }
                }
            }
        }
    }

    var review by rememberSaveable { mutableStateOf(false) }
    val saved = rememberSaveableStateHolder()
    org.curodav.design.CurodavRailFrame(wide, {
        org.curodav.design.CurodavRail(places.map { (place, icons) -> org.curodav.design.CurodavNavItem(place.name, icons.second, icons.first) }, state.place.ordinal) { go(Place.entries[it]) }
    }) {
    Box(Modifier.fillMaxSize().curodavSwipeTabs(state.place.ordinal, Place.entries.size, atRoot) { go(Place.entries[it]) }) {
    saved.SaveableStateProvider(state.place.name) {
        when (state.place) {
            Place.Today, Place.Tasks -> TasksApp(taskState, tasks, bar) {
                val recent = snapshot.ordinary().sortedByDescending { it.meta.updated_at }.take(3)
                if (recent.isNotEmpty()) {
                    item(key = "notes-head") { CurodavSectionHeader("Recent notes") }
                    items(recent, key = { "note-${it.uid}" }) { note ->
                        NoteRow(note, snapshot, notes, onClick = { mini.go(Place.Notes); notes.tab(NoteTab.Explore); notes.show(NoteScreen.Editor(note.uid)) })
                    }
                }
            }
            // Notes are files in Collections/Notes: each part leads to the other at the same place.
            Place.Notes -> NotesApp(noteState, notes, bar) { path -> mini.go(Place.Files); files.openFolder(path) }
            Place.Files -> FilesApp(fileState, fileSettings, files, bar) { item ->
                val note = org.curodav.mini.notes.data.Paths.noteAt(item.path, snapshot.notes.values.map { it.meta })
                if (note != null) { mini.go(Place.Notes); notes.tab(NoteTab.Explore); notes.show(NoteScreen.Editor(note.uid)) }
                note != null
            }
            Place.More -> MoreApp(state, mini, tasks, notes, files, contacts, bar) { review = true }
        }
    }
    }
    }

    val connection = state.connection
    if (review && connection != null) MiniReview(connection, taskState.tasks, taskState.events, taskState.data.habits, snapshot.notes.values) { review = false }

    state.incoming?.let { incoming ->
        CurodavSheet("Shared with Curodav", { mini.receive(null) }) {
            fun done(place: Place) { mini.receive(null); mini.go(place) }
            if (incoming.text.isNotBlank() || incoming.pictures) CurodavAction("Put in a note", Icons.Filled.Description) {
                val pictures = if (incoming.pictures) incoming.files.take(20) else emptyList()
                done(Place.Notes); notes.receive(org.curodav.mini.notes.Shared(incoming.text, pictures))
            }
            if (incoming.text.isNotBlank() && incoming.files.isEmpty()) CurodavAction("Make a task", Icons.Filled.CheckCircle) {
                done(Place.Tasks); tasks.tab(TaskTab.Tasks); tasks.add(incoming.text.replace('\n', ' ').take(500))
            }
            if (incoming.files.isNotEmpty()) CurodavAction("Save in Files", Icons.Filled.Folder) { done(Place.Files); files.share(incoming.files) }
        }
    }
}
