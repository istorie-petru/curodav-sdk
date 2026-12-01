package org.curodav.pineart

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import org.curodav.design.ThemeMode
import org.curodav.sdk.KeywordCategory

/** Pineart's own colours: warm paper, ink, and one red. */
private val Light = lightColorScheme(
    primary = Color(0xFFE63946), onPrimary = Color.White, primaryContainer = Color(0xFFFBE0E2), onPrimaryContainer = Color(0xFF5C0F16),
    secondary = Color(0xFF201D1A), onSecondary = Color.White, secondaryContainer = Color(0xFFE9E6E0), onSecondaryContainer = Color(0xFF201D1A),
    background = Color(0xFFFAFAF8), onBackground = Color(0xFF201D1A), surface = Color(0xFFFAFAF8), onSurface = Color(0xFF201D1A),
    surfaceVariant = Color(0xFFF2F0EC), onSurfaceVariant = Color(0xFF7A746C), surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF2F0EC), surfaceContainerHigh = Color(0xFFF2F0EC), surfaceContainerHighest = Color(0xFFE9E6E0),
    outline = Color(0xFFA49C8E), outlineVariant = Color(0xFFE6E2DA), error = Color(0xFFB3212E), onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFFE63946), onPrimary = Color.White, primaryContainer = Color(0xFF5C1B22), onPrimaryContainer = Color(0xFFFFDADC),
    secondary = Color(0xFFF0EDE6), onSecondary = Color(0xFF17140F), secondaryContainer = Color(0xFF322C22), onSecondaryContainer = Color(0xFFF0EDE6),
    background = Color(0xFF17140F), onBackground = Color(0xFFF0EDE6), surface = Color(0xFF17140F), onSurface = Color(0xFFF0EDE6),
    surfaceVariant = Color(0xFF211D17), onSurfaceVariant = Color(0xFFA49C8E), surfaceContainerLowest = Color(0xFF100E0A), surfaceContainerLow = Color(0xFF211D17),
    surfaceContainer = Color(0xFF211D17), surfaceContainerHigh = Color(0xFF2A251D), surfaceContainerHighest = Color(0xFF322C22),
    outline = Color(0xFF7A746C), outlineVariant = Color(0xFF322C22), error = Color(0xFFFF8A93), onError = Color(0xFF3A0006),
)

@Composable
fun PineartTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.System -> isSystemInDarkTheme(); ThemeMode.Light -> false; ThemeMode.Dark -> true }
    val base = MaterialTheme.typography
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = base, shapes = MaterialTheme.shapes, content = content)
}

/** Keywords are drawn in shades of the accent and warm greys, one shade per category, so the graph stays quiet. */
private val Shades = listOf(Color(0xFFE63946), Color(0xFF8C4A45), Color(0xFFC98A7D), Color(0xFFA49C8E))
private val Plain = Color(0xFFC4BCAE)

fun shade(category: String, categories: List<KeywordCategory>): Color {
    val at = categories.indexOfFirst { it.name.equals(category, true) }
    return if (at < 0) Plain else Shades[at % Shades.size]
}
