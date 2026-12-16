package org.curodav.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.curodav.sdk.ConnectionStore

/**
 * The user's picture and name at the top of an app's settings. It shows in the first frame from the copy the avatar keeps
 * on the phone (the same one the header uses), and follows the server's once it has been asked. [key] and [load] are kept
 * for the apps that pass them; the shared copy is asked only once per run.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun CurodavProfileRow(key: Any?, load: suspend () -> Pair<String, ByteArray?>?) {
    val context = LocalContext.current
    val connection = remember { ConnectionStore(context).load() }
    val person = rememberPerson(context, connection)
    val picture = person?.picture
    ListItem(
        headlineContent = { Text(person?.name?.ifBlank { null } ?: "Your profile") },
        supportingContent = { Text("Changed on the web, in Profile", maxLines = 1) },
        leadingContent = {
            Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                if (picture != null) Image(picture, null, Modifier.size(48.dp), contentScale = ContentScale.Crop)
                else Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}
