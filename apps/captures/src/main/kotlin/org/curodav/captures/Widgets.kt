/**
 * Home screen widgets: "On this day" (pictures taken on today's date in earlier years, one at a time, the next every half hour or on a
 * tap of its arrow) and "Newest" (a mosaic of the latest). Both read a small file kept for them, asked of the server again when it is
 * from another day or older than six hours, so they work offline with what they last saw.
 */
package org.curodav.captures

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.curodav.captures.data.Logic
import org.curodav.design.CurodavApp
import org.curodav.design.CurodavWidgetTheme
import org.curodav.design.WidgetEmpty
import org.curodav.design.WidgetSizes
import org.curodav.design.WidgetStep
import org.curodav.design.widgetCorners
import org.curodav.design.widgetStep
import org.curodav.sdk.Capture
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.captureMonths
import org.curodav.sdk.captureTimeline
import java.io.File
import java.time.LocalDate

/** A tap on an On this day picture opens that day's pictures. */
const val DAY_LINK = "curodav-captures://day/"

private val json = Json { ignoreUnknownKeys = true }
private const val STALE = 6 * 60 * 60_000L

/** What the widgets show, kept between their redraws: today's date it was made for, the earlier-years pictures and the newest. */
@Serializable
data class WidgetData(val day: String = "", val earlier: List<Capture> = emptyList(), val newest: List<Capture> = emptyList(), val connected: Boolean = true)

suspend fun widgetData(context: Context, force: Boolean = false): WidgetData {
    val connection = ConnectionStore(context).load() ?: return WidgetData(connected = false)
    val cache = File(context.filesDir, "captures/widgets.json")
    val kept = runCatching { json.decodeFromString(WidgetData.serializer(), cache.readText()) }.getOrNull()
    val today = LocalDate.now()
    if (!force && kept != null && kept.day == today.toString() && System.currentTimeMillis() - cache.lastModified() < STALE) return kept
    val client = CurodavClient(connection)
    try {
        val fresh = withTimeoutOrNull(15_000) {
            val months = client.captureMonths().map { it.month }
            // One small page per earlier year that has anything in this month; most libraries span a handful of years.
            val earlier = Logic.onThisDay(months, today).take(12).flatMap { d -> client.captureTimeline(limit = 12, filters = mapOf("from" to d, "to" to d)).items }
            WidgetData(today.toString(), earlier, client.captureTimeline(limit = 12).items)
        }
        if (fresh != null) {
            cache.parentFile?.mkdirs(); cache.writeText(json.encodeToString(WidgetData.serializer(), fresh))
            return fresh
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
    } finally { client.close() }
    return kept ?: WidgetData(today.toString())
}

private suspend fun bitmaps(context: Context, items: List<Capture>, side: Int): List<Pair<Capture, Bitmap?>> {
    val connection = ConnectionStore(context).load() ?: return emptyList()
    val client = CurodavClient(connection)
    return try {
        val pictures = pictureLoader(context, client)
        items.map { item ->
            // Widgets cross into the launcher's process, which cannot take hardware bitmaps.
            item to runCatching {
                (pictures.loader.execute(ImageRequest.Builder(context).data(pictures.url(item.uid, side)).size(side, side).allowHardware(false).build()) as? SuccessResult)
                    ?.image?.toBitmap()
            }.getOrNull()
        }
    } finally { client.close() }
}

private fun openDay(context: Context, day: String): Action = actionStartActivity(
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(DAY_LINK + day)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

private fun openApp(context: Context): Action = actionStartActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** How many times the arrow was tapped; kept in the widget's own state so a tap redraws it. */
private val Turn = intPreferencesKey("turn")

class DayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = widgetData(context)
        val today = LocalDate.now()
        // Every earlier picture is fetched once per redraw; the arrow and the half hour only move along them.
        val shown = bitmaps(context, data.earlier.take(12), 600)
        provideContent {
            val turn = currentState<Preferences>()[Turn] ?: 0
            val at = if (shown.isEmpty()) 0 else Math.floorMod(System.currentTimeMillis() / 1_800_000 + turn, shown.size.toLong()).toInt()
            CurodavWidgetTheme(CurodavApp.Captures) { Content(context, data.connected, shown.getOrNull(at), shown.size, today) }
        }
    }

    @Composable
    private fun Content(context: Context, connected: Boolean, shown: Pair<Capture, Bitmap?>?, count: Int, today: LocalDate) {
        val base = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surfaceVariant).widgetCorners()
        Box(base.clickable(shown?.let { openDay(context, it.first.taken_day) } ?: openApp(context)), contentAlignment = Alignment.BottomStart) {
            when {
                !connected -> WidgetEmpty("Open Curodav Captures to connect")
                shown == null -> WidgetEmpty("Nothing from this day in earlier years")
                shown.second != null -> Image(ImageProvider(shown.second!!), shown.first.name.ifBlank { "Picture" }, GlanceModifier.fillMaxSize().widgetCorners(),
                    contentScale = ContentScale.Crop)
                else -> WidgetEmpty(Logic.yearsAgo(shown.first.taken_day, today))
            }
            if (shown != null && widgetStep() != WidgetStep.Tiny) Row(GlanceModifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.background(GlanceTheme.colors.surface).cornerRadius(12.dp).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text(Logic.yearsAgo(shown.first.taken_day, today), style = TextStyle(color = GlanceTheme.colors.onSurface))
                }
                Box(GlanceModifier.defaultWeight()) {}
                if (count > 1) Box(GlanceModifier.clickable(actionRunCallback<NextDayPicture>())) {
                    Box(GlanceModifier.size(36.dp).background(GlanceTheme.colors.surface).cornerRadius(18.dp), contentAlignment = Alignment.Center) {
                        Image(ImageProvider(R.drawable.ic_widget_next), "Another picture", GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface))
                    }
                }
            }
        }
    }
}

