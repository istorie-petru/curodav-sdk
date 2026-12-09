package org.curodav.purse

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.curodav.purse.data.Purse
import org.curodav.sdk.ApiException
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.Money
import org.curodav.sdk.moneyOverview

enum class Tab { Home, History, Insights }

/** What a screen's composition and kept state live under: each opening of an entry is its own. */
internal fun screenKey(screens: List<Screen>): String = "${screens.size}:" + when (val screen = screens.last()) {
    is Screen.Entry -> "entry:${screen.editing?.uid.orEmpty()}:${screen.opened}"
    else -> screen.toString()
}

sealed interface Screen {
    /** A new entry, or `editing` one. [opened] tells one opening from the next, so a form never shows another entry's fields. */
    data class Entry(val editing: Money? = null, val opened: Long = System.nanoTime()) : Screen
    data object Settings : Screen
    data object Review : Screen
    data object Statistics : Screen
    data object About : Screen
}

data class Shell(val connection: Connection? = null, val tab: Tab = Tab.Home, val screens: List<Screen> = emptyList(),
                 val connecting: Boolean = false, val message: String? = null, val locked: Boolean = false)

class PurseViewModel(app: Application) : AndroidViewModel(app) {
    private val connections = ConnectionStore(app)
    val settings = Settings.get(app)
    val purse = Purse.get(app)
    private val _shell = MutableStateFlow(Shell(connection = connections.load(), locked = settings.flow.value.lock && org.curodav.design.hasScreenLock(app)))
    val shell = _shell.asStateFlow()
    val state = purse.state
    private var leftAt = 0L

    init { if (_shell.value.connection != null) DailyWorker.start(app) }

    /** The server is asked before the connection is kept, so a wrong token says so at once. */
    fun connect(connection: Connection) {
        if (_shell.value.connecting) return
        val client = CurodavClient(connection)
        viewModelScope.launch {
            _shell.update { it.copy(connecting = true, message = null) }
            try {
                client.moneyOverview()
                connections.save(connection)
                _shell.update { it.copy(connection = connection, connecting = false) }
                DailyWorker.start(getApplication())
                refresh()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _shell.update { it.copy(connecting = false, message = explain(e)) }
            } finally { client.close() }
        }
    }

    /** Also picks up a connection another Curodav app passed on while this one was closed. */
    fun came() {
        val kept = connections.load()
        if (kept != _shell.value.connection) _shell.update { it.copy(connection = kept) }
        if (leftAt > 0 && settings.flow.value.lock && org.curodav.design.hasScreenLock(getApplication()) && android.os.SystemClock.elapsedRealtime() - leftAt > 30_000) _shell.update { it.copy(locked = true) }
        leftAt = 0
        if (kept != null) refresh()
    }

    fun left() { leftAt = android.os.SystemClock.elapsedRealtime() }
    fun unlocked() = _shell.update { it.copy(locked = false) }

    fun refresh() {
        viewModelScope.launch {
            try { purse.sync() } catch (e: Exception) {
                if (e is CancellationException) throw e
                say(explain(e))
            }
        }
    }

    fun disconnect() { connections.clear(); purse.clear(); _shell.value = Shell() }
    fun tab(tab: Tab) = _shell.update { it.copy(tab = tab, screens = emptyList()) }
    fun show(screen: Screen) = _shell.update { it.copy(screens = it.screens + screen) }
    /** The add widget and shortcut open one add screen, however often they are tapped. */
    fun adding() = _shell.update { if (it.screens.lastOrNull() is Screen.Entry) it else it.copy(screens = it.screens + Screen.Entry()) }
    fun back() = _shell.update { if (it.screens.isNotEmpty()) it.copy(screens = it.screens.dropLast(1)) else it.copy(tab = Tab.Home) }
    fun say(message: String) = _shell.update { it.copy(message = message) }
    fun clearMessage() = _shell.update { it.copy(message = null) }

    private fun explain(e: Exception): String = when {
        e is ApiException && e.status == 401 -> "The server did not accept the token"
        e is ApiException && e.status == 403 -> "This token is not for Purse: make a new code in Curodav, Settings, Connections"
        e is ApiException && e.status == 404 -> "Finance is off on the server, or the server is older than the app"
        e is ApiException -> Purse.reason(e)
        e is java.io.IOException -> "The server cannot be reached"
        else -> e.message ?: "Something went wrong"
    }
}
