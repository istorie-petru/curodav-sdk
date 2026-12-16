package org.curodav.sound.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import org.curodav.design.TagColors
import org.curodav.sdk.Track

/**
 * A mix's cover, as the web draws it (István, 2026-12-12): four of its albums' covers in a grid; the Top mixes always,
 * and a mix with fewer than four albums that have a cover, get an abstract picture made from the mix's name: a calm
 * gradient of one palette colour, two see-through circles of two others in one of four layouts, and the mix's icon.
 * The same name gives the same picture on the web and the phone.
 */
object MixLook {
    val colours = listOf("violet", "teal", "coral", "indigo", "amber", "magenta", "sky", "green", "rose")

    /** One circle: its diameter and centre as parts of the side, and how much shows through. */
    data class Circle(val width: Float, val x: Float, val y: Float, val alpha: Float)

    val layouts = listOf(
        Circle(.56f, .5f, .5f, .3f) to Circle(1.04f, .5f, .5f, .18f),
        Circle(.72f, .32f, .32f, .3f) to Circle(.72f, .68f, .68f, .25f),
        Circle(1.1f, .5f, 1f, .3f) to Circle(.56f, .5f, .5f, .25f),
        Circle(1.2f, 1f, 0f, .3f) to Circle(1.2f, 0f, 1f, .25f),
    )

    data class Made(val a: String, val b: String, val c: String, val layout: Int)

    /** The web's sum over the mix's key and name (sound.js mixArt), in 32-bit numbers. */
    fun made(name: String, key: String): Made {
        var n = 7
        (key + name).codePoints().forEach { n = n * 31 + it }
        n = (n xor (n ushr 16)) * 0x45d9f3b
        n = n xor (n ushr 16)
        val len = colours.size
        fun mod(v: Int, m: Int) = (v.toUInt() % m.toUInt()).toInt()
        val one = mod(n, len)
        val two = (one + 1 + mod(n ushr 5, len - 1)) % len
        var three = (two + 1 + mod(n ushr 9, len - 1)) % len
        while (three == one || three == two) three = (three + 1) % len
        return Made(colours[one], colours[two], colours[three], mod(n ushr 11, 4))
    }

    /** Four songs of different albums with covers, or fewer when the mix has not got four (then the made picture shows). */
    fun four(tracks: List<Track>, key: String): List<Track> {
        if (key.startsWith("top-")) return emptyList()
        val seen = HashSet<String>()
        return tracks.filter { it.has_cover && seen.add(Music.owner(it) + "\u0000" + it.album) }.take(4)
    }

    fun icon(key: String): ImageVector = when {
        key.startsWith("top-") -> Icons.Filled.EmojiEvents
        key == "on-repeat" -> Icons.Filled.Repeat
        key == "recently-played" -> Icons.Filled.Schedule
        key == "most-played" -> Icons.AutoMirrored.Filled.TrendingUp
        key == "favourites" -> Icons.Filled.Favorite
        else -> Icons.Filled.AutoAwesome
    }
}

@Composable
fun MixArt(name: String, key: String, tracks: List<Track>, modifier: Modifier = Modifier, pixels: Int = 300, shape: Shape = MaterialTheme.shapes.medium) {
    val four = remember(tracks, key) { MixLook.four(tracks, key) }
    if (four.size == 4) {
        Column(modifier.aspectRatio(1f).clip(shape)) {
            four.chunked(2).forEach { pair ->
                Row(Modifier.weight(1f)) { pair.forEach { Art(it, Modifier.weight(1f), pixels / 2, androidx.compose.ui.graphics.RectangleShape) } }
            }
        }
        return
    }
    val made = remember(name, key) { MixLook.made(name, key) }
    val (a, b, c) = listOf(made.a, made.b, made.c).map { TagColors.of(it) }
    val (first, second) = MixLook.layouts[made.layout]
    Box(modifier.aspectRatio(1f).clip(shape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            // linear-gradient(160deg, a and white, a and black)
            background(this, lerp(a, Color.White, .15f), lerp(a, Color.Black, .4f))
            for ((circle, colour) in listOf(first to b, second to c)) {
                drawCircle(lerp(colour, Color.White, .3f).copy(alpha = circle.alpha), radius = circle.width * size.width / 2, center = Offset(circle.x * size.width, circle.y * size.height))
            }
        }
        Icon(MixLook.icon(key), null, Modifier.fillMaxWidth(.24f).aspectRatio(1f), tint = Color.White)
    }
}

private fun background(scope: androidx.compose.ui.graphics.drawscope.DrawScope, top: Color, bottom: Color) = with(scope) {
    drawRect(Brush.linearGradient(listOf(top, bottom), Offset(size.width * .32f, 0f), Offset(size.width * .68f, size.height)))
}
