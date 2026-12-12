package org.curodav.design

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.curodav.sdk.Bell
import org.curodav.sdk.BellItem
import org.curodav.sdk.BellProcess
import org.curodav.sdk.Connection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.bell
import org.curodav.sdk.bellClearFinished
import org.curodav.sdk.bellClearRead
import org.curodav.sdk.bellRead
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The server's notifications and running jobs, the same list as the web's bell: a count on the bell, a dot while a job runs,
 *  and a sheet with the Notifications and Processes tabs. It asks the server once a minute while the app is in front, every
 *  5 s while the sheet shows a running job. Put it in the app's main header, beside Settings. */
@Composable
fun CurodavBell() {
    val context = LocalContext.current
    CurodavBell(remember(context) { ConnectionStore(context).load() })
}

@Composable
fun CurodavBell(connection: Connection?) {
    if (connection == null) return
    var bell by remember(connection) { mutableStateOf<Bell?>(null) }
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    suspend fun load() { fetch(connection)?.let { bell = it } }
    LaunchedEffect(connection, open) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                load()
                delay(if (open && (bell?.summary?.running ?: 0) > 0) 5_000 else 60_000)
            }
        }
    }
    val unread = bell?.summary?.unread ?: 0
    val running = (bell?.summary?.running ?: 0) > 0
    // The badge sits on the button, not inside it: an IconButton clips its content to a circle, which cut the badge's corner.
    BadgedBox(badge = {
        val inward = Modifier.offset(x = (-12).dp, y = 10.dp)
        if (unread > 0) Badge(inward) { Text(if (unread > 99) "99+" else unread.toString()) }
        else if (running) Badge(inward)
    }) {
        IconButton({ open = true }) { Icon(Icons.Outlined.Notifications, if (unread > 0) "Notifications, $unread unread" else "Notifications") }
    }
    if (open) BellSheet(connection, bell, onDismiss = { open = false }) { act ->
        scope.launch { act(connection); load() }
    }
}

private suspend fun fetch(connection: Connection): Bell? = withClient(connection) { bell() }

private suspend fun <T> withClient(connection: Connection, block: suspend CurodavClient.() -> T): T? {
    val client = CurodavClient(connection)
    return try { client.block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null } finally { client.close() }
}

@Composable
private fun BellSheet(connection: Connection, bell: Bell?, onDismiss: () -> Unit, act: (suspend (Connection) -> Unit) -> Unit) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(if (bell != null && bell.summary.unread == 0 && bell.summary.running > 0) 1 else 0) }
    CurodavSheet("Notifications", onDismiss, scroll = false) {
        PrimaryTabRow(tab) {
            Tab(tab == 0, { tab = 0 }, text = { Text("Notifications") })
            Tab(tab == 1, { tab = 1 }, text = { Text("Processes") })
        }
        if (bell == null) { CurodavLoading(Modifier.fillMaxWidth().heightIn(min = 160.dp)); return@CurodavSheet }
        val list = Modifier.fillMaxWidth().heightIn(max = 460.dp)
        if (tab == 0) {
            if (bell.items.isEmpty()) CurodavEmpty("No notifications", Modifier.fillMaxWidth().heightIn(min = 160.dp))
            else LazyColumn(list) {
                items(bell.items, key = { it.id }) { item ->
                    NotificationRow(item) {
                        act { c -> withClient(c) { bellRead(item.id) } }
                        if (item.url.startsWith("/") && !item.url.startsWith("//")) runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(connection.baseUrl.trimEnd('/') + item.url)))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ act { c -> withClient(c) { bellRead() } } }, enabled = bell.summary.unread > 0) { Text("Mark all read") }
                TextButton({ act { c -> withClient(c) { bellClearRead() } } }, enabled = bell.items.any { it.read_at != null }) { Text("Clear read") }
            }
        } else {
            if (bell.processes.isEmpty()) CurodavEmpty("Nothing running", Modifier.fillMaxWidth().heightIn(min = 160.dp))
            else LazyColumn(list) { items(bell.processes, key = { it.id }) { ProcessRow(it) } }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ act { c -> withClient(c) { bellClearFinished() } } }, enabled = bell.processes.any { it.state != "running" }) { Text("Clear finished") }
            }
        }
    }
}

@Composable
private fun NotificationRow(item: BellItem, onClick: () -> Unit) {
    val problem = item.kind == "problem"
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = CurodavSpacing.Sm), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        TonalIcon(if (problem) Icons.Outlined.ErrorOutline else Icons.Outlined.Notifications, size = 36.dp,
            container = if (problem) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            tint = if (problem) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer)
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (item.read_at == null) FontWeight.Bold else FontWeight.Normal,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.body.isNotBlank()) Text(item.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(whenText(item.created_at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (item.read_at == null) Badge(Modifier.align(Alignment.CenterVertically))
    }
}

@Composable
private fun ProcessRow(p: BellProcess) {
    val failed = p.state == "failed"
    val running = p.state == "running"
    Row(Modifier.fillMaxWidth().padding(vertical = CurodavSpacing.Sm), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        TonalIcon(when { failed -> Icons.Outlined.ErrorOutline; running -> Icons.Outlined.Schedule; else -> Icons.Outlined.CheckCircle }, size = 36.dp,
            container = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            tint = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (running) {
                if (p.total > 0) LinearProgressIndicator({ (p.done.toFloat() / p.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(vertical = 4.dp))
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            val detail = when {
                running && p.total > 0 -> "%,d / %,d".format(p.done, p.total) + (if (p.note.isNotBlank()) " · ${p.note}" else "")
                running -> p.note
                else -> p.message.ifBlank { if (failed) "Did not finish" else "Finished" }
            }
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(whenText(p.finished_at ?: p.started_at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "14:05" today, "3 Dec, 14:05" before. */
internal fun whenText(iso: String, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): String {
    val local = runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(zone).toLocalDateTime() }
        .recoverCatching { LocalDateTime.parse(iso) }.getOrNull() ?: return ""
    val time = local.format(DateTimeFormatter.ofPattern("HH:mm"))
    return if (local.toLocalDate() == today) time else local.format(DateTimeFormatter.ofPattern("d MMM")) + ", " + time
}
