package org.curodav.mini

import org.curodav.design.CurodavAppMark
import org.curodav.design.CurodavSettingsScreen
import org.curodav.design.CurodavSettingsPage
import org.curodav.design.CurodavSettingsSection
import org.curodav.design.CurodavSignOut
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhoneAndroid
import org.curodav.design.CurodavAboutScreen
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.foundation.layout.statusBarsPadding
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.curodav.design.AlertKind
import org.curodav.design.CurodavAlert
import org.curodav.design.CurodavAlertHost
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTabTopBar
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow
import org.curodav.design.ThemeMode
import org.curodav.design.rememberCurodavAlerts
import org.curodav.mini.contacts.ContactsScreen
import org.curodav.mini.contacts.ContactsViewModel
import org.curodav.mini.contacts.PhoneSettings
import org.curodav.mini.files.FilesSettings
import org.curodav.mini.files.FilesViewModel
import org.curodav.mini.files.TrashScreen
import org.curodav.mini.notes.NotesSettings
import org.curodav.mini.notes.NotesViewModel
import org.curodav.mini.tasks.TasksSettings
import org.curodav.mini.tasks.TasksViewModel
import org.curodav.mini.tasks.data.Op
import org.curodav.mini.notes.Screen as NoteScreen
import org.curodav.design.CurodavProfileRow
import org.curodav.sdk.person

