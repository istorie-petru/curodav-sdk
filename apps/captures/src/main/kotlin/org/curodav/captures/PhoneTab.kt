package org.curodav.captures

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.curodav.captures.data.BackupMemory
import org.curodav.captures.data.Local
import org.curodav.captures.data.LocalMedia
import org.curodav.captures.data.Logic
import org.curodav.captures.phone.PhoneState
import org.curodav.captures.phone.PhoneViewModel
import org.curodav.design.AskForNotifications
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavLoading
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow

/** The folders backup uses: the chosen ones, or the camera's own when none were chosen. */
fun chosenFolders(settings: AppSettings, state: PhoneState): Set<String> = settings.folders ?: Logic.defaultFolders(state.folders)

/** What the phone tab shows under its chip: all, one folder, or what backup has not sent yet. */
fun shownOnPhone(state: PhoneState, memory: BackupMemory): List<LocalMedia> = when (state.folder) {
    "" -> state.media
    PhoneState.NOT_BACKED_UP -> state.media.filterNot { Logic.backedUp(it, memory.hashes, memory.onServer) }
    else -> state.media.filter { it.bucketId == state.folder }
}

/** The "On this phone" tab: the phone's own pictures, with the backup card on top. Nothing here ever deletes on the server. */
@Composable
fun PhoneTab(model: PhoneViewModel, settings: AppSettings, store: SettingsStore, columns: Int, onColumns: (Int) -> Unit, open: (Int) -> Unit,
             backupSettings: () -> Unit, say: (String) -> Unit) {
    val state by model.state.collectAsState()
    val memory by model.backup.flow.collectAsState()
    val progress by model.backup.progress.collectAsState()
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { model.reload() }
    val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> if (r.resultCode == Activity.RESULT_OK) model.deleted() }
    var chosen by remember { mutableStateOf(emptyList<String>()) }
    var checking by remember { mutableStateOf<Int?>(null) }
    var removing by remember { mutableStateOf<List<LocalMedia>?>(null) }
    var deleting by remember { mutableStateOf<List<LocalMedia>?>(null) }
    val scope = rememberCoroutineScope()
    val battery = rememberBatteryAsk()
    // The first time backup is turned on, the app asks to be let off battery optimisation, explained first.
    fun firstOn() { if (!store.value.batteryAsked) { store.update { it.copy(batteryAsked = true) }; battery.ask() } }
    /** Phone copies go to Android's trash (restorable for 30 days) where the phone has one; older phones ask here first and delete. */
    fun delete(items: List<LocalMedia>) {
        val trash = Local.trashRequest(context, items)
        if (trash != null) { deleter.launch(IntentSenderRequest.Builder(trash.intentSender).build()); return }
        deleting = items
    }
    if (settings.backup) AskForNotifications("backup")
    Column(Modifier.fillMaxSize()) {
        if (chosen.isNotEmpty()) {
            BackHandler { chosen = emptyList() }
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(CurodavSpacing.Xs), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ chosen = emptyList() }) { Icon(Icons.Filled.Close, "Stop choosing") }
                    Text(if (chosen.size == 1) "1 chosen" else "${chosen.size} chosen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton({
                        val picked = state.media.filter { it.uri in chosen }
                        val send = Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
                            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(picked.map { Uri.parse(it.uri) })).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { context.startActivity(Intent.createChooser(send, null)) }
                    }) { Icon(Icons.Filled.Share, "Share") }
                    IconButton({
                        val picked = state.media.filter { it.uri in chosen }
                        Backup.upload(context, picked.map { Logic.Upload(it.uri, it.hashKey) })
                        say(if (picked.size == 1) "Uploading 1 item…" else "Uploading ${picked.size} items…")
                        chosen = emptyList()
                    }) { Icon(Icons.Filled.CloudUpload, "Upload to your server") }
                    IconButton({ delete(state.media.filter { it.uri in chosen }); chosen = emptyList() }) { Icon(Icons.Filled.Delete, "Delete from this phone") }
                }
            }
        } else Row(Modifier.statusBarsPadding().padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs, top = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
            Text("On this phone", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            IconButton({ onColumns(Logic.nextDensity(columns)) }) { Icon(Icons.Filled.GridView, "Pictures per row: $columns") }
            IconButton(backupSettings) { Icon(Icons.Filled.MoreVert, "Backup settings") }
        }
        if (!state.allowed) {
            Column(Modifier.padding(CurodavSpacing.Xl), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                Text("Captures needs to see this phone's pictures and videos to show them here and back them up. Places are kept in the copy on your server; " +
                    "the smaller copies never carry them.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                CurodavButton("Allow", { ask.launch(Local.permissions()) })
            }
            return@Column
        }
        val folders = chosenFolders(settings, state)
        val waiting = remember(state.media, memory, folders, settings.videos) { Logic.waiting(state.media, folders, settings.videos, memory.hashes, memory.onServer) }
        val freeable = remember(state.media, memory, settings.keepDays) {
            if (Local.hasTrash) Logic.freeable(state.media, memory.hashes, memory.onServer, keepDays = settings.keepDays) else emptyList()
        }
        BackupCard(settings, progress.running, progress.left, progress.leftBytes, progress.sent, waiting, memory.lastError, freeable,
            turnOn = {
                store.update { it.copy(backup = true, folders = it.folders ?: Logic.defaultFolders(state.folders)) }
                Backup.schedule(context, store.value); Backup.now(context, store.value); firstOn()
            },
            now = { Backup.now(context, store.value); say("Backup starts as soon as the network allows") },
            stop = { Backup.stop(context) }, checking = checking, free = {
                scope.launch {
                    checking = 0
                    removing = runCatching { model.checkRemovable(freeable) { n -> checking = n } }.getOrDefault(emptyList())
                    checking = null
                }
            })
        val items = remember(state, memory) { shownOnPhone(state, memory) }
        LazyRow(contentPadding = PaddingValues(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Xs), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            item(key = "waiting") { FilterChip(state.folder == PhoneState.NOT_BACKED_UP, { model.folder(PhoneState.NOT_BACKED_UP) }, { Text("Not backed up") }) }
            items(state.folders, key = { it.id }) { f ->
                FilterChip(state.folder == f.id, { model.folder(f.id) }, { Text(f.name) },
                    leadingIcon = if (settings.backup && f.id in folders) { { Icon(Icons.Filled.Cloud, "Syncs to Curodav", Modifier.size(16.dp)) } } else null)
            }
        }
        state.folders.firstOrNull { it.id == state.folder }?.let { f ->
            // Turning a folder on also turns backup on; the set starts from the camera's own folders, as Backup settings does.
            CurodavSwitchRow("Sync this folder to Curodav", settings.backup && f.id in folders, { on ->
                store.update { it.copy(backup = it.backup || on, folders = Logic.syncFolder(it.folders, Logic.defaultFolders(state.folders), f.id, on)) }
                Backup.schedule(context, store.value)
                if (on) { say("${f.name} syncs to your server"); firstOn() }
            }, "${f.count} items · ${Logic.size(f.size)}")
        }
        Box(Modifier.weight(1f)) {
            when {
                state.loading -> CurodavLoading()
                items.isEmpty() -> CurodavEmpty(if (state.folder == PhoneState.NOT_BACKED_UP) "Everything here is on your server" else "No pictures on this phone")
                else -> DayGrid(items, { Logic.localDay(it.taken) }, { it.hashKey }, columns, onColumns,
                    choosing = rememberGridChoosing(items, chosen, { it.uri }) { chosen = it }) { item, index ->
                    PhoneThumb(item, !Logic.backedUp(item, memory.hashes, memory.onServer), chosen.isNotEmpty(), item.uri in chosen,
                        onClick = { if (chosen.isEmpty()) open(index) else chosen = if (item.uri in chosen) chosen - item.uri else chosen + item.uri },
                        onLongClick = {})
                }
            }
        }
    }
    removing?.let { confirmed ->
        if (confirmed.isEmpty()) CurodavConfirmDialog("Nothing to remove", "The server could not confirm holding an exact copy of any of them just now, " +
            "so every picture stays on this phone.", "OK", onConfirm = { removing = null }, onDismiss = { removing = null })
        else CurodavConfirmDialog("Remove phone copies already on your server?", Logic.removeText(confirmed.size, confirmed.sumOf { it.size }, settings.keepDays),
            "Move to trash", onConfirm = {
                removing = null
                Local.trashRequest(context, confirmed)?.let { deleter.launch(IntentSenderRequest.Builder(it.intentSender).build()) }
            }, onDismiss = { removing = null })
    }
    deleting?.let { items ->
        CurodavConfirmDialog("Delete from this phone?", "This phone's Android has no trash, so ${if (items.size == 1) "it is" else "they are"} deleted for good here. " +
            "Copies on your server are not touched.", "Delete", danger = true, onConfirm = {
                deleting = null
                val request = Local.deleteRequest(context, items)
                if (request != null) deleter.launch(IntentSenderRequest.Builder(request.intentSender).build()) else model.deleted()
            }, onDismiss = { deleting = null })
    }
}

