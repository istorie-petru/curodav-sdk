/** Following, changing and dropping feeds, and saving links, from the phone. */
package org.curodav.feeds

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavSegments
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.feeds.data.Format
import org.curodav.sdk.FeedSource
import org.curodav.sdk.SavedLink

private val Importance = listOf("high" to "High", "medium" to "Medium", "low" to "Low")

/** A new feed when [source] is null; otherwise its name, keyword and importance, and the way to stop following it. */
@Composable
fun SourceSheet(source: FeedSource?, keywords: List<String>, working: Boolean, model: FeedsViewModel, close: () -> Unit) {
    var address by remember { mutableStateOf(source?.url ?: "https://") }
    var title by remember { mutableStateOf(source?.title.orEmpty()) }
    var keyword by remember { mutableStateOf(source?.keyword.orEmpty()) }
    var importance by remember { mutableStateOf(source?.importance ?: "medium") }
    var dropping by remember { mutableStateOf(false) }
    CurodavSheet(if (source == null) "Follow a feed" else "Edit feed", close) {
        if (source == null) OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Address of the feed or the site") }, singleLine = true,
            supportingText = { Text("A site's own address is enough when it points to its feed") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next))
        else {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            Text(source.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(keyword, { keyword = it }, Modifier.fillMaxWidth(), label = { Text("Keyword (groups feeds together)") }, singleLine = true)
        Choices(keywords, keyword) { keyword = it }
        Text("Importance", style = MaterialTheme.typography.labelLarge)
        CurodavSegments(Importance, importance, { importance = it })
        Text(Format.importance(importance), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        val ready = !working && (source != null || Format.webAddress(address) != null) && (source == null || title.isNotBlank())
        CurodavButton(if (source == null) "Follow" else "Save", {
            if (source == null) model.addSource(address, keyword, importance, close) else model.changeSource(source.uid, title, keyword, importance, close)
        }, Modifier.fillMaxWidth(), enabled = ready)
        if (source != null) CurodavButton("Stop following", { dropping = true }, Modifier.fillMaxWidth(), enabled = !working, danger = true)
    }
    if (dropping && source != null) CurodavConfirmDialog("Stop following ${source.title}?", "Its articles go too, apart from the starred ones.", "Stop following",
        { dropping = false; model.deleteSource(source.uid, close) }, { dropping = false }, danger = true)
}

/** A new link when [link] is null; otherwise its fields and Delete. */
@Composable
fun LinkSheet(link: SavedLink?, keywords: List<String>, working: Boolean, model: FeedsViewModel, close: () -> Unit) {
    var address by remember { mutableStateOf(link?.url ?: "https://") }
    var title by remember { mutableStateOf(link?.title.orEmpty()) }
    var words by remember { mutableStateOf(link?.keywords?.joinToString(", ").orEmpty()) }
    var note by remember { mutableStateOf(link?.note.orEmpty()) }
    var deleting by remember { mutableStateOf(false) }
    CurodavSheet(if (link == null) "Save a link" else "Edit link", close) {
        OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Address") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next))
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true,
            supportingText = if (link == null) ({ Text("Left empty, the page's own title is used") }) else null)
        OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth(), label = { Text("Keywords, separated by commas") }, singleLine = true)
        Choices(keywords, "") { k -> words = Format.addKeyword(words, k) }
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, minLines = 2)
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        val list = Format.keywords(words)
        CurodavButton("Save", {
            if (link == null) model.addLink(address, title, list, note, close) else model.changeLink(link.uid, address, title, list, note, close)
        }, Modifier.fillMaxWidth(), enabled = !working && Format.webAddress(address) != null)
        if (link != null) CurodavButton("Delete", { deleting = true }, Modifier.fillMaxWidth(), enabled = !working, danger = true)
    }
    if (deleting && link != null) CurodavConfirmDialog("Delete this link?", link.title.ifBlank { link.url }, "Delete",
        { deleting = false; model.deleteLink(link.uid, close) }, { deleting = false }, danger = true)
}

/** The keywords already in use, one tap away. */
@Composable
private fun Choices(keywords: List<String>, selected: String, pick: (String) -> Unit) {
    if (keywords.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
        keywords.forEach { k -> FilterChip(k.equals(selected, ignoreCase = true), { pick(k) }, { Text(k) }) }
    }
}
