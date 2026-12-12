package org.curodav.design

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.person

/*
 * The right end of every app's header: the avatar, which opens a small menu (Settings, Statistics, Sign out).
 * The picture and name come from the account; until they are known it shows the first letter, or a plain circle.
 */

private object AvatarCache {
    var key: String = ""
    var name: String = ""
    var picture: ImageBitmap? = null
}

/** The avatar button and its menu. [onStatistics] and [signOut] are left out of the menu when null. */
@Composable
fun CurodavAvatarMenu(onSettings: () -> Unit, onStatistics: (() -> Unit)? = null, signOut: CurodavSignOut? = null) {
    val context = LocalContext.current
    val connection = remember { ConnectionStore(context).load() }
    val key = connection?.baseUrl.orEmpty()
    val person by produceState(if (AvatarCache.key == key) AvatarCache.name to AvatarCache.picture else null, key) {
        if (connection == null || AvatarCache.key == key) return@produceState
        val (name, bytes) = connection.person() ?: return@produceState
        val picture = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        AvatarCache.key = key; AvatarCache.name = name; AvatarCache.picture = picture
        value = name to picture
    }
    var open by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                val picture = person?.second
                if (picture != null) Image(picture, "Your menu", Modifier.size(32.dp), contentScale = ContentScale.Crop)
                else Text(person?.first?.firstOrNull()?.uppercase() ?: "", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleMedium)
            }
        }
        DropdownMenu(open, { open = false }) {
            // Whose account this is, and on which server, above what can be done with it.
            val who = person?.first.orEmpty()
            val host = runCatching { android.net.Uri.parse(key).host }.getOrNull().orEmpty()
            if (who.isNotBlank() || host.isNotBlank()) {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (who.isNotBlank()) Text(who, style = MaterialTheme.typography.titleSmall)
                    if (host.isNotBlank()) Text(host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.HorizontalDivider()
            }
            DropdownMenuItem({ Text("Settings") }, { open = false; onSettings() }, leadingIcon = { Icon(Icons.Outlined.Settings, null) })
            if (onStatistics != null) DropdownMenuItem({ Text("Statistics") }, { open = false; onStatistics() }, leadingIcon = { Icon(Icons.Outlined.BarChart, null) })
            if (signOut != null) DropdownMenuItem({ Text("Sign out") }, { open = false; leaving = true }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Logout, null) })
        }
    }
    if (leaving && signOut != null) CurodavSignOutDialog(signOut) { leaving = false }
}

/** What the avatar menu does in this app: set once when the app starts (MainActivity.onCreate). */
class CurodavAvatarActions(val onSettings: () -> Unit, val onStatistics: (() -> Unit)? = null, val signOut: () -> CurodavSignOut? = { null })

object CurodavAvatar {
    @Volatile var actions: CurodavAvatarActions? = null
}

/** The right end of every header: the bell, then the avatar with its menu (when the app has set [CurodavAvatar.actions]). */
@Composable
fun CurodavHeaderEnd() {
    CurodavBell()
    CurodavAvatar.actions?.let { a -> CurodavAvatarMenu(a.onSettings, a.onStatistics, a.signOut()) }
}
