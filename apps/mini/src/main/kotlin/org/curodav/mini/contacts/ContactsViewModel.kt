package org.curodav.mini.contacts

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.curodav.mini.contacts.data.ContactData
import org.curodav.mini.contacts.data.ContactFile
import org.curodav.mini.contacts.data.ContactOp
import org.curodav.mini.contacts.data.ContactQueue
import org.curodav.mini.phone.PhoneCalendar
import org.curodav.mini.phone.PhoneContacts
import org.curodav.sdk.ApiException
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.ContactItem
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.EventItem
import org.curodav.sdk.changeContact
import org.curodav.sdk.contactPhoto
import org.curodav.sdk.contacts
import org.curodav.sdk.createContact
import org.curodav.sdk.deleteContact

data class ContactsState(
    val data: ContactData = ContactData(),
    val query: String = "",
    /** The contact open in detail, or a draft being edited (an empty uid is a new contact). */
    val open: String? = null,
    val editing: ContactItem? = null,
    val syncing: Boolean = false,
    val offline: Boolean = false,
    /** The token was made before contacts existed: the phone must be paired again. */
    val needsPairing: Boolean = false,
    /** Why the server's contacts could not be read, other than being offline, such as a server without contacts. */
    val problem: String = "",
    val message: String? = null,
    val contactsOnPhone: Boolean = false,
    val calendarOnPhone: Boolean = false,
    /** How the last write of Android's contacts went, shown under its switch. */
    val phoneNote: String = "",
    /** What the last calendar sync put back from the server or kept on the phone, shown under its switch. */
    val calendarNote: String = "",
) {
    val list: List<ContactItem> by lazy { ContactQueue.overlay(data.items, data.ops) }
    val shown: List<ContactItem> by lazy { ContactQueue.search(list, query) }
}

class ContactsViewModel(app: Application) : AndroidViewModel(app) {
    private val file = ContactFile(File(app.filesDir, "contacts.json"))
    private val prefs = app.getSharedPreferences("settings_phone", android.content.Context.MODE_PRIVATE)
    private var client: CurodavClient? = ConnectionStore(app).load()?.let { CurodavClient(it) }
    private val writing = Mutex()
    private val _state = MutableStateFlow(ContactsState(file.load(), contactsOnPhone = prefs.getBoolean("contacts", false), calendarOnPhone = prefs.getBoolean("calendar", false),
        calendarNote = prefs.getString(PhoneCalendar.NOTE, "").orEmpty()))
    val state = _state.asStateFlow()
    private var events: List<EventItem> = emptyList()

    init { refresh() }

    override fun onCleared() { client?.close() }

    fun connected(connection: Connection) {
        client?.close(); client = CurodavClient(connection)
        file.clear(); _state.update { ContactsState(contactsOnPhone = it.contactsOnPhone, calendarOnPhone = it.calendarOnPhone) }
        refresh()
    }

