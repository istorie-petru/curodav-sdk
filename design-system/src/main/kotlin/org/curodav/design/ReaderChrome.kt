package org.curodav.design

/* The frame every reader shares (Plack books and comics, Pineart pictures): full screen, the screen kept on, page brightness and volume-key turning, and the bars that fade in on a tap. */

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** The volume keys turn pages while a reader asks for them. */
object ReaderKeys { var turn: ((forward: Boolean) -> Unit)? = null }

/** Hides the system bars while the page is alone, keeps the screen on and sets the reader's own brightness. */
@Composable
fun ReaderWindow(chrome: Boolean, keepOn: Boolean, brightness: Float, lightPage: Boolean, volumeKeys: Boolean, turn: (Boolean) -> Unit) {
    val view = LocalView.current
    val activity = LocalContext.current as Activity
    DisposableEffect(chrome, keepOn, brightness, lightPage) {
        val window = activity.window
        val insets = WindowCompat.getInsetsController(window, view)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        // The reader's bars are dark, so the clock and battery are drawn light over them.
        insets.isAppearanceLightStatusBars = false
        insets.isAppearanceLightNavigationBars = false
        if (chrome) insets.show(WindowInsetsCompat.Type.systemBars()) else insets.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = keepOn
        // While reading, the side edges turn pages instead of going back: a middle band of both edges
        // (Android allows 200dp per edge) is kept from the system's back gesture. Back stays on the top bar
        // and on the edges above and below the band.
        val exclude = Runnable {
            val d = view.resources.displayMetrics.density
            val band = (200 * d).toInt().coerceAtMost(view.height)
            val top = (view.height - band) / 2
            val edge = (40 * d).toInt()
            view.systemGestureExclusionRects = if (chrome || view.width == 0) emptyList()
                else listOf(android.graphics.Rect(0, top, edge, top + band), android.graphics.Rect(view.width - edge, top, view.width, top + band))
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) view.post(exclude)
        window.attributes = window.attributes.apply { screenBrightness = if (brightness < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else brightness.coerceIn(0.02f, 1f) }
        onDispose {}
    }
    // Leaving, the bars go back to what suits the app's theme.
    val light = !isSystemInDarkTheme()
    DisposableEffect(Unit) {
        onDispose {
            val insets = WindowCompat.getInsetsController(activity.window, view)
            insets.show(WindowInsetsCompat.Type.systemBars())
            insets.isAppearanceLightStatusBars = light
            insets.isAppearanceLightNavigationBars = light
            view.keepScreenOn = false
            if (android.os.Build.VERSION.SDK_INT >= 29) view.systemGestureExclusionRects = emptyList()
            activity.window.attributes = activity.window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
    }
    DisposableEffect(volumeKeys, turn) {
        ReaderKeys.turn = if (volumeKeys) turn else null
        onDispose { ReaderKeys.turn = null }
    }
}

/** The bar over the top of a page: back, the title and what is open. */
@Composable
fun BoxScope.ReaderTop(visible: Boolean, title: String, subtitle: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    AnimatedVisibility(visible, Modifier.align(Alignment.TopCenter), fadeIn() + slideInVertically { -it }, fadeOut() + slideOutVertically { -it }) {
        CompositionLocalProvider(LocalContentColor provides ReaderColors.onScrim) {
            Row(Modifier.fillMaxWidth().background(ReaderColors.scrim).statusBarsPadding().padding(CurodavSpacing.Xs), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Column(Modifier.weight(1f).padding(horizontal = CurodavSpacing.Sm)) {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    if (subtitle.isNotEmpty()) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                actions()
            }
        }
    }
}

@Composable
fun BoxScope.ReaderBottom(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(visible, Modifier.align(Alignment.BottomCenter), fadeIn() + slideInVertically { it }, fadeOut() + slideOutVertically { it }) {
        CompositionLocalProvider(LocalContentColor provides ReaderColors.onScrim) {
            Column(Modifier.fillMaxWidth().background(ReaderColors.scrim).navigationBarsPadding().padding(horizontal = CurodavSpacing.Md, vertical = CurodavSpacing.Xs), content = content)
        }
    }
}
