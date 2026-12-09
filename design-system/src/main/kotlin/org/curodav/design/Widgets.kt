package org.curodav.design

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalGlanceId
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidgetManager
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
import androidx.glance.layout.size
import androidx.glance.layout.width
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

/**
 * The theme of a widget: by default the app's own colours in light and dark, the same as inside the app; each widget
 * can choose the phone's colours, always light or dark, and a see-through background in its settings (WidgetStyle.kt).
 */
@Composable
fun CurodavWidgetTheme(app: CurodavApp? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val glanceId = LocalGlanceId.current
    val version by WidgetStyles.version.collectAsState()
    val style = remember(version, glanceId) {
        runCatching { WidgetStyles.load(context, GlanceAppWidgetManager(context).getAppWidgetId(glanceId)) }.getOrDefault(WidgetStyle())
    }
    val (light, dark) = WidgetStyles.schemes(context, app, style)
    GlanceTheme(colors = ColorProviders(light = light, dark = dark), content = content)
}

/**
 * The launcher's own widget corner from Android 12 on, so a widget is as round as the others on the home screen;
 * 24dp before. Pictures that fill a widget use it too, so their corners meet the panel's.
 */
fun GlanceModifier.widgetCorners(): GlanceModifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) cornerRadius(android.R.dimen.system_app_widget_background_radius) else cornerRadius(24.dp)

/** The rounded panel every widget sits on. */
@Composable
fun WidgetPanel(onClick: Action? = null, content: @Composable () -> Unit) {
    val base = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).widgetCorners().padding(12.dp)
    Box(if (onClick != null) base.clickable(onClick) else base) { content() }
}

@Composable
fun WidgetTitle(text: String, color: ColorProvider = GlanceTheme.colors.primary, size: TextUnit = 14.sp) =
    Text(text, maxLines = 1, style = TextStyle(color = color, fontSize = size, fontWeight = FontWeight.Medium))

@Composable
fun WidgetLine(text: String, secondary: Boolean = false, size: TextUnit = 13.sp, maxLines: Int = 1) =
    Text(text, maxLines = maxLines, style = TextStyle(color = if (secondary) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = size))

/** Width of the first column of widget rows, so times, ticks and counts line up under each other. */
val WidgetLead = 48.dp

/**
 * One line with the time (or a mark) in a narrow first column. With `leadWidth` the column is fixed, so the texts of
 * all rows start at the same place; `trailing` is a quiet note at the end, such as a task's time.
 */
@Composable
fun WidgetRow(lead: String, text: String, onClick: Action? = null, faded: Boolean = false, leadWidth: Dp? = null, trailing: String? = null) {
    val modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)
    Row(if (onClick != null) modifier.clickable(onClick) else modifier, verticalAlignment = Alignment.CenterVertically) {
        val column = if (leadWidth != null) GlanceModifier.width(leadWidth) else GlanceModifier.padding(end = 8.dp)
        Text(lead, column, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        Text(text, GlanceModifier.defaultWeight(), maxLines = 1, style = TextStyle(color = if (faded) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = 13.sp))
        if (!trailing.isNullOrEmpty()) Text(trailing, GlanceModifier.padding(start = 8.dp), maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
    }
}

/**
 * One line with a tick box in the first column, drawn as an icon so it is the same size and place on every phone
 * (a text box character changes with the font). The whole line is the tap target.
 */
@Composable
fun WidgetCheckRow(checked: Boolean, text: String, onClick: Action, trailing: String? = null, leadWidth: Dp = WidgetLead) {
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(onClick), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.width(leadWidth)) {
            Image(ImageProvider(if (checked) R.drawable.widget_checked else R.drawable.widget_unchecked), if (checked) "Done" else "Not done", GlanceModifier.size(18.dp),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
        }
        Text(text, GlanceModifier.defaultWeight(), maxLines = 1, style = TextStyle(color = if (checked) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = 13.sp))
        if (!trailing.isNullOrEmpty()) Text(trailing, GlanceModifier.padding(start = 8.dp), maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
    }
}

/**
 * A round button with an icon, for the action a widget offers beside its title. The icon is a drawable, not a "+"
 * character, so it sits in the exact middle; it is 18dp in a 32dp circle, the same in every app.
 */
@Composable
fun WidgetIconButton(icon: Int, label: String, onClick: Action, filled: Boolean = true, size: Dp = 32.dp) {
    Box(GlanceModifier.size(size).cornerRadius(size / 2).background(if (filled) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.surfaceVariant).clickable(onClick),
        contentAlignment = Alignment.Center) {
        Image(ImageProvider(icon), label, GlanceModifier.size(size * 9 / 16),
            colorFilter = ColorFilter.tint(if (filled) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurfaceVariant))
    }
}

@Composable
fun WidgetEmpty(text: String) = Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
    WidgetLine(text, secondary = true, maxLines = 3)
}