    fun disconnect() {
        client?.close(); client = null; file.clear()
        val app = getApplication<Application>()
        // The switches go first: the Curodav account is only removed once neither uses it.
        prefs.edit().clear().apply()
        viewModelScope.launch(Dispatchers.IO) { runCatching { PhoneContacts.remove(app) }; runCatching { PhoneCalendar.remove(app) } }
        _state.value = ContactsState()
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
    fun search(query: String) = _state.update { it.copy(query = query) }
    fun show(uid: String?) = _state.update { it.copy(open = uid, editing = null) }
    fun edit(draft: ContactItem?) = _state.update { it.copy(editing = draft) }
    fun newContact() = edit(ContactItem(""))

    /** Closes the topmost screen; false when nothing is open. */
    fun back(): Boolean {
        val s = _state.value
        return when {
            s.editing != null -> { _state.update { it.copy(editing = null) }; true }
            s.open != null -> { _state.update { it.copy(open = null) }; true }
            else -> false
        }
    }

    private fun keep(change: (ContactData) -> ContactData) {
        _state.update { it.copy(data = change(it.data)) }
        val data = _state.value.data
        viewModelScope.launch(Dispatchers.IO) { writing.withLock { file.save(data) } }
    }

    // ---- Editing, which works offline ----

    fun save(contact: ContactItem) {
        if (contact.full_name.isBlank()) { _state.update { it.copy(message = "A contact needs a name") }; return }
        val fields = ContactQueue.fields(contact)
        val uid = contact.uid.ifEmpty { ContactOp.LOCAL + UUID.randomUUID() }
        val kind = if (contact.uid.isEmpty()) ContactOp.NEW else ContactOp.CHANGE
        keep { it.copy(ops = ContactQueue.add(it.ops, ContactOp(UUID.randomUUID().toString(), kind, uid, contact.full_name, fields))) }
        _state.update { it.copy(editing = null, open = uid) }
        refresh()
    }

    fun delete(uid: String) {
        keep { it.copy(ops = ContactQueue.add(it.ops, ContactOp(UUID.randomUUID().toString(), ContactOp.DELETE, uid, "", problem = ""))) }
        _state.update { it.copy(open = null, editing = null) }
        refresh()
    }

    fun discard(id: String) = keep { it.copy(ops = it.ops.filterNot { op -> op.id == id }) }
    fun retry(id: String) { keep { it.copy(ops = it.ops.map { op -> if (op.id == id) op.copy(problem = "") else op }) }; refresh() }

    // ---- Reading and sending ----

    /** Sends what waits, then reads every contact and writes the phone's copy. */
    fun refresh() {
        val c = client ?: return
        if (_state.value.syncing) return
        viewModelScope.launch {
            _state.update { it.copy(syncing = true) }
            try {
                withContext(Dispatchers.IO) { send(c) }
                val read = withContext(Dispatchers.IO) { c.contacts() }
                keep { it.copy(items = read, read = System.currentTimeMillis()) }
                _state.update { it.copy(syncing = false, offline = false, needsPairing = false, problem = "") }
                writePhone(c)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val problem = when {
                    e !is ApiException -> ""
                    e.status == 403 -> "This phone was paired before contacts existed. Pair it again from Settings, Connections on the web."
                    e.status == 404 -> "The server has no contacts yet. Update it to Curodav 5.4.0 or newer."
                    else -> "The server did not send the contacts (${e.status})."
                }
                _state.update { it.copy(syncing = false, offline = e is IOException, needsPairing = e is ApiException && e.status == 403, problem = problem) }
            }
        }
    }

    /** One waiting change at a time; the server's answer replaces a contact only the phone knew. A refusal waits for the user. */
    private suspend fun send(c: CurodavClient) {
        for (op in _state.value.data.ops.filter { it.problem.isEmpty() }) {
            try {
                when (op.kind) {
                    ContactOp.NEW -> c.createContact(op.fields)
                    ContactOp.CHANGE -> c.changeContact(op.uid, op.fields)
                    ContactOp.DELETE -> try { c.deleteContact(op.uid) } catch (e: ApiException) { if (e.status != 404) throw e }
                }
                keep { it.copy(ops = it.ops.filterNot { o -> o.id == op.id }) }
            } catch (e: ApiException) {
                if (e.status == 403) { _state.update { it.copy(needsPairing = true) }; return }
                val why = if (e.status == 404) "No longer on the server" else e.message ?: "The server did not take it"
                keep { it.copy(ops = it.ops.map { o -> if (o.id == op.id) o.copy(problem = why) else o }) }
            }
        }
    }

    // ---- Android's own contacts and calendar ----

    /** `granted` is what the permission dialog gave; the setting only turns on when it did. */
    fun contactsOnPhone(on: Boolean, granted: Boolean = true) {
        val app = getApplication<Application>()
        if (on && !granted) { _state.update { it.copy(message = "Android did not allow Curodav Mini to write contacts") }; return }
        prefs.edit().putBoolean("contacts", on).apply()
        _state.update { it.copy(contactsOnPhone = on, phoneNote = "") }
        if (!on) { viewModelScope.launch(Dispatchers.IO) { runCatching { PhoneContacts.remove(app) } }; return }
        val c = client ?: return
        val s = _state.value
        when {
            s.problem.isNotEmpty() -> _state.update { it.copy(message = it.problem, phoneNote = it.problem) }
            s.offline && s.data.items.isEmpty() -> _state.update { it.copy(message = "Offline; the contacts go into Android when the server answers") }
            else -> viewModelScope.launch { writePhone(c, announce = true) }
        }
    }

    fun calendarOnPhone(on: Boolean, granted: Boolean = true) {
        val app = getApplication<Application>()
        if (on && !granted) { _state.update { it.copy(message = "Android did not allow Curodav Mini to write the calendar") }; return }
        prefs.edit().putBoolean("calendar", on).apply()
        _state.update { it.copy(calendarOnPhone = on, calendarNote = "") }
        if (on) writeCalendar() else viewModelScope.launch(Dispatchers.IO) { runCatching { PhoneCalendar.remove(app) } }
    }

    /** The agenda's events as the tasks part last read them; kept here so a switch turned on writes at once. */
    fun eventsRead(list: List<EventItem>) {
        if (list == events) return
        events = list
        if (_state.value.calendarOnPhone) writeCalendar()
    }

    private fun writeCalendar() {
        val app = getApplication<Application>()
        val list = events
        viewModelScope.launch(Dispatchers.IO) {
            // No events read yet (just turned on, or offline): Android's own sync reads them, rather than the calendar being emptied.
            if (list.isEmpty()) { runCatching { PhoneCalendar.syncSoon(app) }; return@launch }
            val failed = runCatching { PhoneCalendar.write(app, list) }.exceptionOrNull()
            val note = failed?.let { "Android's calendar was not written: ${it.message ?: "it refused"}" } ?: prefs.getString(PhoneCalendar.NOTE, "").orEmpty()
            _state.update { it.copy(calendarNote = note) }
        }
    }

    /** Writes the phone's contacts; `announce` tells the user how many went in, as when the switch is turned on. A failure is always told. */
    private suspend fun writePhone(c: CurodavClient, announce: Boolean = false) {
        if (!_state.value.contactsOnPhone) return
        val app = getApplication<Application>()
        withContext(Dispatchers.IO) {
            val list = _state.value.data.items.filter { !it.archived }
            runCatching { PhoneContacts.write(app, list) { p -> runCatching { kotlinx.coroutines.runBlocking { c.contactPhoto(p.uid, p.photo_version) } }.getOrNull() } }
                .onSuccess { count ->
                    val note = if (count == 1) "1 contact in Android, in the Curodav account" else "$count contacts in Android, in the Curodav account"
                    _state.update { it.copy(phoneNote = note, message = if (announce) note else it.message) }
                }
                .onFailure { e -> _state.update { it.copy(message = "Could not write the phone's contacts: ${e.message}", phoneNote = "Not written: ${e.message}") } }
        }
    }
}
