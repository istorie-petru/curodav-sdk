/**
 * Home screen widgets: one picture that changes every half hour, and a mosaic of the newest ones. Both read the kept
 * collection, and neither ever shows a sensitive picture, whatever mode the app is in.
 */
package org.curodav.pineart

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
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
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.curodav.design.CurodavWidgetTheme
import org.curodav.design.widgetCorners
import org.curodav.design.WidgetEmpty
import org.curodav.design.WidgetStep
import org.curodav.design.WidgetSizes
import org.curodav.design.widgetStep
import org.curodav.pineart.data.Logic
import org.curodav.sdk.ArtCollection
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.Picture
import org.curodav.sdk.art
import org.curodav.sdk.pictureUrl

/** A tap on a picture opens it in the app. */
const val PICTURE_LINK = "curodav-pineart://picture/"

private val json = Json { ignoreUnknownKeys = true }
private const val STALE = 6 * 60 * 60_000L

/** The kept collection; one older than six hours is asked for again, so new pictures show without opening the app. */
suspend fun widgetArt(context: Context): ArtCollection? {
    val connection = ConnectionStore(context).load() ?: return null
    val cache = File(context.filesDir, "art.json")
    if (System.currentTimeMillis() - cache.lastModified() > STALE) {
        val client = CurodavClient(connection)
        try {
            withTimeoutOrNull(8_000) { client.art(sensitive = false) }?.let { cache.writeText(json.encodeToString(ArtCollection.serializer(), Logic.keepable(it))) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
        } finally { client.close() }
    }
    return runCatching { json.decodeFromString(ArtCollection.serializer(), cache.readText()) }.getOrDefault(ArtCollection())
}

/** The pictures a widget may show: everything, or one board's, never a sensitive one. */
fun widgetPictures(art: ArtCollection, board: String): List<Picture> {
    val chosen = art.boards.firstOrNull { it.uid == board }
    val byUid = art.items.associateBy { it.uid }
    val among = if (chosen == null) art.items else chosen.items.mapNotNull { byUid[it] }
    return Logic.visible(among, art.keywords, false)
}

private suspend fun bitmaps(context: Context, pictures: List<Picture>, side: Int): List<Pair<Picture, Bitmap?>> {
    val connection = ConnectionStore(context).load() ?: return emptyList()
    val client = CurodavClient(connection)
    return try {
        val loader = covers(context, client).loader
        pictures.map { p ->
            // Widgets cross into the launcher's process, which cannot take hardware bitmaps.
            p to runCatching { (loader.execute(ImageRequest.Builder(context).data(client.pictureUrl(p, side)).size(side, side).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap() }.getOrNull()
        }
    } finally { client.close() }
}

/**
 * The picture widget draws every size at once. They share one load and one bitmap, so the picture is fetched once and
 * travels to the launcher once.
 */
private val loading = Mutex()
private var last: Pair<String, Pair<Picture, Bitmap?>>? = null

private suspend fun single(context: Context, picture: Picture): Pair<Picture, Bitmap?>? = loading.withLock {
    val key = picture.uid + picture.version
    last?.takeIf { it.first == key && it.second.second != null }?.second
        ?: bitmaps(context, listOf(picture), 600).firstOrNull()?.also { last = key to it }
}

private fun open(context: Context, uid: String): Action = actionStartActivity(
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(PICTURE_LINK + uid)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

private fun app(context: Context): Action = actionStartActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** The board each picture widget shows; empty for the whole collection. */
object WidgetChoice {
    private fun prefs(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    fun board(context: Context, widget: Int): String = prefs(context).getString("board:$widget", "").orEmpty()
    fun set(context: Context, widget: Int, board: String) = prefs(context).edit().putString("board:$widget", board).apply()
    fun forget(context: Context, widget: Int) = prefs(context).edit().remove("board:$widget").apply()
}

/** How many times "another one" was tapped; kept in the widget's own state so a tap redraws it. */
private val Turn = intPreferencesKey("turn")

class PictureWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widget = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val art = widgetArt(context)
        val pictures = art?.let { widgetPictures(it, WidgetChoice.board(context, widget)) }.orEmpty()
        // A fixed shuffle, so each half hour and each tap moves one step on.
        val order = pictures.shuffled(kotlin.random.Random(widget + 1L))
        provideContent {
            val turn = currentState<Preferences>()[Turn] ?: 0
            val at = if (order.isEmpty()) 0 else Math.floorMod(System.currentTimeMillis() / 1_800_000 + turn, order.size.toLong()).toInt()
            var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Pair<Picture, Bitmap?>?>(null) }
            androidx.compose.runtime.LaunchedEffect(at, order.size) { shown = order.getOrNull(at)?.let { single(context, it) } }
            CurodavWidgetTheme(org.curodav.design.CurodavApp.Pineart) { Content(context, art != null, order.size, shown) }
        }
    }

    @Composable
    private fun Content(context: Context, connected: Boolean, count: Int, shown: Pair<Picture, Bitmap?>?) {
        val base = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surfaceVariant).widgetCorners()
        Box(base.clickable(shown?.let { open(context, it.first.uid) } ?: app(context)), contentAlignment = Alignment.BottomEnd) {
            when {
                !connected -> WidgetEmpty("Open Curodav Pineart to connect")
                count == 0 -> WidgetEmpty("No pictures to show")
                shown?.second != null -> Image(ImageProvider(shown.second!!), shown.first.title.ifBlank { "Picture" }, GlanceModifier.fillMaxSize().widgetCorners(), contentScale = ContentScale.Crop)
                shown != null -> WidgetEmpty(shown.first.title.ifBlank { "This picture needs the server once" })
            }
            if (count > 1 && widgetStep() != WidgetStep.Tiny) Box(GlanceModifier.padding(8.dp).clickable(actionRunCallback<NextPicture>())) {
                Box(GlanceModifier.size(36.dp).background(GlanceTheme.colors.surface).cornerRadius(18.dp), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(R.drawable.ic_widget_next), "Another picture", GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface))
                }
            }
        }
    }
}

