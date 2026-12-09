/** Home screen widgets: a button that opens a new entry, and the month. */
package org.curodav.purse

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.curodav.design.CurodavApp
import org.curodav.design.CurodavWidgetTheme
import org.curodav.design.widgetCorners
import org.curodav.design.WidgetEmpty
import org.curodav.design.WidgetLine
import org.curodav.design.WidgetPanel
import org.curodav.design.WidgetSizes
import org.curodav.design.WidgetStep
import org.curodav.design.WidgetTitle
import org.curodav.design.widgetStep
import org.curodav.purse.data.Amounts
import org.curodav.purse.data.Ledger
import org.curodav.purse.data.Purse
import org.curodav.sdk.ConnectionStore

private fun add(context: Context): Action = actionStartActivity(Intent(context, MainActivity::class.java).setAction(ACTION_ADD).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
private fun open(context: Context): Action = actionStartActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** One tap to a new entry: the plus alone when tiny, with its words when there is room beside it. */
class AddWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            CurodavWidgetTheme(CurodavApp.Purse) {
                Box(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.primaryContainer).widgetCorners().clickable(add(context)), contentAlignment = Alignment.Center) {
                    val worded = widgetStep() != WidgetStep.Tiny
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(ImageProvider(R.drawable.ic_widget_add), "New entry in Purse", GlanceModifier.size(if (worded) 24.dp else 32.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer))
                        if (worded) {
                            Spacer(GlanceModifier.width(8.dp))
                            Text("New entry", maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 15.sp, fontWeight = FontWeight.Medium))
                        }
                    }
                }
            }
        }
    }
}

class MonthWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val connected = ConnectionStore(context).load() != null
        val state = Purse.get(context).state.value
        val hide = Settings.get(context).flow.value.hideInWidget
        val accounts = state.accounts
        val currency = state.kept.overview.currency.takeIf { c -> accounts.any { it.currency == c } } ?: accounts.firstOrNull()?.currency.orEmpty()
        val month = Ledger.month(state.items, accounts, YearMonth.now())[currency] ?: Ledger.Totals()
        fun money(v: Long) = if (hide) "••••" else Amounts.text(v)
        provideContent { CurodavWidgetTheme(CurodavApp.Purse) { Content(context, connected, currency, money(month.spent), money(month.income)) } }
    }

    @Composable
    private fun Content(context: Context, connected: Boolean, currency: String, spent: String, income: String) {
        WidgetPanel(open(context)) {
            if (!connected) WidgetEmpty("Open Curodav Purse to connect")
            else Column(GlanceModifier.fillMaxSize()) {
                val step = widgetStep()
                if (step != WidgetStep.Tiny && step != WidgetStep.Wide && step != WidgetStep.Long) WidgetTitle(YearMonth.now().format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)) + " · $currency")
                Text(spent, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = if (step == WidgetStep.Tiny) 14.sp else 22.sp, fontWeight = FontWeight.Bold))
                if (step != WidgetStep.Tiny) WidgetLine("spent", secondary = true, size = 11.sp)
                if (step == WidgetStep.Small || step == WidgetStep.Medium || step == WidgetStep.Tall || step == WidgetStep.Full) {
                    Spacer(GlanceModifier.height(6.dp))
                    WidgetLine("Income $income")
                }
            }
        }
    }
}

class AddWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = AddWidget() }
class MonthWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MonthWidget() }

fun refreshWidgets(context: Context) {
    val app = context.applicationContext
    CoroutineScope(Dispatchers.Default).launch { runCatching { MonthWidget().updateAll(app) } }
}
