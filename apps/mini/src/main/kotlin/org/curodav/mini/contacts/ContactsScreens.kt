package org.curodav.mini.contacts

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavMoreOptions
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTopBar
import org.curodav.mini.contacts.data.ContactQueue
import org.curodav.sdk.ContactAddress
import org.curodav.sdk.ContactEmail
import org.curodav.sdk.ContactItem
import org.curodav.sdk.ContactPhone

/** The contacts under More: the list, one contact, and the form. Editing works offline; the changes wait in More, Changes waiting. */
@Composable
fun ContactsScreen(vm: ContactsViewModel, back: () -> Unit) {
    val state by vm.state.collectAsState()
    BackHandler(enabled = state.open != null || state.editing != null) { vm.back() }
    val editing = state.editing
    val open = state.open?.let { uid -> state.list.firstOrNull { it.uid == uid } }
    when {
        editing != null -> ContactForm(editing, vm)
        open != null -> ContactDetail(open, vm)
        else -> ContactList(state, vm, back)
    }
}

@Composable
private fun ContactList(state: ContactsState, vm: ContactsViewModel, back: () -> Unit) {
    Scaffold(
        topBar = { CurodavTopBar("Contacts", onBack = back) }, contentWindowInsets = WindowInsets(0),
        floatingActionButton = { FloatingActionButton({ vm.newContact() }) { Icon(Icons.Filled.Add, "New contact") } },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            val warning = state.problem.ifEmpty { if (state.needsPairing) "This phone was paired before contacts existed. Make a new code in Settings, Connections on the web and scan it." else "" }
            if (warning.isNotEmpty()) Text(warning, Modifier.padding(CurodavSpacing.Lg), color = MaterialTheme.colorScheme.error)
            OutlinedTextField(state.query, vm::search, Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg), singleLine = true, label = { Text("Search names, numbers, emails") },
                trailingIcon = { if (state.query.isNotEmpty()) IconButton({ vm.search("") }) { Icon(Icons.Filled.Close, "Clear") } })
            val groups = ContactQueue.grouped(state.shown)
            if (groups.isEmpty()) CurodavEmpty(if (state.query.isEmpty()) "No contacts yet. Add one with the button." else "Nobody matches")
            else LazyColumn(Modifier.fillMaxSize()) {
                groups.forEach { (letter, people) ->
                    item(key = "h$letter") { CurodavSectionHeader(letter) }
                    items(people, key = { it.uid }) { c ->
                        ListItem(headlineContent = { Text(c.full_name) }, supportingContent = { Text(subtitle(c)) }, modifier = Modifier.clickable { vm.show(c.uid) })
                    }
                }
            }
        }
    }
}

private fun subtitle(c: ContactItem) = listOf(c.org, c.phones.firstOrNull()?.value.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun ContactDetail(c: ContactItem, vm: ContactsViewModel) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    fun go(intent: Intent) { runCatching { context.startActivity(intent) } }
    Scaffold(topBar = {
        CurodavTopBar(c.full_name, onBack = { vm.show(null) }) {
            IconButton({ vm.edit(c) }) { Icon(Icons.Filled.Edit, "Edit") }
            IconButton({ confirm = true }) { Icon(Icons.Filled.Delete, "Delete") }
        }
    }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            @Composable
            fun line(label: String, value: String, click: (() -> Unit)? = null) {
                if (value.isBlank()) return
                ListItem(headlineContent = { Text(value) }, supportingContent = { Text(label) }, modifier = if (click != null) Modifier.clickable(onClick = click) else Modifier)
            }
            line("Also called", c.pseudonym)
            line("Honorary title", c.title)
            line("Organization", listOf(c.role, c.org).filter { it.isNotBlank() }.joinToString(" at "))
            c.phones.forEach { p -> line(p.type, p.value) { go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(p.value)))) } }
            c.emails.forEach { e -> line(e.type, e.value) { go(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + e.value))) } }
            c.websites.forEach { w -> line(w.type, w.url) { go(Intent(Intent.ACTION_VIEW, Uri.parse(if ("://" in w.url) w.url else "https://${w.url}"))) } }
            c.addresses.forEach { a ->
                val text = listOf(a.street, a.extended, listOf(a.postal_code, a.city).filter { it.isNotBlank() }.joinToString(" "), a.region, a.country).filter { it.isNotBlank() }.joinToString(", ")
                line(a.type, text) { go(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(text)))) }
            }
            line("Birthday", c.birthday)
            line("Notes", c.notes)
        }
    }
    if (confirm) CurodavConfirmDialog("Delete ${c.full_name}?", "It goes from the server and from Android's contacts too.", "Delete", danger = true,
        onConfirm = { confirm = false; vm.delete(c.uid) }, onDismiss = { confirm = false })
}

