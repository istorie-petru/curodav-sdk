package org.curodav.pineart

import androidx.compose.ui.graphics.Color
import org.curodav.sdk.KeywordCategory

/** Keywords are drawn in shades of the accent and warm greys, one shade per category, so the graph stays quiet. */
private val Shades = listOf(Color(0xFFE63946), Color(0xFF8C4A45), Color(0xFFC98A7D), Color(0xFFA49C8E))
private val Plain = Color(0xFFC4BCAE)

fun shade(category: String, categories: List<KeywordCategory>): Color {
    val at = categories.indexOfFirst { it.name.equals(category, true) }
    return if (at < 0) Plain else Shades[at % Shades.size]
}
