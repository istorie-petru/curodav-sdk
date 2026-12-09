package org.curodav.plack

import org.curodav.design.CurodavSheet
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavSpacing
import org.curodav.sdk.Citation

fun copy(context: Context, copied: Copied) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newHtmlText("Citation", copied.text, copied.html))
}

/** Shows what will be copied, with the page or chapter open to correction. `page` is null where there are no pages to name. */
@Composable
fun CiteSheet(citation: Citation?, quote: String, page: String, chapter: String, onDismiss: () -> Unit, onCopied: () -> Unit) {
    val context = LocalContext.current
    var number by remember { mutableStateOf(page) }
    var part by remember { mutableStateOf(chapter) }
    CurodavSheet(if (quote.isEmpty()) "Copy page citation" else "Copy with citation", onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            if (citation == null) {
                Text("The citation has not arrived from the server yet. Connect once and open this book again.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            OutlinedTextField(number, { number = it }, label = { Text("Page") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (chapter.isNotEmpty()) OutlinedTextField(part, { part = it }, label = { Text("Chapter (used when no page is given)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val copied = Citing.note(citation, quote, number, part)
            Text(copied.text, style = MaterialTheme.typography.bodySmall)
            CurodavButton("Copy", { copy(context, copied); onCopied() }, Modifier.fillMaxWidth())
        }
    }
}