class NextDayPicture : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { it[Turn] = (it[Turn] ?: 0) + 1 }
        DayWidget().update(context, glanceId)
    }
}

/** The newest pictures and videos, as many as the size holds. */
class NewestWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = widgetData(context)
        val tiles = bitmaps(context, data.newest.take(9), 300)
        provideContent { CurodavWidgetTheme(CurodavApp.Captures) { Content(context, data.connected, tiles) } }
    }

    @Composable
    private fun Content(context: Context, connected: Boolean, tiles: List<Pair<Capture, Bitmap?>>) {
        Box(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).widgetCorners().padding(6.dp).clickable(openApp(context))) {
            if (!connected) WidgetEmpty("Open Curodav Captures to connect")
            else if (tiles.isEmpty()) WidgetEmpty("No pictures yet")
            else {
                val (columns, rows) = when (widgetStep()) {
                    WidgetStep.Tiny -> 1 to 1
                    WidgetStep.Wide -> 2 to 1
                    WidgetStep.Small -> 2 to 2
                    WidgetStep.Long -> 4 to 1
                    WidgetStep.Medium -> 4 to 2
                    WidgetStep.Tall -> 3 to 2
                    WidgetStep.Full -> 3 to 3
                }
                Column(GlanceModifier.fillMaxSize()) {
                    tiles.take(columns * rows).chunked(columns).forEach { line ->
                        Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                            line.forEach { (item, bitmap) ->
                                Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(2.dp).clickable(openDay(context, item.taken_day))) {
                                    if (bitmap != null) Image(ImageProvider(bitmap), item.name.ifBlank { "Picture" }, GlanceModifier.fillMaxSize().cornerRadius(14.dp), contentScale = ContentScale.Crop)
                                    else Box(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surfaceVariant).cornerRadius(14.dp)) {}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

class DayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = DayWidget() }

class NewestWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = NewestWidget() }

/** Redraws the widgets after new pictures arrived (an upload or a backup run), asking the server again. */
fun refreshWidgets(context: Context) {
    val app = context.applicationContext
    val manager = AppWidgetManager.getInstance(app)
    if (listOf(DayWidgetReceiver::class.java, NewestWidgetReceiver::class.java).all { manager.getAppWidgetIds(ComponentName(app, it)).isEmpty() }) return
    CoroutineScope(Dispatchers.Default).launch { runCatching { widgetData(app, force = true); DayWidget().updateAll(app); NewestWidget().updateAll(app) } }
}

