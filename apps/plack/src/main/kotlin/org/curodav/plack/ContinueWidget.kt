package org.curodav.plack

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.curodav.design.CurodavWidgetTheme
import org.curodav.design.WidgetEmpty
import org.curodav.design.WidgetLine
import org.curodav.design.WidgetPanel
import org.curodav.design.WidgetSizes
import org.curodav.design.WidgetStep
import org.curodav.design.WidgetTitle
import org.curodav.design.widgetStep
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.MediaItem
import org.curodav.sdk.coverUrl
import java.io.File

/** A book being read, with its cover when the phone has it. */
private class Reading(val item: MediaItem, val cover: Bitmap?)

private fun read(context: Context, uid: String): Action = actionStartActivity(
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("curodav-plack://read/$uid")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/**
 * Continue reading: the current book's cover when small, then its title and progress, and at the full size the
 * books in progress after it. A tap opens the book where it was left.
 */
class ContinueWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val connection = ConnectionStore(context).load()
        val items = runCatching { Json { ignoreUnknownKeys = true }.decodeFromString(ListSerializer(MediaItem.serializer()), File(context.filesDir, "catalogue.json").readText()) }.getOrDefault(emptyList())
        val going = items.filter { (it.read_fraction ?: 0.0) in 0.0001..0.995 }.sortedByDescending { it.read_at.orEmpty() }.take(4)
        val reading = if (connection == null) null else {
            val client = CurodavClient(connection)
            try {
                val loader = covers(context, client).loader
                going.map { item ->
                    val bitmap = if (item.cover.isEmpty()) null else runCatching {
                        (loader.execute(ImageRequest.Builder(context).data(client.coverUrl(item.uid, item.cover, 300)).size(300, 450).build()) as? SuccessResult)?.image?.toBitmap()
                    }.getOrNull()
                    Reading(item, bitmap)
                }
            } finally { client.close() }
        }
        provideContent { CurodavWidgetTheme(org.curodav.design.CurodavApp.Plack) { Content(context, reading) } }
    }

    @Composable
    private fun Content(context: Context, reading: List<Reading>?) {
        val first = reading?.firstOrNull()
        WidgetPanel(first?.let { read(context, it.item.uid) }) {
            when {
                reading == null -> WidgetEmpty("Open Curodav Plack to connect")
                first == null -> WidgetEmpty("No book in progress")
                else -> when (val step = widgetStep()) {
                    WidgetStep.Tiny, WidgetStep.Small -> Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Cover(first, GlanceModifier.defaultWeight().fillMaxWidth())
                        Spacer(GlanceModifier.height(4.dp))
                        LinearProgressIndicator((first.item.read_fraction ?: 0.0).toFloat(), GlanceModifier.fillMaxWidth().height(4.dp),
                            color = GlanceTheme.colors.primary, backgroundColor = GlanceTheme.colors.surfaceVariant)
                        if (step == WidgetStep.Small) WidgetLine("${percent(first)} · ${first.item.title}", secondary = true, size = 11.sp)
                    }
                    WidgetStep.Wide, WidgetStep.Long, WidgetStep.Medium -> Book(context, first, step != WidgetStep.Wide)
                    else -> Column(GlanceModifier.fillMaxSize()) {
                        WidgetTitle("Continue reading")
                        Spacer(GlanceModifier.height(6.dp))
                        Box(GlanceModifier.fillMaxWidth().height(if (step == WidgetStep.Tall) 110.dp else 120.dp)) { Book(context, first, true) }
                        reading.drop(1).take(if (step == WidgetStep.Tall) 1 else 3).forEach { r ->
                            Spacer(GlanceModifier.height(6.dp))
                            Row(GlanceModifier.fillMaxWidth().clickable(read(context, r.item.uid)), verticalAlignment = Alignment.CenterVertically) {
                                Column(GlanceModifier.defaultWeight()) {
                                    WidgetLine(r.item.title)
                                    WidgetLine(r.item.authors.joinToString(", "), secondary = true, size = 11.sp)
                                }
                                Text(percent(r), style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp))
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Book(context: Context, r: Reading, details: Boolean) {
        Row(GlanceModifier.fillMaxSize().clickable(read(context, r.item.uid)), verticalAlignment = Alignment.CenterVertically) {
            Cover(r, GlanceModifier.fillMaxHeight().width(if (details) 72.dp else 40.dp))
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                WidgetLine(r.item.title, maxLines = if (details) 2 else 1)
                if (details) WidgetLine(r.item.authors.joinToString(", "), secondary = true, size = 12.sp)
                Spacer(GlanceModifier.height(4.dp))
                LinearProgressIndicator((r.item.read_fraction ?: 0.0).toFloat(), GlanceModifier.fillMaxWidth().height(4.dp),
                    color = GlanceTheme.colors.primary, backgroundColor = GlanceTheme.colors.surfaceVariant)
                WidgetLine(percent(r) + if (details) " read" else "", secondary = true, size = 11.sp)
            }
        }
    }

    @Composable
    private fun Cover(r: Reading, modifier: GlanceModifier) {
        Box(modifier.cornerRadius(8.dp).background(GlanceTheme.colors.secondaryContainer), contentAlignment = Alignment.Center) {
            if (r.cover != null) Image(ImageProvider(r.cover), r.item.title, GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(r.item.title, GlanceModifier.padding(4.dp), maxLines = 4, style = TextStyle(color = GlanceTheme.colors.onSecondaryContainer, fontSize = 10.sp))
        }
    }

    private fun percent(r: Reading) = "${((r.item.read_fraction ?: 0.0) * 100).toInt()} %"

    companion object {
        fun refresh(context: Context) {
            val app = context.applicationContext
            CoroutineScope(Dispatchers.Default).launch { runCatching { ContinueWidget().updateAll(app) } }
        }
    }
}

class ContinueWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = ContinueWidget() }
