package org.curodav.plack.reader

/** Finds the part of a page inside its plain border. */
object Trim {
    data class Box(val left: Int, val top: Int, val width: Int, val height: Int)

    private fun near(a: Int, b: Int) = kotlin.math.abs((a shr 16 and 255) - (b shr 16 and 255)) + kotlin.math.abs((a shr 8 and 255) - (b shr 8 and 255)) +
        kotlin.math.abs((a and 255) - (b and 255)) < 48

    /** Rows and columns that are (almost) wholly the corner's colour are border; at most a quarter is cut from each side. */
    fun content(width: Int, height: Int, row: (Int) -> IntArray, column: (Int) -> IntArray): Box {
        if (width < 8 || height < 8) return Box(0, 0, width, height)
        val corner = row(0)[0]
        // A few specks (a page number, a scan flaw) do not stop the cut.
        fun plain(line: IntArray) = line.count { !near(it, corner) } <= line.size / 400
        var top = 0; while (top < height / 4 && plain(row(top))) top++
        var bottom = height - 1; while (bottom > height * 3 / 4 && plain(row(bottom))) bottom--
        var left = 0; while (left < width / 4 && plain(column(left))) left++
        var right = width - 1; while (right > width * 3 / 4 && plain(column(right))) right--
        return Box(left, top, right - left + 1, bottom - top + 1)
    }
}
