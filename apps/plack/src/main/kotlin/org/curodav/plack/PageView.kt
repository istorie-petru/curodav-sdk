package org.curodav.plack

import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.ArrowKeyMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.UnderlineSpan
import android.view.ActionMode
import android.view.GestureDetector
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import org.curodav.design.HighlightColors
import org.curodav.sdk.Highlight

private class HighlightSpan(color: Int) : BackgroundColorSpan(color)
private class NoteSpan : UnderlineSpan()

/** What the page tells the reader around it. */
interface PageEvents {
    /** The first character on screen, the page number and how many pages the part has (1 of 1 when scrolling). */
    fun placed(at: Int, page: Int, pages: Int, byUser: Boolean)
    /** The reader went past the start (-1) or end (+1) of this part. */
    fun beyond(direction: Int)
    fun tappedMiddle()
    fun tapped(highlight: Highlight)
    fun selected(start: Int, end: Int, action: String)
}

/** How the page is set: sizes in pixels. */
data class PageStyle(
    val ink: Int, val face: Typeface, val sizeSp: Float, val line: Float, val sidePx: Int, val topPx: Int, val bottomPx: Int,
    val justify: Boolean, val hyphenate: Boolean, val paged: Boolean,
)

/**
 * One part of a book as selectable native text. Scrolled, it is a long page; paged, the same text is shown one screenful at
 * a time, cut between lines, and turned by taps, swipes or the volume keys.
 */
class PageView(context: Context) : ScrollView(context) {
    var events: PageEvents? = null
    private val text = TextView(context)
    private var shownText: SpannableStringBuilder? = null
    private var style: PageStyle? = null
    private var marks: List<Pair<Highlight, IntRange>> = emptyList()
    /** The first line of each page. */
    private var starts: List<Int> = listOf(0)
    private var page = 0
    private var anchor = 0
    private var settling = false
    private val report = Runnable { notePlace(byUser = true) }

