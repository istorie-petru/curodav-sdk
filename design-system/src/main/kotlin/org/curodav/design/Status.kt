package org.curodav.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The one connection strip of every app, at the bottom of the screen above the navigation bar: offline with Retry,
 * changes waiting to be sent, and a thin line while syncing. It is square, full width and the same everywhere.
 */
@Composable
fun CurodavStatusStrip(offline: Boolean, modifier: Modifier = Modifier, syncing: Boolean = false, waiting: Int = 0,
                       offlineText: String = "Offline, showing what was last loaded", onRetry: (() -> Unit)? = null,
                       offlineAction: Pair<String, () -> Unit>? = null) {
    Column(modifier.fillMaxWidth()) {
        CurodavReveal(syncing && !offline) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        CurodavReveal(offline) {
            StripLine(Icons.Filled.CloudOff, offlineText, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer,
                onRetry?.let { "Retry" to it }, offlineAction)
        }
        CurodavReveal(waiting > 0) {
            StripLine(Icons.Filled.PhoneAndroid, if (waiting == 1) "1 change waiting to send" else "$waiting changes waiting to send",
                MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, null)
        }
    }
}

@Composable
private fun StripLine(icon: ImageVector, text: String, container: Color, content: Color, action: Pair<String, () -> Unit>?,
                      other: Pair<String, () -> Unit>? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).background(container).padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        Icon(icon, null, Modifier.size(18.dp), tint = content)
        Text(text, Modifier.weight(1f).padding(vertical = CurodavSpacing.Sm), style = MaterialTheme.typography.bodySmall, color = content)
        other?.let { (label, run) -> TextButton(run) { Text(label, color = content) } }
        action?.let { (label, run) -> TextButton(run) { Text(label, color = content) } }
    }
}

/** Info goes after a moment, Undo stays longer, Ask and Error stay until answered or closed. */
enum class AlertKind { Info, Undo, Ask, Error }

/** One on-screen alert: a short line, maybe one action. */
data class CurodavAlert(val text: String, val kind: AlertKind = AlertKind.Info, val action: String? = null, val onAction: (() -> Unit)? = null,
                        val onDismiss: (() -> Unit)? = null)

private class AlertVisuals(val alert: CurodavAlert) : SnackbarVisuals {
    override val message = alert.text
    override val actionLabel = alert.action
    override val withDismissAction = alert.kind == AlertKind.Error || alert.kind == AlertKind.Ask
    override val duration = when (alert.kind) { AlertKind.Info -> SnackbarDuration.Short; AlertKind.Undo -> SnackbarDuration.Long; else -> SnackbarDuration.Indefinite }
}

/** The alerts of an app: they queue one after another instead of replacing each other. */
@Stable
class CurodavAlerts internal constructor(val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun show(alert: CurodavAlert) {
        scope.launch {
            when (host.showSnackbar(AlertVisuals(alert))) {
                SnackbarResult.ActionPerformed -> alert.onAction?.invoke()
                SnackbarResult.Dismissed -> alert.onDismiss?.invoke()
            }
        }
    }
    fun show(text: String) = show(CurodavAlert(text))
}

@Composable
fun rememberCurodavAlerts(): CurodavAlerts {
    val scope = rememberCoroutineScope()
    return remember(scope) { CurodavAlerts(SnackbarHostState(), scope) }
}

/** Where the alerts appear; info and undo are dark bars, an error uses the error colours and stays until closed. */
@Composable
fun CurodavAlertHost(alerts: CurodavAlerts, modifier: Modifier = Modifier) {
    SnackbarHost(alerts.host, modifier) { data ->
        val alert = (data.visuals as? AlertVisuals)?.alert ?: CurodavAlert(data.visuals.message)
        CurodavAlertBar(alert, onAction = { data.performAction() }, onDismiss = { data.dismiss() })
    }
}

/** The look of an alert, also for an app that times its alerts itself. */
@Composable
fun CurodavAlertBar(alert: CurodavAlert, onAction: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val error = alert.kind == AlertKind.Error
    val container = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.inverseSurface
    val content = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.inverseOnSurface
    val accent = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.inversePrimary
    Surface(modifier.padding(CurodavSpacing.Md).fillMaxWidth(), shape = MaterialTheme.shapes.small, color = container, contentColor = content, shadowElevation = 6.dp) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            if (error) Icon(Icons.Filled.ErrorOutline, null, Modifier.size(20.dp))
            Text(alert.text, Modifier.weight(1f).padding(vertical = CurodavSpacing.Md), style = MaterialTheme.typography.bodyMedium)
            alert.action?.let { TextButton(onAction) { Text(it, color = accent) } }
            if (error || alert.kind == AlertKind.Ask) IconButton(onDismiss) { Icon(Icons.Filled.Close, "Close") }
        }
    }
}
