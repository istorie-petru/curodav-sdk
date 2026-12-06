/** One article: its title and first lines, and the whole page on request, read as plain paragraphs. */
package org.curodav.feeds

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTopBar
import org.curodav.feeds.data.Format
import org.curodav.feeds.data.Readable
import org.curodav.sdk.FeedItem

private sealed interface Page {
    data object Idle : Page
    data object Loading : Page
    data class Done(val paragraphs: List<String>) : Page
    data class Failed(val why: String) : Page
}

/** The page, downloaded on the phone with a size limit; the server is not asked and nothing is kept. */
private suspend fun download(address: String): String = withContext(Dispatchers.IO) {
    val url = URL(address)
    require(url.protocol == "https" || url.protocol == "http") { "Not a web address" }
    val connection = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 12000; instanceFollowRedirects = true; setRequestProperty("User-Agent", "Mozilla/5.0 (Android) CurodavFeeds") }
    try { connection.inputStream.use { it.readNBytes(3 * 1024 * 1024).toString(Charsets.UTF_8) } } finally { connection.disconnect() }
}

@Composable
fun ReaderScreen(item: FeedItem?, model: FeedsViewModel) {
    val context = LocalContext.current
    if (item == null) { LaunchedEffect(Unit) { model.back() }; return }
    var page by remember(item.uid) { mutableStateOf<Page>(Page.Idle) }
    LaunchedEffect(page) {
        if (page == Page.Loading) page = try { Readable.extract(download(item.link)).let { if (it.isEmpty()) Page.Failed("No readable text was found. Open the page instead.") else Page.Done(it) } }
            catch (e: Exception) { Page.Failed(if (e is java.io.IOException) "The page could not be loaded" else "Could not read the page") }
    }
    Scaffold(topBar = {
        CurodavTopBar("", onBack = model::back) {
            IconButton({ model.mark(item.uid, starred = !item.starred) }) { Icon(if (item.starred) Icons.Filled.Star else Icons.Filled.StarBorder, "Star") }
            IconButton({ model.mark(item.uid, read = false); model.back() }) { Icon(Icons.Filled.MarkEmailUnread, "Mark unread") }
            IconButton({ context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, item.link), null)) }) { Icon(Icons.Filled.Share, "Share") }
            IconButton({ openPage(context, item.link) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in the browser") }
        }
    }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            val label = item.keyword.ifBlank { item.source_title }
            if (label.isNotBlank()) Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(item.title, style = MaterialTheme.typography.headlineSmall)
            Text(listOf(item.source_title, item.author, Format.ago(item.published)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (val p = page) {
                is Page.Done -> p.paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Page.Loading -> Text("Loading the page…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    if (item.summary.isNotBlank()) Text(item.summary, style = MaterialTheme.typography.bodyLarge)
                    (p as? Page.Failed)?.let { Text(it.why, color = MaterialTheme.colorScheme.error) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                        if (item.link.isNotBlank()) CurodavButton("Read the whole article", { page = Page.Loading })
                    }
                }
            }
        }
    }
}
