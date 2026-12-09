package org.curodav.design

import androidx.compose.foundation.isSystemInDarkTheme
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
    val dark = when (mode) { ThemeMode.System -> isSystemInDarkTheme(); ThemeMode.Light -> false; ThemeMode.Dark -> true }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> when (palette) {
            Palette.Fidelity -> AppSchemes[app]?.let { if (dark) it.second else it.first } ?: if (dark) FidelityDark else FidelityLight
            Palette.TonalSpot -> if (dark) TonalSpotDark else TonalSpotLight
        }
    }
    MaterialTheme(colorScheme = scheme, typography = Type, shapes = Shape, content = content)
}