/** More and the screens under it. */
@Composable
fun MoreApp(state: MiniState, mini: MiniViewModel, tasks: TasksViewModel, notes: NotesViewModel, files: FilesViewModel, contacts: ContactsViewModel,
            bar: @Composable (root: Boolean, offline: Boolean, syncing: Boolean) -> Unit, review: () -> Unit) {
    val taskState by tasks.state.collectAsState()
    val noteState by notes.state.collectAsState()
    val fileState by files.state.collectAsState()
    val contactState by contacts.state.collectAsState()
    val alerts = rememberCurodavAlerts()
    LaunchedEffect(contactState.message) { contactState.message?.let { contacts.clearMessage(); alerts.show(CurodavAlert(it, AlertKind.Info)) } }
    LaunchedEffect(state.message) { state.message?.let { mini.clearMessage(); alerts.show(it) } }
    LaunchedEffect(fileState.message) { fileState.message?.let { files.clearMessage(); alerts.show(CurodavAlert(it, AlertKind.Info)) } }
    BackHandler(enabled = state.page != null && state.page != MorePage.Contacts) { mini.open(null) }
    val back = { mini.open(null) }
    Scaffold(
        snackbarHost = { CurodavAlertHost(alerts) }, contentWindowInsets = WindowInsets(0),
        bottomBar = { bar(state.page == null, taskState.offline || noteState.offline, taskState.syncing || noteState.syncing) },
    ) { pad ->
        androidx.compose.foundation.layout.Box(Modifier.padding(pad).fillMaxSize()) {
            when (state.page) {
                null -> MoreList(state, mini, tasks, notes, files, contacts, review)
                MorePage.Contacts -> ContactsScreen(contacts, back)
                MorePage.Trash -> TrashScreen(fileState, files, back)
                MorePage.Changes -> ChangesScreen(mini, tasks, notes, files, contacts, back)
                MorePage.Settings -> SettingsScreen(state, mini, tasks, notes, files, contacts, back)
                MorePage.Statistics -> org.curodav.design.CurodavStatisticsPage("Your Mini Rundown ${java.time.LocalDate.now().year}", { mini.open(MorePage.Settings) }, review)
                MorePage.About -> AboutScreen(state, back)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreList(state: MiniState, mini: MiniViewModel, tasks: TasksViewModel, notes: NotesViewModel, files: FilesViewModel, contacts: ContactsViewModel, review: () -> Unit) {
    val contactState by contacts.state.collectAsState()
    val context = LocalContext.current
    val taskState by tasks.state.collectAsState()
    val snapshot by notes.store.snapshot.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val fileState by files.state.collectAsState()
    val waiting = taskState.pending.map { it.title.ifBlank { "A task" } } + fileState.queued.map { it.title } + snapshot.unsent().map { it.meta.title.ifBlank { "Untitled" } } + snapshot.edits.map { "a change to ${it.kind}" } + contactState.data.ops.map { it.title.ifBlank { "A contact" } }
    val read = taskState.server.read
    Scaffold(contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally) {
                CurodavAppMark(miniApp())
                Text("Curodav Mini", Modifier.padding(top = CurodavSpacing.Lg), style = MaterialTheme.typography.headlineMedium)
                if (read > 0) Text("Calendar read ${Instant.ofEpochMilli(read).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM, HH:mm"))}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            @Composable
            fun row(title: String, text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, open: () -> Unit) =
                ListItem(headlineContent = { Text(title) }, supportingContent = { Text(text) }, leadingContent = { Icon(icon, null) }, modifier = Modifier.clickable(onClick = open))
            row("Contacts", "${contactState.list.size} people", Icons.Filled.Person) { mini.open(MorePage.Contacts) }
            row("Trash", "Deleted files", Icons.Filled.DeleteOutline) { files.loadTrash(); mini.open(MorePage.Trash) }
            row("Changes waiting", if (waiting.isEmpty()) "None" else "${waiting.size} not yet on the server", Icons.Filled.Sync) { mini.open(MorePage.Changes) }
            row("Note templates", "Start a note from one", Icons.Filled.ContentCopy) { mini.go(Place.Notes); notes.show(NoteScreen.Templates) }
            row("Notifications", "Events, tasks, habits, journal", Icons.Filled.Notifications) {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
            row("Settings", "Theme, calendar, notes, files", Icons.Filled.Settings) { mini.open(MorePage.Settings) }
            row("About", "Version, licence", Icons.Filled.Info) { mini.open(MorePage.About) }
            row("Sign out", state.connection?.baseUrl.orEmpty(), Icons.AutoMirrored.Filled.Logout) { confirm = true }
        }
    }
    if (confirm) CurodavConfirmDialog("Sign out?", if (waiting.isEmpty()) "This phone forgets the server, the token and its copy of your data."
        else "Not yet on the server, and lost if you sign out now:\n\n${waiting.take(10).joinToString("\n")}\n\nConnect to the server first to send them.",
        if (waiting.isEmpty()) "Sign out" else "Sign out and lose them", danger = true, onConfirm = {
            confirm = false
            tasks.disconnect(); contacts.disconnect(); files.removeAllSaved(); files.disconnect(); notes.disconnect(); mini.disconnected()
        }, onDismiss = { confirm = false })
}

/** Everything made or changed on this phone that the server does not have yet. */
@Composable
private fun ChangesScreen(mini: MiniViewModel, tasks: TasksViewModel, notes: NotesViewModel, files: FilesViewModel, contacts: ContactsViewModel, back: () -> Unit) {
    val contactState by contacts.state.collectAsState()
    val taskState by tasks.state.collectAsState()
    val fileState by files.state.collectAsState()
    val snapshot by notes.store.snapshot.collectAsState()
    val unsent = snapshot.unsent()
    Scaffold(topBar = { CurodavTopBar("Changes waiting", onBack = back) }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            if (contactState.data.ops.isEmpty() && taskState.pending.isEmpty() && fileState.queued.isEmpty() && unsent.isEmpty() && snapshot.edits.isEmpty()) {
                CurodavEmpty("Everything is on the server", Modifier.fillMaxWidth())
                return@Column
            }
            CurodavButton("Send now", { tasks.refresh(); notes.refresh(); files.refreshAll(); contacts.refresh() }, Modifier.padding(horizontal = CurodavSpacing.Lg))
            if (fileState.queued.isNotEmpty()) {
                CurodavSectionHeader("Files")
                fileState.queued.forEach { op ->
                    ListItem(headlineContent = { Text(op.title) }, supportingContent = {
                        Column {
                            Text(op.problem.ifEmpty { "Will be sent" }, color = if (op.problem.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                            Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                                if (op.problem.isNotEmpty() && !op.problem.startsWith("No longer")) TextButton({ files.retryWaiting(op.id) }) { Text("Try again") }
                                TextButton({ files.discardWaiting(op.id) }) { Text("Discard") }
                            }
                        }
                    })
                }
            }
            if (contactState.data.ops.isNotEmpty()) CurodavSectionHeader("Contacts")
            contactState.data.ops.forEach { op ->
                ListItem(headlineContent = { Text(op.title.ifBlank { "A contact" }) }, supportingContent = {
                    Column {
                        Text(op.problem.ifEmpty { "${op.kind.replaceFirstChar { it.uppercase() }}, will be sent" }, color = if (op.problem.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                            if (op.problem.isNotEmpty() && !op.problem.startsWith("No longer")) TextButton({ contacts.retry(op.id) }) { Text("Try again") }
                            TextButton({ contacts.discard(op.id) }) { Text("Discard") }
                        }
                    }
                })
            }
            if (taskState.pending.isNotEmpty()) CurodavSectionHeader("Tasks, events and habits")
            taskState.pending.forEach { op ->
                val what = when (op.kind) { Op.NEW -> "New task"; Op.DAY -> "Habit, ${op.date}"; Op.EVENT_NEW -> "New event"; Op.EVENT_CHANGE -> "Event changed"; Op.EVENT_DELETE -> "Event deleted"; else -> "Task changed" }
                ListItem(headlineContent = { Text(op.title.ifBlank { what }) }, supportingContent = {
                    Column {
                        Text(op.problem.ifEmpty { "$what, will be sent" }, color = if (op.problem.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                            // Only a change to a task that is still there can be forced over the server's version.
                            if (op.problem.isNotEmpty() && !op.problem.startsWith("No longer")) TextButton({ tasks.useMine(op.id) }) { Text(if (op.kind == Op.CHANGE || op.kind == Op.EVENT_CHANGE) "Use mine" else "Try again") }
                            TextButton({ tasks.discard(op.id) }) { Text("Discard") }
                        }
                    }
                })
            }
            if (unsent.isNotEmpty() || snapshot.edits.isNotEmpty()) CurodavSectionHeader("Notes and library")
            unsent.forEach { n ->
                ListItem(headlineContent = { Text(n.meta.title.ifBlank { "Untitled" }) }, supportingContent = { Text(n.problem.ifEmpty { "Will be sent" }) },
                    modifier = Modifier.clickable { mini.go(Place.Notes); notes.show(NoteScreen.Editor(n.uid)) })
            }
            snapshot.edits.forEach { e ->
                ListItem(headlineContent = { Text(e.fields["title"]?.toString()?.trim('"') ?: e.fields["name"]?.toString()?.trim('"') ?: e.kind) },
                    supportingContent = { Text(e.problem.ifEmpty { "Will be sent" }) },
                    modifier = Modifier.clickable { mini.go(Place.Notes); notes.show(if (e.kind == "source") NoteScreen.SourceView(e.uid) else NoteScreen.EntryView(e.uid)) })
            }
        }
    }
}

/** Everything this phone made that the server does not have yet, by name; signing out loses it. */
@Composable
internal fun miniWaiting(tasks: TasksViewModel, notes: NotesViewModel, files: FilesViewModel, contacts: ContactsViewModel): List<String> {
    val contactState by contacts.state.collectAsState()
    val taskState by tasks.state.collectAsState()
    val snapshot by notes.store.snapshot.collectAsState()
    val fileState by files.state.collectAsState()
    return taskState.pending.map { it.title.ifBlank { "A task" } } + fileState.queued.map { it.title } + snapshot.unsent().map { it.meta.title.ifBlank { "Untitled" } } +
        snapshot.edits.map { "a change to ${it.kind}" } + contactState.data.ops.map { it.title.ifBlank { "A contact" } }
}

/** Signing out of Mini, for Settings and the avatar menu. */
internal fun miniSignOut(mini: MiniViewModel, tasks: TasksViewModel, notes: NotesViewModel, files: FilesViewModel, contacts: ContactsViewModel, unsent: Int) =
    CurodavSignOut("the server, the token and its copy of your data", unsent) {
        tasks.disconnect(); contacts.disconnect(); files.removeAllSaved(); files.disconnect(); notes.disconnect(); mini.disconnected()
    }

@Composable
private fun SettingsScreen(state: MiniState, mini: MiniViewModel, tasks: TasksViewModel, notes: NotesViewModel, files: FilesViewModel, contacts: ContactsViewModel, back: () -> Unit) {
    val appearance by mini.appearance.flow.collectAsState()
    val waiting = miniWaiting(tasks, notes, files, contacts)
    val pages = listOf(
        CurodavSettingsPage("Calendar and reminders", Icons.Outlined.Event, "Week start, agenda, reminders") { TasksSettings(tasks) },
        CurodavSettingsPage("Notes", Icons.Outlined.Description, "Tag for new notes, journal reminder, pictures") { NotesSettings(notes) },
        CurodavSettingsPage("Files", Icons.Outlined.Folder, "Order, view, files saved on this phone") { FilesSettings(files) },
        CurodavSettingsPage("Contacts and calendar in Android", Icons.Outlined.PhoneAndroid, "Your contacts and events in the phone's own apps") { PhoneSettings(contacts) },
    )
    CurodavSettingsScreen(back, miniApp(), state.connection, appearance.theme, { v -> mini.appearance.update { it.copy(theme = v) } },
        miniSignOut(mini, tasks, notes, files, contacts, waiting.size), pages = pages, dynamicColor = appearance.dynamicColor,
        onDynamicColor = { v -> mini.appearance.update { it.copy(dynamicColor = v) } },
        sync = CurodavSettingsSection(if (waiting.isEmpty()) "Everything is on the server" else "${waiting.size} changes waiting") {
            CurodavValueRow("Changes waiting", if (waiting.isEmpty()) "None" else "${waiting.size} not yet on the server") { mini.open(MorePage.Changes) }
            CurodavValueRow("Send and read again now", "Tasks, notes, files and contacts") { tasks.refresh(); notes.refresh(); files.refreshAll(); contacts.refresh() }
        })
}

@Composable
private fun AboutScreen(state: MiniState, back: () -> Unit) = CurodavAboutScreen(miniApp(), state.connection?.baseUrl.orEmpty(), back)