    init {
        isVerticalScrollBarEnabled = false
        text.setTextIsSelectable(true)
        text.movementMethod = ArrowKeyMovementMethod.getInstance()
        text.breakStrategy = Layout.BREAK_STRATEGY_HIGH_QUALITY
        text.customSelectionActionModeCallback = object : ActionMode.Callback {
            private val actions = listOf("cite" to "Copy with citation", "lookup" to "Look up") + HighlightColors.byName.keys.map { it to it.replaceFirstChar { c -> c.uppercase() } } + ("note" to "Add note") + ("search" to "Find in book")
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                actions.forEachIndexed { i, a -> menu.add(Menu.NONE, FIRST + i, i, a.second) }
                return true
            }
            override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false
            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                val action = actions.getOrNull(item.itemId - FIRST) ?: return false
                val start = minOf(text.selectionStart, text.selectionEnd); val end = maxOf(text.selectionStart, text.selectionEnd)
                if (start in 0 until end) events?.selected(start, end, action.first)
                mode.finish()
                return true
            }
            override fun onDestroyActionMode(mode: ActionMode) {}
        }
        var hadSelection = false
        val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean { hadSelection = text.hasSelection(); return false }
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (hadSelection) return false
                val at = text.getOffsetForPosition(e.x, e.y)
                val hit = marks.lastOrNull { at in it.second }
                val across = e.x / width.coerceAtLeast(1)
                when {
                    hit != null -> events?.tapped(hit.first)
                    style?.paged == true && across < 0.28f -> turn(false)
                    style?.paged == true && across > 0.72f -> turn(true)
                    else -> events?.tappedMiddle()
                }
                return false
            }
            override fun onFling(first: MotionEvent?, e: MotionEvent, vx: Float, vy: Float): Boolean {
                if (first == null || text.hasSelection()) return false
                val across = e.x - first.x
                val far = 60 * resources.displayMetrics.density
                if (kotlin.math.abs(across) > far && kotlin.math.abs(across) > 2 * kotlin.math.abs(e.y - first.y)) {
                    if (style?.paged == true) turn(across < 0) else events?.beyond(if (across < 0) 1 else -1)
                }
                return false
            }
        })
        @Suppress("ClickableViewAccessibility")
        text.setOnTouchListener { _, e -> gestures.onTouchEvent(e); false }
        isFillViewport = true
        addView(text)
        setOnScrollChangeListener { _, _, _, _, _ -> if (!settling && style?.paged == false) { removeCallbacks(report); postDelayed(report, 350) } }
    }

    // A paged view never scrolls by itself: not by dragging, and not to follow a selection.
    override fun onInterceptTouchEvent(e: MotionEvent) = style?.paged != true && super.onInterceptTouchEvent(e)
    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent) = style?.paged != true && super.onTouchEvent(e)
    override fun requestChildRectangleOnScreen(child: View, rectangle: Rect, immediate: Boolean) =
        style?.paged != true && super.requestChildRectangleOnScreen(child, rectangle, immediate)

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(w, h, oldW, oldH)
        if (shownText != null && h != oldH) { style?.let { apply(it) }; settle(anchor, byUser = false) }
    }

    fun turn(forward: Boolean) {
        val paged = style?.paged == true
        if (paged) {
            val next = page + if (forward) 1 else -1
            if (next in starts.indices) { showPage(next); notePlace(true) } else events?.beyond(if (forward) 1 else -1)
        } else if (canScrollVertically(if (forward) 1 else -1)) smoothScrollBy(0, (if (forward) 1 else -1) * (height * 0.88f).toInt())
        else events?.beyond(if (forward) 1 else -1)
    }

    private fun apply(next: PageStyle) {
        text.setTextColor(next.ink)
        text.typeface = next.face
        text.textSize = next.sizeSp
        text.setLineSpacing(0f, next.line)
        text.justificationMode = if (next.justify) Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE
        text.hyphenationFrequency = if (next.hyphenate) Layout.HYPHENATION_FREQUENCY_NORMAL else Layout.HYPHENATION_FREQUENCY_NONE
        // Room below the last line lets the final page start at the top of the screen.
        text.setPadding(next.sidePx, next.topPx, next.sidePx, if (next.paged) height else next.bottomPx)
    }

    /** Shows `styled` opened at the character `target`; `byUser` says the reader chose this place, so it counts as read. */
    fun show(styled: SpannableStringBuilder, target: Int, byUser: Boolean, highlights: List<Pair<Highlight, IntRange>>, next: PageStyle) {
        val newText = shownText !== styled
        val newStyle = style != next
        if (newText || newStyle) {
            val at = if (newText) target else anchor
            style = next
            if (newText) { shownText = styled; marks = emptyList() }
            apply(next)
            if (newText) text.setText(styled, TextView.BufferType.SPANNABLE)
            settle(at, byUser && newText)
        }
        if (newText || marks != highlights) paint(highlights)
    }

    private fun paint(highlights: List<Pair<Highlight, IntRange>>) {
        val buffer = text.text as? Spannable ?: return
        buffer.getSpans(0, buffer.length, HighlightSpan::class.java).forEach { buffer.removeSpan(it) }
        buffer.getSpans(0, buffer.length, NoteSpan::class.java).forEach { buffer.removeSpan(it) }
        highlights.forEach { (h, range) ->
            if (range.isEmpty() || range.last >= buffer.length) return@forEach
            val color = (HighlightColors.byName[h.color] ?: HighlightColors.byName.getValue("yellow")).toArgb()
            buffer.setSpan(HighlightSpan(color), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (h.note.isNotEmpty()) buffer.setSpan(NoteSpan(), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        marks = highlights
    }

    /** After the text is laid out: cuts it into pages and goes to the character `at`. */
    private fun settle(at: Int, byUser: Boolean) {
        settling = true
        anchor = at
        post {
            val layout = text.layout
            val s = style
            if (layout == null || s == null || height == 0) { if (isAttachedToWindow) settle(at, byUser) ; return@post }
            val offset = at.coerceIn(0, text.length())
            val line = layout.getLineForOffset(offset)
            if (s.paged) {
                val room = height - s.topPx - s.bottomPx
                val found = mutableListOf(0)
                for (i in 0 until layout.lineCount) {
                    if (i > found.last() && layout.getLineBottom(i) - layout.getLineTop(found.last()) > room) found.add(i)
                }
                // Spacing left over at the end of a part is not a page of its own.
                while (found.size > 1 && text.text.substring(layout.getLineStart(found.last())).isBlank()) found.removeAt(found.lastIndex)
                starts = found
                showPage(starts.indexOfLast { it <= line }.coerceAtLeast(0))
            } else {
                text.clipBounds = null
                scrollTo(0, if (offset <= 0) 0 else layout.getLineTop(line) + s.topPx)
            }
            post { settling = false; notePlace(byUser, keep = !byUser) }
        }
    }

    private fun showPage(index: Int) {
        val layout = text.layout ?: return
        val s = style ?: return
        page = index.coerceIn(starts.indices)
        val first = starts[page]
        val last = if (page < starts.lastIndex) starts[page + 1] - 1 else layout.lineCount - 1
        val top = layout.getLineTop(first)
        val room = height - s.topPx - s.bottomPx
        text.clipBounds = Rect(0, s.topPx + top, text.width.coerceAtLeast(width), s.topPx + minOf(layout.getLineBottom(last), top + room))
        scrollTo(0, top)
    }

    private fun notePlace(byUser: Boolean, keep: Boolean = false) {
        val layout = text.layout ?: return
        val s = style ?: return
        val line = if (s.paged) starts.getOrElse(page) { 0 } else layout.getLineForVertical((scrollY - s.topPx).coerceAtLeast(0))
        // Re-laying the same place out (new text size, rotation) must not creep backwards.
        if (!keep) anchor = layout.getLineStart(line)
        events?.placed(anchor, if (s.paged) page + 1 else 1, if (s.paged) starts.size else 1, byUser)
    }

    private companion object { const val FIRST = 0x7000 }
}
