package org.curodav.plack

import org.curodav.design.CurodavSheet
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import org.curodav.design.CurodavAction
import org.curodav.sdk.Definition
import org.curodav.sdk.Lookup
import org.curodav.sdk.define

/** What the selected words mean, then the sources switched on in the web reader's settings, opened in the browser. */
@Composable
fun LookupSheet(words: String, sources: List<Lookup>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val client = LocalCovers.current?.client
    // Null while asking; an empty answer when offline, on an older server or for words it does not know.
    val found by produceState<Definition?>(null, words) {
        value = runCatching { client!!.define(words, java.util.Locale.getDefault().language) }
            .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; Definition() }
    }
    CurodavSheet("Look up “${words.take(40)}”", onDismiss) {
        val answer = found
        if (answer == null) CircularProgressIndicator()
        else {
            answer.entries.forEach { meaning ->
                if (meaning.pos.isNotEmpty()) Text(meaning.pos, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                meaning.defs.forEachIndexed { i, text -> Text("${i + 1}. $text", style = MaterialTheme.typography.bodyMedium) }
            }
            if (answer.summary.isNotEmpty()) Text(answer.summary, style = MaterialTheme.typography.bodyMedium)
            if (answer.source.isNotEmpty()) Text("From ${answer.source}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
