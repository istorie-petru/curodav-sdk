package org.curodav.feeds

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.curodav.design.CurodavApp
import org.curodav.design.CurodavWidgetTheme
import org.curodav.design.WidgetEmpty
import org.curodav.design.WidgetLine
import org.curodav.design.WidgetPanel
import org.curodav.design.WidgetSizes
import org.curodav.design.WidgetStep
import org.curodav.design.WidgetTitle
import org.curodav.design.widgetStep
import org.curodav.feeds.data.FeedsStore
import org.curodav.feeds.data.Format
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.FeedItem

private fun app(context: Context): Action = actionStartActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** An article opens in the app's reader, which marks it read. */
private fun article(context: Context, item: FeedItem): Action = actionStartActivity(
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("$ITEM_LINK${item.uid}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** The address a widget opens an article with. */
const val ITEM_LINK = "curodav-feeds://item/"

/**
 * Unread articles: the count when tiny, the newest headline in a line, then the newest unread ones with their source
 * and age, as many as the size holds. Articles marked high come first. It reads the copy kept on the phone, with the
 * changes made here and not sent yet already counted.
 */
class FeedsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val connected = ConnectionStore(context).load() != null
        val unread = FeedsStore.get(context).state.value.items.filter { !it.read }
            .sortedWith(compareByDescending<FeedItem> { it.importance == "high" }.thenByDescending { it.published })
        provideContent { CurodavWidgetTheme(CurodavApp.Feeds) { WidgetPanel(app(context)) { Content(context, connected, unread) } } }
    }

    @Composable
    private fun Content(context: Context, connected: Boolean, unread: List<FeedItem>) {
        if (!connected) { WidgetEmpty("Open Curodav Feeds to connect"); return }
        val step = widgetStep()
        val count = if (unread.size == 1) "1 unread" else "${unread.size} unread"
        when (step) {
            WidgetStep.Tiny -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${unread.size}", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 18.sp, fontWeight = FontWeight.Bold))
                WidgetLine("unread", secondary = true, size = 11.sp)
            }
            WidgetStep.Wide, WidgetStep.Long -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                WidgetTitle(count)
                WidgetLine(unread.firstOrNull()?.title?.ifBlank { null } ?: "All caught up", secondary = unread.isEmpty())
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                WidgetTitle(if (unread.isEmpty()) "Feeds" else "Feeds, $count")
                Spacer(GlanceModifier.height(4.dp))
                if (unread.isEmpty()) WidgetLine("All caught up", secondary = true)
                val rows = when (step) { WidgetStep.Small, WidgetStep.Medium -> 2; WidgetStep.Tall -> 3; else -> 5 }
                // Two lines each: the headline, then where it is from and how old it is.
                unread.take(rows).forEach { item ->
                    Column(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(article(context, item))) {
                        WidgetLine(item.title.ifBlank { item.link })
                        Row { WidgetLine(listOf(item.source_title, Format.ago(item.published)).filter { it.isNotBlank() }.joinToString(" · "), secondary = true, size = 11.sp) }
                    }
                }
                if (unread.size > rows) WidgetLine("and ${unread.size - rows} more", secondary = true, size = 11.sp)
            }
        }
    }

    companion object {
        fun refresh(context: Context) {
            val app = context.applicationContext
            CoroutineScope(Dispatchers.Default).launch { runCatching { FeedsWidget().updateAll(app) } }
        }
    }
}

class FeedsWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = FeedsWidget() }
