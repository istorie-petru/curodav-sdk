package org.curodav.design

import android.graphics.BitmapFactory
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** The user's picture and name at the top of an app's settings. `load` gives the name and the picture's bytes; nothing is shown until it does. */
@Composable
fun CurodavProfileRow(key: Any?, load: suspend () -> Pair<String, ByteArray?>?) {
    val person by produceState<Pair<String, ByteArray?>?>(null, key) { value = load() }
    val (name, bytes) = person ?: return
    val picture = remember(bytes) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    ListItem(
        headlineContent = { Text(name.ifBlank { "Your profile" }) },
        supportingContent = { Text("Change it in Curodav on the web, Settings, Profile") },
        leadingContent = {
            Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                if (picture != null) Image(picture, null, Modifier.size(48.dp), contentScale = ContentScale.Crop)
                else Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}