@Composable
private fun BackupCard(settings: AppSettings, running: Boolean, left: Int, leftBytes: Long, sent: Int, waiting: List<LocalMedia>, error: String, freeable: List<LocalMedia>,
                       turnOn: () -> Unit, now: () -> Unit, stop: () -> Unit, checking: Int?, free: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
            if (!settings.backup) {
                Text("Back up this phone", style = MaterialTheme.typography.titleMedium)
                Text("Sends the camera's pictures and videos to your Curodav server on Wi-Fi while charging. Deleting on this phone never deletes there.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(turnOn) { Text("Turn on backup") }
                return@Column
            }
            Text("Backup", style = MaterialTheme.typography.titleMedium)
            val conditions = listOfNotNull(if (settings.wifiOnly) "Wi-Fi" else null, if (settings.charging) "charging" else null).joinToString(" and ")
            Text(when {
                running -> "$left left · ${Logic.size(leftBytes)}" + if (sent > 0) " · $sent sent" else ""
                waiting.isEmpty() -> "Everything chosen is backed up"
                else -> Logic.waitingLine(waiting) + if (conditions.isNotEmpty()) " · waits for $conditions" else ""
            }, style = MaterialTheme.typography.bodyMedium)
            if (running) LinearProgressIndicator({ if (left + sent == 0) 0f else sent.toFloat() / (left + sent) }, Modifier.fillMaxWidth().padding(vertical = CurodavSpacing.Xs))
            if (error.isNotEmpty()) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
                if (running) TextButton(stop) { Text("Pause") } else TextButton(now, enabled = waiting.isNotEmpty()) { Text("Back up now") }
            }
            if (checking != null) Text("Checking each copy against your server… ${checking}/${freeable.size}", style = MaterialTheme.typography.bodySmall)
            else if (freeable.isNotEmpty()) TextButton(free) { Text("Remove phone copies already on your server (${Logic.size(freeable.sumOf { it.size })})") }
        }
    }
}
