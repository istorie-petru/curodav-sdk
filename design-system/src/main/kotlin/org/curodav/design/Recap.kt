/** The screen every app shows its yearly (or monthly) keepsake on: the PDF's own pages, to save or share. */
package org.curodav.design

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RecapProvider : FileProvider()

private class Made(val file: File, val pages: List<Bitmap>)

private fun make(context: Context, wrapped: Wrapped): Made {
    val folder = File(context.cacheDir, "recap").apply { mkdirs() }
    val file = File(folder, wrapped.fileName)
    file.outputStream().use { writeWrapped(wrapped, it) }
    // The pages shown are read back from the file, so what is seen is what is saved.
    val pages = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
        (0 until pdf.pageCount).map { i ->
            pdf.openPage(i).use { page ->
                val bitmap = Bitmap.createBitmap(1080, 1080 * page.height / page.width, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }
    return Made(file, pages)
}

/**
 * `wrapped` is null while the figures are fetched (`ready` false), or when there is nothing to tell (`ready` true).
 * The PDF is made on the phone and leaves it only when saved or shared.
 */
@Composable
fun CurodavWrappedScreen(
    title: String, periods: List<Pair<String, String>>, period: String, onPeriod: (String) -> Unit, wrapped: Wrapped?, ready: Boolean,
    onClose: () -> Unit, problem: String? = null,
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val made by produceState<Made?>(null, wrapped) {
        value = null
        value = wrapped?.let { w -> withContext(Dispatchers.IO) { runCatching { make(context, w) }.getOrNull() } }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { target ->
        val file = made?.file
        if (target != null && file != null) scope.launch(Dispatchers.IO) {
            runCatching { context.contentResolver.openOutputStream(target)?.use { out -> file.inputStream().use { it.copyTo(out) } } }
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxSize()) {
            CurodavTopBar(title, onBack = onClose)
            Row(Modifier.padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                periods.forEach { (key, label) -> FilterChip(period == key, { onPeriod(key) }, { Text(label) }) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val shown = made
                when {
                    problem != null -> Text(problem, Modifier.align(Alignment.Center).padding(CurodavSpacing.Xl))
                    ready && wrapped == null -> Text("Nothing to look back on yet.", Modifier.align(Alignment.Center).padding(CurodavSpacing.Xl))
                    shown == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg)) {
                        itemsIndexed(shown.pages) { i, page ->
                            Image(page.asImageBitmap(), "Page ${i + 1} of ${shown.pages.size}", Modifier.fillMaxWidth().aspectRatio(page.width.toFloat() / page.height).shadow(4.dp),
                                contentScale = ContentScale.Fit)
                        }
                    }
                }
            }
            if (made != null && wrapped != null) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                OutlinedButton({ save.launch(wrapped.fileName) }, Modifier.weight(1f)) { Icon(Icons.Filled.Download, null); Text("  Save PDF") }
                Button({ made?.let { share(context, it.file) } }, Modifier.weight(1f)) { Icon(Icons.Filled.Share, null); Text("  Share") }
            }
        }
    }
}

private fun share(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".recap", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    runCatching { context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Settings > Statistics in an app without figures of its own on screen: the way to the year in review. */
@Composable
fun CurodavStatisticsPage(review: String, back: () -> Unit, open: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        CurodavTopBar("Statistics", onBack = back)
        CurodavRecapCard(review, open, Modifier.padding(CurodavSpacing.Lg))
    }
}

/** The card that leads to the year in review. */
@Composable
fun CurodavRecapCard(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, line: String = "A keepsake, ready to save") {
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.padding(CurodavSpacing.Lg), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(line, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Filled.AutoAwesome, null)
        }
    }
}
