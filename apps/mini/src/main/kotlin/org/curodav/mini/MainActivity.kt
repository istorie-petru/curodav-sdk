package org.curodav.mini

import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Sync
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import org.curodav.design.CurodavApp
import org.curodav.design.CurodavTheme
import org.curodav.design.ThemeMode
import org.curodav.mini.contacts.ContactsViewModel
import org.curodav.mini.files.FilesViewModel
import org.curodav.mini.notes.NotesViewModel
import org.curodav.mini.tasks.TasksViewModel
import org.curodav.sdk.Connection
import org.curodav.sdk.Pairing
import org.curodav.mini.notes.Screen as NoteScreen
import org.curodav.mini.notes.Tab as NoteTab
import org.curodav.mini.tasks.Screen as TaskScreen
import org.curodav.mini.tasks.Tab as TaskTab

class MainActivity : ComponentActivity() {
    private val mini: MiniViewModel by viewModels()
    private val tasks: TasksViewModel by viewModels()
    private val notes: NotesViewModel by viewModels()
    private val files: FilesViewModel by viewModels()
    private val contacts: ContactsViewModel by viewModels()

    private fun unsent() = tasks.state.value.pending.size + files.state.value.queued.size + contacts.state.value.data.ops.size +
        notes.store.snapshot.value.unsent().size + notes.store.snapshot.value.edits.size

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        org.curodav.design.CurodavAvatar.actions = org.curodav.design.CurodavAvatarActions({ mini.page(MorePage.Settings) }, { mini.page(MorePage.Statistics) }, {
            miniSignOut(mini, tasks, notes, files, contacts, unsent())
        }, app = "Mini", places = {
            val waiting = unsent()
            listOf(
                org.curodav.design.CurodavShortcut("Contacts", androidx.compose.material.icons.Icons.Outlined.Person, contacts.state.value.list.size.toString()) { mini.page(MorePage.Contacts) },
                org.curodav.design.CurodavShortcut("Templates", androidx.compose.material.icons.Icons.Outlined.ContentCopy) { mini.go(Place.Notes); notes.show(NoteScreen.Templates) },
                org.curodav.design.CurodavShortcut("Trash", androidx.compose.material.icons.Icons.Outlined.Delete) { files.loadTrash(); mini.page(MorePage.Trash) },
                org.curodav.design.CurodavShortcut("Waiting", androidx.compose.material.icons.Icons.Outlined.Sync, waiting.toString()) { mini.page(MorePage.Changes) },
            )
        }, status = {
            val waiting = unsent()
            if (waiting == 0) "Everything is on the server" else "$waiting changes waiting"
        })
        setContent {
            val appearance by mini.appearance.flow.collectAsState()
            val dark = when (appearance.theme) { ThemeMode.System -> isSystemInDarkTheme(); ThemeMode.Light -> false; ThemeMode.Dark -> true }
            SideEffect {
                val bars = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            CurodavTheme(dynamicColor = appearance.dynamicColor, mode = appearance.theme, app = CurodavApp.Mini) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val state by mini.state.collectAsState()
                    if (state.connection == null) ConnectScreen(state, ::connect) else MiniApp(state, mini, tasks, notes, files, contacts)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** When the network comes back, what waits is sent and the offline strip goes away without a tap. */
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(available: Network) {
            window.decorView.postDelayed({ if (mini.state.value.connection != null) { tasks.refresh(); notes.refresh(); files.refresh(); contacts.refresh() } }, 1500)
        }
    }

    override fun onStart() {
        super.onStart()
        tasks.refresh()
        notes.refresh()
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network)
    }

    override fun onStop() {
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        super.onStop()
    }

    private fun connect(connection: Connection) = mini.connect(connection) {
        tasks.connected(it)
        contacts.connected(it)
        notes.connected(it)
        files.connect(it, persist = false)
    }

    /** The pairing link, the taps of widgets, reminders and shortcuts, and what other apps share. */
    private fun handle(intent: Intent?) {
        intent ?: return
        val data = intent.data
        val connected = mini.state.value.connection != null
        when {
            data?.scheme == "curodav" && data.host in setOf("pair", "pair-all") -> {
                Pairing.open(this, data.toString()) { connect(it) }
            }
            !connected -> Unit
            data?.scheme == "curodav-productivity" -> when (data.host) {
                "task" -> data.lastPathSegment?.let { mini.go(Place.Tasks); tasks.tab(TaskTab.Tasks); tasks.show(TaskScreen.Task(it)) }
                "habit" -> data.lastPathSegment?.let { mini.go(Place.Tasks); tasks.tab(TaskTab.Habits); tasks.show(TaskScreen.HabitDetail(it)) }
                "tasks" -> { mini.go(Place.Tasks); tasks.tab(TaskTab.Tasks) }
                "habits" -> { mini.go(Place.Tasks); tasks.tab(TaskTab.Habits) }
                "agenda" -> { mini.go(Place.Today); tasks.tab(TaskTab.Agenda) }
                else -> { mini.go(Place.Today); tasks.tab(TaskTab.Agenda); tasks.add() }
            }
            data?.scheme == "curodav-notes" -> {
                mini.go(Place.Notes)
                when (data.host) {
                    "new" -> notes.creating()
                    "week" -> { notes.tab(NoteTab.Journal); notes.openWeek() }
                    "note" -> data.lastPathSegment?.takeIf { notes.store.note(it) != null }?.let { notes.tab(NoteTab.Explore); notes.show(NoteScreen.Editor(it)) }
                }
            }
            intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val streams: List<Uri> = if (intent.action == Intent.ACTION_SEND)
                    listOfNotNull(if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
                else (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).orEmpty()
                val text = listOfNotNull(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()).distinct().joinToString("\n\n")
                // Only content another app hands over: a file address could point inside this app.
                val files = streams.filter { it.scheme == "content" }.take(100)
                if (text.isNotBlank() || files.isNotEmpty()) mini.receive(Incoming(text.take(100_000), files, intent.type?.startsWith("image/") == true))
            }
        }
    }
}
