package org.curodav.design

import androidx.compose.foundation.isSystemInDarkTheme
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.platform.LocalContext
import android.os.Build
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Type sizes follow the web scale: 12, 13, 15 (base), 17, 18. */
private val Type = Typography(
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontSize = 12.sp),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
)

private val Shape = Shapes(
    small = RoundedCornerShape(CurodavRadius.Sm), medium = RoundedCornerShape(CurodavRadius.Md), large = RoundedCornerShape(CurodavRadius.Lg),
    extraLarge = RoundedCornerShape(28.dp),
)

enum class ThemeMode { System, Light, Dark }

/** The colour themes generated from the brand seed (brand/brand.json "themes"). Fidelity is the default; Tonal spot is kept ready for a later setting. */
enum class Palette { Fidelity, TonalSpot }

/** Which app is drawn: each has its own colour (brand.json "apps"), the Fidelity scheme turned to that colour's hue. */
enum class CurodavApp { Mini, Plack, Sound, Pineart, Purse, Feeds, Captures }

/** `dynamicColor` takes the palette from the phone's wallpaper (Material You, Android 12+); older phones use the Curodav palette. */
@Composable
fun CurodavTheme(dynamicColor: Boolean = false, mode: ThemeMode = ThemeMode.System, palette: Palette = Palette.Fidelity, app: CurodavApp? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    // The shared Appearance settings: the web theme (or the account's), the accent, the text size and screen privacy.
    val prefs by CurodavSettingsStore.flow(context).collectAsState()
    // The account's name and picture start loading from the phone now, so the header and Settings have them in their first frame.
    remember { PersonCache.warm(context) }
    LaunchedEffect(Unit) { CurodavSettingsStore.followAccount(context) }
    val look = prefs.shownLook
    val dark = look.forcedDark ?: when (mode) { ThemeMode.System -> isSystemInDarkTheme(); ThemeMode.Light -> false; ThemeMode.Dark -> true }
    val base = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> when (palette) {
            Palette.Fidelity -> AppSchemes[app]?.let { if (dark) it.second else it.first } ?: if (dark) FidelityDark else FidelityLight
            Palette.TonalSpot -> if (dark) TonalSpotDark else TonalSpotLight
        }
    }
    val accent = if (prefs.accent == "account") hexColor(prefs.accountAccent) else null
    val scheme = base.withLook(look, dark).let { if (accent != null && !dynamicColor) it.withAccent(accent, dark) else it }
    val activity = context.findActivity()
    // Only ever clears the flag it set itself, so an app's own lock (Purse) keeps its screen hidden.
    DisposableEffect(activity, prefs.secure) {
        if (prefs.secure) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (prefs.secure) activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * prefs.textScale)) {
        MaterialTheme(colorScheme = scheme, typography = Type, shapes = Shape, content = content)
    }
}

/** The activity behind a Compose context, through any wrappers. */
fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}
