package org.curodav.design

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/*
 * The web's colour themes on the phone (webapp src/static/themes.css): each one gives the surfaces and text, the app keeps
 * its own colour for buttons and selection unless the account's accent is chosen. Black is dark only, White light only.
 */

/** The surfaces and text of one theme in one mode, named as in themes.css. */
private class Surfaces(val base: Long, val elevated: Long, val secondary: Long, val tertiary: Long, val sidebar: Long, val control: Long,
                       val fg: Long, val fg2: Long, val fg3: Long)

enum class CurodavLook(val key: String, val label: String) {
    Fidelity("fidelity", "Fidelity"), Nord("nord", "Nord"), Gruvbox("gruvbox", "Gruvbox"), Redpine("redpine", "Redpine"),
    Black("black", "Black"), White("white", "White");

    /** Whether this theme decides light or dark by itself. */
    val forcedDark: Boolean? get() = when (this) { Black -> true; White -> false; else -> null }

    /** Two colours for the swatch: the page and the theme's own mark. */
    val swatch: Pair<Color, Color> get() = when (this) {
        Fidelity -> Color(0xFFFFFFFF) to Color(0xFF159F51)
        Nord -> Color(0xFFECEFF4) to Color(0xFF5E81AC)
        Gruvbox -> Color(0xFFFBF1C7) to Color(0xFFD65D0E)
        Redpine -> Color(0xFFFAFAF8) to Color(0xFFDC2F3D)
        Black -> Color(0xFF000000) to Color(0xFF2A2A2C)
        White -> Color(0xFFFFFFFF) to Color(0xFFEAEAEE)
    }

    companion object {
        fun of(key: String): CurodavLook = entries.firstOrNull { it.key == key.lowercase() } ?: Fidelity
    }
}

private fun surfaces(look: CurodavLook, dark: Boolean): Surfaces? = when (look) {
    CurodavLook.Fidelity -> null
    CurodavLook.Nord -> if (dark) Surfaces(0xFF2E3440, 0xFF3B4252, 0xFF343B49, 0xFF292E39, 0xFF323946, 0xFF434C5E, 0xFFECEFF4, 0xFFB4BDCD, 0xFFA0AABC)
        else Surfaces(0xFFE5E9F0, 0xFFF2F4F8, 0xFFDBE1EA, 0xFFD2D9E4, 0xFFECEFF4, 0xFFF8F9FB, 0xFF2E3440, 0xFF4C566A, 0xFF5A6579)
    CurodavLook.Gruvbox -> if (dark) Surfaces(0xFF282828, 0xFF32302F, 0xFF2D2C2B, 0xFF1D2021, 0xFF2B2A29, 0xFF3C3836, 0xFFEBDBB2, 0xFFBDAE93, 0xFFA89984)
        else Surfaces(0xFFF2E5BC, 0xFFFBF1C7, 0xFFEBDBB2, 0xFFE0D0A3, 0xFFF7EDC0, 0xFFFDF6D3, 0xFF3C3836, 0xFF665C54, 0xFF6F6358)
    CurodavLook.Redpine -> if (dark) Surfaces(0xFF17140F, 0xFF17140F, 0xFF211D17, 0xFF2A251D, 0xFF1C1913, 0xFF2A251D, 0xFFF0EDE6, 0xFFBBB3A5, 0xFFA49C8E)
        else Surfaces(0xFFF2F0EC, 0xFFFAFAF8, 0xFFF2F0EC, 0xFFE9E6E0, 0xFFF5F3EF, 0xFFFFFFFF, 0xFF201D1A, 0xFF5F5A52, 0xFF6B665E)
    CurodavLook.Black -> Surfaces(0xFF000000, 0xFF0E0E0F, 0xFF080808, 0xFF161617, 0xFF000000, 0xFF151516, 0xFFF5F5F7, 0xFFA8A8AE, 0xFF9A9AA0)
    CurodavLook.White -> Surfaces(0xFFFFFFFF, 0xFFFFFFFF, 0xFFF4F4F6, 0xFFEAEAEE, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF1D1D1F, 0xFF55555B, 0xFF6E6E73)
}

/** The scheme with the theme's surfaces and text; Fidelity leaves the app's own scheme as it is. */
fun ColorScheme.withLook(look: CurodavLook, dark: Boolean): ColorScheme {
    val s = surfaces(look, dark) ?: return this
    val c = { v: Long -> Color(v) }
    // Dark themes put the page on the base colour and raise containers; light ones put it on the elevated colour.
    return if (dark) copy(
        background = c(s.base), surface = c(s.base), surfaceDim = c(s.tertiary), surfaceBright = c(s.control),
        surfaceContainerLowest = c(s.tertiary), surfaceContainerLow = c(s.sidebar), surfaceContainer = c(s.secondary),
        surfaceContainerHigh = c(s.elevated), surfaceContainerHighest = c(s.control), surfaceVariant = c(s.control),
        onBackground = c(s.fg), onSurface = c(s.fg), onSurfaceVariant = c(s.fg2), outline = c(s.fg3), outlineVariant = lerp(c(s.base), c(s.fg3), 0.35f),
        inverseSurface = c(s.fg), inverseOnSurface = c(s.base),
    ) else copy(
        background = c(s.elevated), surface = c(s.elevated), surfaceDim = c(s.tertiary), surfaceBright = c(s.control),
        surfaceContainerLowest = c(s.control), surfaceContainerLow = c(s.sidebar), surfaceContainer = c(s.base),
        surfaceContainerHigh = c(s.secondary), surfaceContainerHighest = c(s.tertiary), surfaceVariant = c(s.secondary),
        onBackground = c(s.fg), onSurface = c(s.fg), onSurfaceVariant = c(s.fg2), outline = c(s.fg3), outlineVariant = lerp(c(s.elevated), c(s.fg3), 0.35f),
        inverseSurface = c(s.fg), inverseOnSurface = c(s.elevated),
    )
}

/** Reads "#rrggbb"; null for anything else. */
fun hexColor(text: String): Color? = text.trim().removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

/** The scheme with the account's accent as its main colour, with readable ink and soft containers made from it. */
fun ColorScheme.withAccent(accent: Color, dark: Boolean): ColorScheme {
    val ink = if (accent.luminance() > 0.45f) Color(0xFF111111) else Color.White
    val container = lerp(surface, accent, if (dark) 0.32f else 0.18f)
    return copy(
        primary = accent, onPrimary = ink, primaryContainer = container, onPrimaryContainer = onSurface,
        secondaryContainer = lerp(surface, accent, if (dark) 0.22f else 0.12f), onSecondaryContainer = onSurface,
        surfaceTint = accent,
    )
}
