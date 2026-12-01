package org.curodav.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider

/**
 * Widget sizes of every app. A widget picks the largest step that fits: a small one shows the one thing that
 * matters, larger ones add more, and from Full (about 4x4) on it only grows, with nothing new.
 */
object WidgetSizes {
    val Tiny = DpSize(57.dp, 57.dp)        // 1x1
    val Wide = DpSize(130.dp, 57.dp)       // 2x1
    val Small = DpSize(130.dp, 130.dp)     // 2x2
    val Long = DpSize(250.dp, 57.dp)       // 4x1
    val Medium = DpSize(250.dp, 130.dp)    // 4x2
    val Tall = DpSize(250.dp, 200.dp)      // 4x3
    val Full = DpSize(250.dp, 270.dp)      // 4x4 and larger
    val all = setOf(Tiny, Wide, Small, Long, Medium, Tall, Full)
}

/** Which step the widget is drawn at now. */
enum class WidgetStep { Tiny, Wide, Small, Long, Medium, Tall, Full }

@Composable
fun widgetStep(): WidgetStep {
    val size = LocalSize.current
    return when {
        size.width >= WidgetSizes.Full.width && size.height >= WidgetSizes.Full.height -> WidgetStep.Full
        size.width >= WidgetSizes.Tall.width && size.height >= WidgetSizes.Tall.height -> WidgetStep.Tall
        size.width >= WidgetSizes.Medium.width && size.height >= WidgetSizes.Medium.height -> WidgetStep.Medium
        size.width >= WidgetSizes.Long.width -> WidgetStep.Long
        size.height >= WidgetSizes.Small.height && size.width >= WidgetSizes.Small.width -> WidgetStep.Small
        size.width >= WidgetSizes.Wide.width -> WidgetStep.Wide
        else -> WidgetStep.Tiny
    }
}

/** The app theme for widgets: the app's own colours in light and dark, the same as inside the app. */
@Composable
fun CurodavWidgetTheme(app: CurodavApp? = null, content: @Composable () -> Unit) {
    val (light, dark) = AppSchemes[app] ?: (FidelityLight to FidelityDark)
    GlanceTheme(colors = ColorProviders(light = light, dark = dark), content = content)
}

/** The rounded panel every widget sits on. */
@Composable
fun WidgetPanel(onClick: Action? = null, content: @Composable () -> Unit) {
    val base = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).cornerRadius(24.dp).padding(12.dp)
    Box(if (onClick != null) base.clickable(onClick) else base) { content() }
}

@Composable
fun WidgetTitle(text: String, color: ColorProvider = GlanceTheme.colors.primary, size: TextUnit = 14.sp) =
    Text(text, maxLines = 1, style = TextStyle(color = color, fontSize = size, fontWeight = FontWeight.Medium))

@Composable
fun WidgetLine(text: String, secondary: Boolean = false, size: TextUnit = 13.sp, maxLines: Int = 1) =
    Text(text, maxLines = maxLines, style = TextStyle(color = if (secondary) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = size))

/** One line with the time (or a mark) in a narrow first column. */
@Composable
fun WidgetRow(lead: String, text: String, onClick: Action? = null, faded: Boolean = false) {
    val modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)
    Row(if (onClick != null) modifier.clickable(onClick) else modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(lead, GlanceModifier.padding(end = 8.dp), maxLines = 1, style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        Text(text, maxLines = 1, style = TextStyle(color = if (faded) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = 13.sp))
    }
}

@Composable
fun WidgetEmpty(text: String) = Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
    WidgetLine(text, secondary = true, maxLines = 3)
}
