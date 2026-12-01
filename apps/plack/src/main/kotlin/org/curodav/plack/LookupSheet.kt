package org.curodav.plack

import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import org.curodav.design.CurodavAction
import org.curodav.sdk.Lookup

/** The selected words in one of the sources switched on in the web reader's settings, opened in the browser. */
@Composable
fun LookupSheet(words: String, sources: List<Lookup>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ReaderSheet("Look up “${words.take(40)}”", onDismiss) {
        if (sources.isEmpty()) Text("No sources yet. Connect to the server once, or switch some on in the web app's reader settings.")
        sources.forEach { source ->
            CurodavAction(source.name, Icons.Filled.Search) {
                val address = Uri.parse(source.address(words))
                if (address.scheme == "https" || address.scheme == "http") runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, address)) }
                onDismiss()
            }
        }
    }
}
