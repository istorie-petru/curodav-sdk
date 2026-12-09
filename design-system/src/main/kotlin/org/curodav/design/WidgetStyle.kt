package org.curodav.design

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** How one widget looks, chosen in its settings on the home screen (hold the widget, then its settings or pencil). */
data class WidgetStyle(val colours: Colours = Colours.App, val mode: ThemeMode = ThemeMode.System, val seeThrough: Boolean = false) {
    /** App: the app's own colours. Phone: the wallpaper's colours (Material You, Android 12+). */
    enum class Colours { App, Phone }
}

/** Each widget's look, kept on the phone by widget number. */
object WidgetStyles {
    /** A widget on screen draws again when this moves. */
    val version = MutableStateFlow(0)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("widget_styles", Context.MODE_PRIVATE)

    fun load(context: Context, widget: Int): WidgetStyle {
        val p = prefs(context)
        return WidgetStyle(
            runCatching { WidgetStyle.Colours.valueOf(p.getString("colours:$widget", null) ?: "App") }.getOrDefault(WidgetStyle.Colours.App),
            runCatching { ThemeMode.valueOf(p.getString("mode:$widget", null) ?: "System") }.getOrDefault(ThemeMode.System),
            p.getBoolean("clear:$widget", false),
        )
    }

    fun save(context: Context, widget: Int, style: WidgetStyle) {
        prefs(context).edit().putString("colours:$widget", style.colours.name).putString("mode:$widget", style.mode.name).putBoolean("clear:$widget", style.seeThrough).apply()
        version.update { it + 1 }
        redraw(context, widget)
    }

    /** Asks the widget's own app to draw it again, whichever widget it is. */
    fun redraw(context: Context, widget: Int) {
        val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(widget)?.provider ?: return
        context.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widget)))
    }

    /** The light and dark colours a widget of `app` uses with `style`. */
    fun schemes(context: Context, app: CurodavApp?, style: WidgetStyle): Pair<ColorScheme, ColorScheme> {
        val (appLight, appDark) = AppSchemes[app] ?: (FidelityLight to FidelityDark)
        val phone = style.colours == WidgetStyle.Colours.Phone
        var light = if (phone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicLightColorScheme(context) else appLight
        var dark = if (phone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicDarkColorScheme(context) else appDark
        if (style.seeThrough) {
            light = light.copy(surface = light.surface.copy(alpha = SEE_THROUGH))
            dark = dark.copy(surface = dark.surface.copy(alpha = SEE_THROUGH))
        }
        return when (style.mode) {
            ThemeMode.System -> light to dark
            ThemeMode.Light -> light to light
            ThemeMode.Dark -> dark to dark
        }
    }

    private const val SEE_THROUGH = 0.72f
}

/** The app a package belongs to, for its colours. */
fun curodavAppOf(packageName: String): CurodavApp? = CurodavApp.entries.firstOrNull { packageName.startsWith("org.curodav.${it.name.lowercase()}") }

/** The widget's look: a preview, then colours, light or dark, and background. */
@Composable
fun WidgetStyleChooser(style: WidgetStyle, app: CurodavApp?, onChange: (WidgetStyle) -> Unit) {
    Column {
        WidgetStylePreview(style, app)
        CurodavSectionHeader("Colours")
        Choice("App colours", style.colours == WidgetStyle.Colours.App) { onChange(style.copy(colours = WidgetStyle.Colours.App)) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Choice("Phone colours, from the wallpaper", style.colours == WidgetStyle.Colours.Phone) { onChange(style.copy(colours = WidgetStyle.Colours.Phone)) }
        CurodavSectionHeader("Light or dark")
        Choice("Like the phone", style.mode == ThemeMode.System) { onChange(style.copy(mode = ThemeMode.System)) }
        Choice("Always light", style.mode == ThemeMode.Light) { onChange(style.copy(mode = ThemeMode.Light)) }
        Choice("Always dark", style.mode == ThemeMode.Dark) { onChange(style.copy(mode = ThemeMode.Dark)) }
        CurodavSectionHeader("Background")
        Choice("Solid", !style.seeThrough) { onChange(style.copy(seeThrough = false)) }
        Choice("See-through", style.seeThrough) { onChange(style.copy(seeThrough = true)) }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) =
    ListItem(headlineContent = { Text(text) }, leadingContent = { RadioButton(selected, null) }, modifier = Modifier.clickable(onClick = onClick))

/** A small widget drawn with the chosen look over a stripe of colour, so see-through shows. */
@Composable
private fun WidgetStylePreview(style: WidgetStyle, app: CurodavApp?) {
    val (light, dark) = WidgetStyles.schemes(LocalContext.current, app, style)
    val scheme = if (isSystemInDarkTheme()) dark else light
    val backdrop = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondaryContainer))
    Box(Modifier.fillMaxWidth().padding(CurodavSpacing.Lg).clip(RoundedCornerShape(16.dp)).background(backdrop).padding(CurodavSpacing.Xl)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(scheme.surface).padding(CurodavSpacing.Md)) {
            Text("Wednesday 9 December", color = scheme.primary, style = MaterialTheme.typography.titleSmall)
            Box(Modifier.height(CurodavSpacing.Sm))
            Text("09:00   Lecture", color = scheme.onSurface, style = MaterialTheme.typography.bodyMedium)
            Text("Read chapter 3", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The settings a launcher opens for a Curodav widget: its look. Saved with Done; leaving without it keeps the old look. */
class WidgetStyleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widget = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
        setResult(Activity.RESULT_CANCELED, result)
        val mine = widget != AppWidgetManager.INVALID_APPWIDGET_ID &&
            AppWidgetManager.getInstance(this).getAppWidgetInfo(widget)?.provider?.packageName == packageName
        if (!mine) { finish(); return }
        val app = curodavAppOf(packageName)
        var style by mutableStateOf(WidgetStyles.load(this, widget))
        setContent {
            CurodavTheme(app = app) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            WidgetStyleChooser(style, app) { style = it }
                        }
                        CurodavButton("Done", {
                            WidgetStyles.save(this@WidgetStyleActivity, widget, style)
                            setResult(Activity.RESULT_OK, result)
                            finish()
                        }, Modifier.fillMaxWidth().padding(CurodavSpacing.Lg))
                    }
                }
            }
        }
    }
}
