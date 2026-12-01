package org.curodav.pineart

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
import org.curodav.design.CurodavSpacing
import org.curodav.design.ReaderColors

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

/** A sheet of settings that scrolls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Xl).padding(bottom = CurodavSpacing.Xl)) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = CurodavSpacing.Md))
            content()
        }
    }
}

/** One labelled set of choices, wrapping so that all are in sight. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = CurodavSpacing.Sm))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
        options.forEach { (value, name) -> FilterChip(value == selected, { onSelect(value) }, { Text(name) }) }
    }
}
