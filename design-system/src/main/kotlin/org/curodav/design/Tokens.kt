package org.curodav.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Values copied from the web app's design tokens (style.css :root and dark block); change them there first. */
object CurodavColors {
    val Accent = Color(0xFF0070EB)
    val AccentDark = Color(0xFF4C9BFF)
    val BgBase = Color(0xFFF2F4F7); val BgElevated = Color(0xFFFFFFFF); val BgSecondary = Color(0xFFEAECF0); val BgTertiary = Color(0xFFE2E4E8)
    val FgPrimary = Color(0xFF1D1D1F); val FgSecondary = Color(0xFF6E6E73)
    val Border = Color(0x1A000000)
    val Success = Color(0xFF34C759); val Warning = Color(0xFFFF9500); val Danger = Color(0xFFFF3B30)

    val DarkBgBase = Color(0xFF363636); val DarkBgElevated = Color(0xFF3E3E3E); val DarkBgSecondary = Color(0xFF383838); val DarkBgTertiary = Color(0xFF303030)
    val DarkFgPrimary = Color(0xFFF5F5F7); val DarkFgSecondary = Color(0xFFB0B0B6)
    val DarkBorder = Color(0x21FFFFFF)
    val DarkDanger = Color(0xFFFF453A)
}

/** The 4pt spacing scale and radii of the web app. */
object CurodavSpacing {
    val Xs = 4.dp; val Sm = 8.dp; val Md = 12.dp; val Lg = 16.dp; val Xl = 24.dp
}

object CurodavRadius {
    val Sm = 8.dp; val Md = 12.dp; val Lg = 16.dp
}

/** The five highlight colours of the book reader, as the web reader names them; drawn see-through over the page. */
object HighlightColors {
    val byName = linkedMapOf("yellow" to Color(0x66FFD60A), "orange" to Color(0x66FF9500), "green" to Color(0x6634C759),
        "blue" to Color(0x664C9BFF), "pink" to Color(0x66FF6482))
}

/** Page colours of the book reader: paper and ink. "app" follows the app's own theme. */
object ReaderColors {
    val pages = linkedMapOf("light" to (Color(0xFFFDFDFB) to Color(0xFF1B1B1A)), "sepia" to (Color(0xFFF5ECD9) to Color(0xFF433422)),
        "dark" to (Color(0xFF1F211F) to Color(0xFFD7DBD5)), "black" to (Color(0xFF000000) to Color(0xFFB9BDB7)))

    /** Behind comic and PDF pages. */
    val backdrops = linkedMapOf("black" to Color(0xFF000000), "gray" to Color(0xFF2B2B2B), "white" to Color(0xFFFFFFFF))

    /** The see-through bars over a page. */
    val scrim = Color(0xE6141614); val onScrim = Color(0xFFF1F4EF)
}

/** The label colours of the web app, by the name the server gives. */
object TagColors {
    private val names = mapOf("gray" to Color(0xFF6E6E73), "brown" to Color(0xFF976D57), "orange" to Color(0xFFC2760F), "yellow" to Color(0xFFA98600),
        "green" to Color(0xFF2A8A52), "blue" to Color(0xFF0071E3), "purple" to Color(0xFF8A5CB0), "pink" to Color(0xFFC14C8A), "red" to Color(0xFFD44C47),
        "lime" to Color(0xFF6B8F00), "mint" to Color(0xFF059C8F), "teal" to Color(0xFF1A94A8), "cyan" to Color(0xFF0E93C4), "indigo" to Color(0xFF4B49C8),
        "magenta" to Color(0xFFC01F8F), "slate" to Color(0xFF475569), "coral" to Color(0xFFB55334), "amber" to Color(0xFF9A6A00), "sage" to Color(0xFF5F7964),
        "sky" to Color(0xFF1B7BA7), "violet" to Color(0xFF7564BD), "plum" to Color(0xFF9E5890), "rose" to Color(0xFFC24A68), "sand" to Color(0xFF8A7350))

    /** A name, or a #rrggbb value; grey for anything else. */
    fun of(name: String?): Color = names[name] ?: name?.takeIf { it.length == 7 && it.startsWith("#") }?.substring(1)?.toLongOrNull(16)?.let { Color(0xFF000000 or it) } ?: names.getValue("gray")
}
