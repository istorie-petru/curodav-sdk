/**
 * The yearly (or monthly) keepsake as a PDF, on one fixed A4 format every app shares: a cover with the title the user
 * earned, the numbers, and the charts. Each app brings its own name, colour, words and figures.
 */
package org.curodav.design

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.io.OutputStream

data class WrapFigure(val big: String, val label: String)
data class WrapRow(val name: String, val value: String, val amount: Double = 0.0)
data class WrapChart(val title: String, val rows: List<WrapRow>)
data class WrapMoment(val title: String, val big: String, val line: String, val picture: Bitmap? = null)

/**
 * `product` is the app's own name for it, `persona` the title the user earned and `signOff` the last line. `color` is
 * dark enough for white words on it.
 */
data class Wrapped(
    val product: String, val period: String, val color: Int, val headline: WrapFigure, val persona: String, val personaLine: String,
    val numbersTitle: String, val figures: List<WrapFigure>, val moments: List<WrapMoment>, val chartsTitle: String, val charts: List<WrapChart>,
    val signOff: String, val cover: Bitmap? = null,
) {
    val fileName get() = "Curodav ${product} $period.pdf"
}

private const val W = 595
private const val H = 842
private const val M = 44f
private const val PAPER = 0xFFFBF7F0.toInt()
private const val INK = 0xFF1C1A17.toInt()
private const val FADED = 0xFF6E675E.toInt()

private val Black: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
private val Bold: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
private val Plain: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

private fun paint(size: Float, color: Int = INK, face: Typeface = Plain) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
    textSize = size; this.color = color; typeface = face
}

private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

private fun tint(color: Int, amount: Float): Int {
    fun mix(from: Int, to: Int) = (from + (to - from) * amount).toInt()
    return android.graphics.Color.rgb(mix(PAPER shr 16 and 255, color shr 16 and 255), mix(PAPER shr 8 and 255, color shr 8 and 255), mix(PAPER and 255, color and 255))
}

/** One line that shrinks to fit, and is cut with an ellipsis only when shrinking is not enough. */
private fun Canvas.line(text: String, x: Float, y: Float, width: Float, p: TextPaint, smallest: Float = p.textSize * 0.6f) {
    val fitted = TextPaint(p)
    while (fitted.measureText(text) > width && fitted.textSize > smallest) fitted.textSize -= 1f
    drawText(TextUtils.ellipsize(text, fitted, width, TextUtils.TruncateAt.END).toString(), x, y, fitted)
}

/** A paragraph from `top`; returns where it ends. */
private fun Canvas.block(text: String, x: Float, top: Float, width: Float, p: TextPaint, lines: Int): Float {
    if (text.isBlank()) return top
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, width.toInt()).setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0f, 1.1f).build()
    save(); translate(x, top); layout.draw(this); restore()
    return top + layout.height
}

/** The picture filling the box, cut at its middle, with rounded corners. */
private fun Canvas.picture(bitmap: Bitmap, box: RectF, corner: Float) {
    val scale = maxOf(box.width() / bitmap.width, box.height() / bitmap.height)
    val w = (box.width() / scale).toInt().coerceAtMost(bitmap.width)
    val h = (box.height() / scale).toInt().coerceAtMost(bitmap.height)
    val from = Rect((bitmap.width - w) / 2, (bitmap.height - h) / 2, (bitmap.width + w) / 2, (bitmap.height + h) / 2)
    save()
    clipPath(Path().apply { addRoundRect(box, corner, corner, Path.Direction.CW) })
    drawBitmap(bitmap, from, box, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    restore()
}

private fun Canvas.cover(w: Wrapped) {
    drawColor(w.color)
    // Two large quiet rings, the same on every app's cover.
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 34f; color = 0x1FFFFFFF }
    drawCircle(W - 40f, 130f, 150f, ring)
    drawCircle(W - 40f, 130f, 235f, ring)
    line("C U R O D A V", M, 62f, W - 2 * M, paint(11f, 0xCCFFFFFF.toInt(), Bold))
    line(w.product, M, 128f, W - 2 * M, paint(54f, -1, Black), 30f)
    line(w.period, M, 212f, W - 2 * M, paint(84f, 0x66FFFFFF, Black), 40f)
    if (w.cover != null) {
        picture(w.cover, RectF(M, 244f, M + 250f, 494f), 18f)
        line(w.headline.big, M, 566f, W - 2 * M, paint(60f, -1, Black), 28f)
        block(w.headline.label, M, 580f, W - 2 * M, paint(15f, -1), 2)
    } else {
        line(w.headline.big, M, 420f, W - 2 * M, paint(104f, -1, Black), 44f)
        block(w.headline.label, M, 444f, W - 2 * M, paint(18f, -1), 3)
    }
    val panel = RectF(M, 636f, W - M, 790f)
    drawRoundRect(panel, 20f, 20f, fill(PAPER))
    line("THIS YEAR'S TITLE GOES TO YOU".let { if (w.period.toIntOrNull() == null) "THIS MONTH'S TITLE GOES TO YOU" else it }, M + 24f, 666f, panel.width() - 48f, paint(10f, FADED, Bold))
    line(w.persona, M + 24f, 710f, panel.width() - 48f, paint(34f, w.color, Black), 20f)
    block(w.personaLine, M + 24f, 722f, panel.width() - 48f, paint(13f, INK), 3)
}