class NextPicture : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { it[Turn] = (it[Turn] ?: 0) + 1 }
        PictureWidget().update(context, glanceId)
    }
}

/** The newest pictures, as many as the size holds. */
class MosaicWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val art = widgetArt(context)
        val newest = art?.let { widgetPictures(it, "") }.orEmpty().sortedByDescending { it.added_at }.take(9)
        val tiles = bitmaps(context, newest, 300)
        provideContent { CurodavWidgetTheme(org.curodav.design.CurodavApp.Pineart) { Content(context, art != null, tiles) } }
    }

    @Composable
    private fun Content(context: Context, connected: Boolean, tiles: List<Pair<Picture, Bitmap?>>) {
        Box(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).widgetCorners().padding(6.dp).clickable(app(context))) {
            if (!connected) WidgetEmpty("Open Curodav Pineart to connect")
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
                            line.forEach { (picture, bitmap) ->
                                Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(2.dp).clickable(open(context, picture.uid))) {
                                    if (bitmap != null) Image(ImageProvider(bitmap), picture.title.ifBlank { "Picture" }, GlanceModifier.fillMaxSize().cornerRadius(14.dp), contentScale = ContentScale.Crop)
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

class PictureWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PictureWidget()
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { WidgetChoice.forget(context, it) }
    }
}

class MosaicWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MosaicWidget() }

/** Redraws the widgets after the collection changed. */
fun refreshWidgets(context: Context) {
    val app = context.applicationContext
    val manager = AppWidgetManager.getInstance(app)
    if (listOf(PictureWidgetReceiver::class.java, MosaicWidgetReceiver::class.java).all { manager.getAppWidgetIds(ComponentName(app, it)).isEmpty() }) return
    CoroutineScope(Dispatchers.Default).launch { runCatching { PictureWidget().updateAll(app); MosaicWidget().updateAll(app) } }
}