@Composable
private fun ContactForm(start: ContactItem, vm: ContactsViewModel) {
    var c by remember { mutableStateOf(start) }
    val phone = c.phones.ifEmpty { listOf(ContactPhone()) }
    val mail = c.emails.ifEmpty { listOf(ContactEmail()) }
    val address = c.addresses.firstOrNull() ?: ContactAddress()
    @Composable
    fun field(label: String, value: String, keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default, change: (String) -> Unit) =
        OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, keyboardOptions = keyboard)
    Scaffold(topBar = {
        CurodavTopBar(if (start.uid.isEmpty()) "New contact" else "Edit contact", onBack = { vm.edit(null) }) { TextButton({ vm.save(c) }) { Text("Save") } }
    }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            field("Full name", c.full_name) { c = c.copy(full_name = it) }
            field("Organization", c.org) { c = c.copy(org = it) }
            field("Role", c.role) { c = c.copy(role = it) }
            val numbers = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
            val emails = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
            phone.forEachIndexed { i, p ->
                Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                    Column(Modifier.weight(1f)) { field("Phone (${p.type})", p.value, numbers) { v -> c = c.copy(phones = phone.toMutableList().also { it[i] = p.copy(value = v) }) } }
                }
            }
            TextButton({ c = c.copy(phones = phone + ContactPhone("Mobile")) }) { Text("Add a phone") }
            mail.forEachIndexed { i, e -> field("Email (${e.type})", e.value, emails) { v -> c = c.copy(emails = mail.toMutableList().also { it[i] = e.copy(value = v) }) } }
            TextButton({ c = c.copy(emails = mail + ContactEmail("Home")) }) { Text("Add an email") }
            field("Birthday (2000-05-17, or --05-17)", c.birthday) { c = c.copy(birthday = it) }
            OutlinedTextField(c.notes, { c = c.copy(notes = it) }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 2)
            CurodavMoreOptions {
                field("Also called", c.pseudonym) { c = c.copy(pseudonym = it) }
                field("Honorary title", c.title) { c = c.copy(title = it) }
                field("Street", address.street) { v -> c = c.copy(addresses = listOf(address.copy(street = v)) + c.addresses.drop(1)) }
                field("City", address.city) { v -> c = c.copy(addresses = listOf(address.copy(city = v)) + c.addresses.drop(1)) }
                field("Postal code", address.postal_code) { v -> c = c.copy(addresses = listOf(address.copy(postal_code = v)) + c.addresses.drop(1)) }
                field("Country", address.country) { v -> c = c.copy(addresses = listOf(address.copy(country = v)) + c.addresses.drop(1)) }
            }
        }
    }
}

/** The two switches that put Curodav's contacts and events into Android; each asks Android for its permissions first. */
@Composable
fun PhoneSettings(vm: ContactsViewModel) {
    val state by vm.state.collectAsState()
    val contacts = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { vm.contactsOnPhone(true, it.values.all { ok -> ok }) }
    val calendar = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { vm.calendarOnPhone(true, it.values.all { ok -> ok }) }
    CurodavSectionHeader("On this phone")
    org.curodav.design.CurodavSwitchRow("Contacts in Android", state.contactsOnPhone, { on ->
        if (on) contacts.launch(arrayOf(android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.WRITE_CONTACTS)) else vm.contactsOnPhone(false)
    }, state.phoneNote.takeIf { state.contactsOnPhone && it.isNotEmpty() } ?: "Names on calls and on the watch, in a Curodav account of their own. Edit them here, not in Android")
    org.curodav.design.CurodavSwitchRow("Calendar in Android", state.calendarOnPhone, { on ->
        if (on) calendar.launch(arrayOf(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.WRITE_CALENDAR)) else vm.calendarOnPhone(false)
    }, state.calendarNote.takeIf { state.calendarOnPhone && it.isNotEmpty() }
        ?: "Your events in the watch and the Calendar app, synced both ways in the background. Classes and exam dates stay as the server keeps them")
}