private fun Canvas.heading(w: Wrapped, title: String): Float {
    drawColor(PAPER)
    drawRect(0f, 0f, W.toFloat(), 12f, fill(w.color))
    line(title, M, 74f, W - 2 * M, paint(32f, INK, Black), 20f)
    drawRect(M, 88f, M + 56f, 93f, fill(w.color))
    return 122f
}

private fun Canvas.footer(w: Wrapped, page: Int) {
    val p = paint(9f, FADED)
    drawText("Curodav ${w.product} · ${w.period} · made on your phone", M, H - 24f, p)
    drawText("$page", W - M - p.measureText("$page"), H - 24f, p)
}

private fun Canvas.numbers(w: Wrapped) {
    var y = heading(w, w.numbersTitle)
    val cell = (W - 2 * M - 14f) / 2
    w.figures.filter { it.big != "0" }.take(6).chunked(2).forEach { pair ->
        pair.forEachIndexed { i, figure ->
            val x = M + i * (cell + 14f)
            drawRoundRect(RectF(x, y, x + cell, y + 96f), 16f, 16f, fill(tint(w.color, 0.11f)))
            line(figure.big, x + 18f, y + 52f, cell - 36f, paint(36f, w.color, Black), 18f)
            block(figure.label, x + 18f, y + 62f, cell - 36f, paint(11f, INK), 2)
        }
        y += 110f
    }
    y += 16f
    // The moments share what is left of the page.
    val moments = w.moments.take(3)
    if (moments.isEmpty()) return
    val height = ((H - 60f - y) / moments.size).coerceAtMost(130f)
    moments.forEach { m ->
        val box = height - 22f
        val art = RectF(M, y, M + box, y + box)
        if (m.picture != null) picture(m.picture, art, 14f) else {
            drawRoundRect(art, 14f, 14f, fill(w.color))
            val first = paint(box * 0.42f, -1, Black)
            val letter = m.big.take(1).uppercase()
            drawText(letter, art.centerX() - first.measureText(letter) / 2, art.centerY() - (first.ascent() + first.descent()) / 2, first)
        }
        val x = M + box + 18f
        val width = W - M - x
        line(m.title.uppercase(), x, y + 14f, width, paint(10f, FADED, Bold))
        line(m.big, x, y + 44f, width, paint(25f, INK, Black), 15f)
        block(m.line, x, y + 52f, width, paint(12f, INK), if (box > 90f) 3 else 2)
        y += height
    }
}

private fun Canvas.charts(w: Wrapped, charts: List<WrapChart>) {
    var y = heading(w, w.chartsTitle)
    charts.forEach { chart ->
        line(chart.title.uppercase(), M, y, W - 2 * M, paint(11f, FADED, Bold))
        y += 12f
        val most = chart.rows.maxOfOrNull { it.amount }?.takeIf { it > 0 } ?: 0.0
        chart.rows.take(5).forEachIndexed { i, row ->
            line("${i + 1}", M, y + 23f, 22f, paint(24f, w.color, Black))
            val value = paint(11f, FADED)
            val valueWidth = value.measureText(row.value)
            drawText(row.value, W - M - valueWidth, y + 16f, value)
            line(row.name, M + 34f, y + 16f, W - 2 * M - 46f - valueWidth, paint(14f, INK, Bold), 11f)
            if (most > 0) {
                val full = W - 2 * M - 34f
                drawRoundRect(RectF(M + 34f, y + 23f, M + 34f + full, y + 27f), 2f, 2f, fill(tint(w.color, 0.12f)))
                drawRoundRect(RectF(M + 34f, y + 23f, M + 34f + (full * (row.amount / most)).toFloat().coerceAtLeast(4f), y + 27f), 2f, 2f, fill(w.color))
            }
            y += 32f
        }
        y += 18f
    }
}

private fun Canvas.signOff(w: Wrapped) {
    val box = RectF(M, H - 128f, W - M, H - 48f)
    drawRoundRect(box, 16f, 16f, fill(w.color))
    block(w.signOff, M + 22f, box.top + 22f, box.width() - 44f, paint(15f, -1, Bold), 3)
}

/** The charts of a page: three short ones fit above the sign-off, a fourth goes to a page of its own. */
fun chartPages(charts: List<WrapChart>): List<List<WrapChart>> = charts.filter { it.rows.isNotEmpty() }.chunked(3)

fun writeWrapped(w: Wrapped, out: OutputStream) {
    val document = PdfDocument()
    var number = 0
    fun page(draw: Canvas.() -> Unit) {
        number++
        val page = document.startPage(PdfDocument.PageInfo.Builder(W, H, number).create())
        page.canvas.draw()
        document.finishPage(page)
    }
    try {
        page { cover(w) }
        val charts = chartPages(w.charts)
        page { numbers(w); footer(w, 2); if (charts.isEmpty()) signOff(w) }
        charts.forEachIndexed { i, group -> page { charts(w, group); if (i == charts.lastIndex) signOff(w); footer(w, 3 + i) } }
        document.writeTo(out)
    } finally { document.close() }
}
