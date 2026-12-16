package org.curodav.design

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/** Material shared-axis motion, the one style of all apps. The system's "Remove animations" setting turns it off. */
object CurodavMotion {
    const val Short = 60
    const val Medium = 150
    const val Long = 220
    val Slide = 30.dp
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    fun <T> enter(): FiniteAnimationSpec<T> = tween(Medium, Short / 2, Emphasized)
    /** Between tabs the new screen shows at once, with only a short fade. */
    fun <T> tab(): FiniteAnimationSpec<T> = tween(Short * 2, easing = Emphasized)
    fun <T> exit(): FiniteAnimationSpec<T> = tween(Short)
    /** Lists, selection and sizes: quick, no bounce. */
    fun <T> spring(): FiniteAnimationSpec<T> = androidx.compose.animation.core.spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)
    val offset: FiniteAnimationSpec<IntOffset> = tween(Long, easing = Emphasized)
}

/**
 * The app's screens: deeper screens slide in from the side they lead to, going back reverses it, and tabs (the same
 * depth) slide the way their [order] lies, or fade when it does not say. Only a change of [key] animates; other changes
 * to the target update the screen in place.
 */
@Composable
fun <T> CurodavScreens(target: T, depth: (T) -> Int, key: (T) -> Any?, modifier: Modifier = Modifier, order: (T) -> Int = { 0 }, content: @Composable (T) -> Unit) {
    val slide = with(LocalDensity.current) { CurodavMotion.Slide.roundToPx() }
    val nested = LocalInScreens.current
    val lean = with(LocalDensity.current) { 16.dp.toPx() }
    val shrink = if (nested) Modifier else Modifier.graphicsLayer {
        val p = CurodavBack.progress
        if (p > 0f) {
            val s = 1f - 0.08f * p
            scaleX = s; scaleY = s
            translationX = (if (CurodavBack.fromLeft) 1f else -1f) * lean * p
            shape = RoundedCornerShape(28.dp * p); clip = true
        }
    }
    CompositionLocalProvider(LocalInScreens provides true) {
    AnimatedContent(target, modifier.then(shrink), transitionSpec = {
        val step = (depth(targetState) - depth(initialState)).takeIf { it != 0 } ?: (order(targetState) - order(initialState))
        when {
            step > 0 -> axis(slide)
            step < 0 -> axis(-slide)
            else -> fadeIn(CurodavMotion.tab()) togetherWith fadeOut(CurodavMotion.exit())
        }
    }, contentKey = key, label = "screens") { content(it) }
    }
}

/** How far the back gesture has been pulled (0 to 1) and from which side, shared by the handler and the screens it shrinks. */
internal object CurodavBack {
    var progress by mutableFloatStateOf(0f)
    var fromLeft by mutableStateOf(true)
}

/** Screens inside screens (Settings inside an app) do not shrink a second time. */
private val LocalInScreens = compositionLocalOf { false }

/**
 * Back that follows the finger (Android's predictive back): while the edge is pulled the screen shrinks a little and leans
 * away from that edge, letting go goes back, and pulling back cancels. Use it wherever back leaves a screen; a plain
 * BackHandler stays for closing a sheet, a menu or the reader's bars.
 */
@Composable
fun CurodavBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val back by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect { e -> CurodavBack.fromLeft = e.swipeEdge == BackEventCompat.EDGE_LEFT; CurodavBack.progress = e.progress }
            back()
            settle()
        } catch (c: kotlinx.coroutines.CancellationException) {
            withContext(NonCancellable) { settle() }
            throw c
        }
    }
}

private suspend fun settle() {
    val from = CurodavBack.progress
    if (from == 0f) return
    animate(from, 0f, animationSpec = tween(CurodavMotion.Long, easing = CurodavMotion.Emphasized)) { v, _ -> CurodavBack.progress = v }
}

private fun axis(by: Int): ContentTransform =
    (slideInHorizontally(CurodavMotion.offset) { by } + fadeIn(CurodavMotion.enter())) togetherWith
        (slideOutHorizontally(CurodavMotion.offset) { -by } + fadeOut(CurodavMotion.exit()))

/** A part that comes and goes (a banner, a row of chips, a bar): it grows open and fades in. */
@Composable
fun CurodavReveal(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, modifier, enter = expandVertically(CurodavMotion.spring()) + fadeIn(CurodavMotion.enter()),
        exit = shrinkVertically(CurodavMotion.spring()) + fadeOut(CurodavMotion.exit())) { content() }
}

/** The bottom navigation bar, which slides away while a pushed screen is shown. */
@Composable
fun CurodavBottomBarSlot(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = slideInVertically(CurodavMotion.offset) { it } + fadeIn(CurodavMotion.enter()),
        exit = slideOutVertically(CurodavMotion.offset) { it } + fadeOut(CurodavMotion.exit())) { content() }
}

/** Loading, empty and filled states swap with a short fade instead of a jump. */
@Composable
fun <T> CurodavSwap(target: T, modifier: Modifier = Modifier, key: (T) -> Any? = { it }, content: @Composable (T) -> Unit) {
    AnimatedContent(target, modifier, transitionSpec = { fadeIn(CurodavMotion.enter()) togetherWith fadeOut(CurodavMotion.exit()) }, contentKey = key, label = "swap") { content(it) }
}

/** A tile or card that gives a little under the finger. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.curodavPress(onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val source = androidx.compose.runtime.remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, CurodavMotion.spring(), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
        .combinedClickable(source, androidx.compose.material3.ripple(), onClick = onClick, onLongClick = onLongClick)
}

/**
 * "More options" inside a sheet or form: the fields used now and then stay folded away until asked for, so a sheet
 * shows only its main choice. It opens by itself when [open] is true (for example when one of its fields is set).
 */
@Composable
fun CurodavMoreOptions(label: String = "More options", open: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var shown by rememberSaveable { mutableStateOf(open) }
    val turn by animateFloatAsState(if (shown) 180f else 0f, CurodavMotion.spring(), label = "more")
    Row(Modifier.fillMaxWidth().clickable { shown = !shown }.padding(vertical = CurodavSpacing.Md), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Icon(Icons.Filled.ExpandMore, if (shown) "Fold" else "Open", Modifier.rotate(turn), tint = MaterialTheme.colorScheme.primary)
    }
    CurodavReveal(shown) {
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(CurodavSpacing.Sm)) { content() }
    }
}
