package org.curodav.design

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import org.junit.Assume.assumeTrue
import org.junit.Test
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import java.io.File

/**
 * Writes the Material icons the app icons are drawn from as SVG path data (24 by 24), for brand/make_app_icons.py.
 * Runs only when CURODAV_ICONS names the folder to write to.
 */
class IconExportTest {
    @Test
    fun export() {
        val folder = System.getenv("CURODAV_ICONS")
        assumeTrue(folder != null)
        val icons = mapOf("folder" to Icons.Rounded.Folder, "edit_note" to Icons.Rounded.EditNote, "description" to Icons.Rounded.Description,
            "sticky_note" to Icons.Rounded.StickyNote2, "task_alt" to Icons.Rounded.TaskAlt, "event_available" to Icons.Rounded.EventAvailable,
            "auto_stories" to Icons.Rounded.AutoStories, "menu_book" to Icons.AutoMirrored.Rounded.MenuBook, "music_note" to Icons.Rounded.MusicNote,
            "headphones" to Icons.Rounded.Headphones, "graphic_eq" to Icons.Rounded.GraphicEq, "palette" to Icons.Rounded.Palette, "brush" to Icons.Rounded.Brush, "draw" to Icons.Rounded.Draw, "rss_feed" to Icons.Rounded.RssFeed,
            "wallet" to Icons.Rounded.AccountBalanceWallet)
        File(folder!!).mkdirs()
        icons.forEach { (name, icon) -> File(folder, "$name.txt").writeText(paths(icon).joinToString("\n")) }
    }

    private fun paths(icon: ImageVector): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: VectorNode) {
            when (node) {
                is VectorGroup -> node.forEach { walk(it) }
                is VectorPath -> out += node.pathData.joinToString(" ") { svg(it) }
            }
        }
        walk(icon.root)
        return out
    }

    private fun f(v: Float) = "%.3f".format(java.util.Locale.ROOT, v)

    private fun svg(n: PathNode): String = when (n) {
        is PathNode.Close -> "Z"
        is PathNode.MoveTo -> "M${f(n.x)},${f(n.y)}"
        is PathNode.RelativeMoveTo -> "m${f(n.dx)},${f(n.dy)}"
        is PathNode.LineTo -> "L${f(n.x)},${f(n.y)}"
        is PathNode.RelativeLineTo -> "l${f(n.dx)},${f(n.dy)}"
        is PathNode.HorizontalTo -> "H${f(n.x)}"
        is PathNode.RelativeHorizontalTo -> "h${f(n.dx)}"
        is PathNode.VerticalTo -> "V${f(n.y)}"
        is PathNode.RelativeVerticalTo -> "v${f(n.dy)}"
        is PathNode.CurveTo -> "C${f(n.x1)},${f(n.y1)} ${f(n.x2)},${f(n.y2)} ${f(n.x3)},${f(n.y3)}"
        is PathNode.RelativeCurveTo -> "c${f(n.dx1)},${f(n.dy1)} ${f(n.dx2)},${f(n.dy2)} ${f(n.dx3)},${f(n.dy3)}"
        is PathNode.ReflectiveCurveTo -> "S${f(n.x1)},${f(n.y1)} ${f(n.x2)},${f(n.y2)}"
        is PathNode.RelativeReflectiveCurveTo -> "s${f(n.dx1)},${f(n.dy1)} ${f(n.dx2)},${f(n.dy2)}"
        is PathNode.QuadTo -> "Q${f(n.x1)},${f(n.y1)} ${f(n.x2)},${f(n.y2)}"
        is PathNode.RelativeQuadTo -> "q${f(n.dx1)},${f(n.dy1)} ${f(n.dx2)},${f(n.dy2)}"
        is PathNode.ReflectiveQuadTo -> "T${f(n.x)},${f(n.y)}"
        is PathNode.RelativeReflectiveQuadTo -> "t${f(n.dx)},${f(n.dy)}"
        is PathNode.ArcTo -> "A${f(n.horizontalEllipseRadius)},${f(n.verticalEllipseRadius)} ${f(n.theta)} ${if (n.isMoreThanHalf) 1 else 0},${if (n.isPositiveArc) 1 else 0} ${f(n.arcStartX)},${f(n.arcStartY)}"
        is PathNode.RelativeArcTo -> "a${f(n.horizontalEllipseRadius)},${f(n.verticalEllipseRadius)} ${f(n.theta)} ${if (n.isMoreThanHalf) 1 else 0},${if (n.isPositiveArc) 1 else 0} ${f(n.arcStartDx)},${f(n.arcStartDy)}"
    }
}
