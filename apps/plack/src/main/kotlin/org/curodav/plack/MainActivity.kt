package org.curodav.plack

import org.curodav.design.ReaderKeys
import android.content.Intent
import android.os.Bundle
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Refresh
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import org.curodav.design.CurodavTheme
import org.curodav.sdk.Connection

class MainActivity : ComponentActivity() {
    private val model: MediaViewModel by viewModels()

    override fun onResume() {
        super.onResume()
        model.refreshIfOld()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pair(intent)
        widget(intent)
    }

    /** The Continue reading widget opens a book where it was left. */
    private fun widget(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "curodav-plack" || data.host != "read") return
        val uid = data.lastPathSegment ?: return
        val item = model.state.value.items.firstOrNull { it.uid == uid } ?: return
        if (item.readableFile() != null) model.open(item) else model.show(Screen.Item(uid))
    }

    private fun pair(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "curodav" || data.host !in setOf("pair", "pair-all")) return
        org.curodav.sdk.Pairing.open(this, data.toString(), model::connect)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val turn = ReaderKeys.turn
        if (turn != null && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            turn(keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) { pair(intent); widget(intent) }
        org.curodav.design.CurodavAvatar.actions = org.curodav.design.CurodavAvatarActions({ model.show(Screen.Settings) }, { model.show(Screen.Statistics) }, { plackSignOut(model) }, app = "Plack", places = {
            listOf(org.curodav.design.CurodavShortcut("Downloads", androidx.compose.material.icons.Icons.Filled.DownloadDone) { model.show(Screen.Downloads) },
                org.curodav.design.CurodavShortcut("Refresh", androidx.compose.material.icons.Icons.Filled.Refresh, model.state.value.items.size.toString()) { model.refresh() })
        })
        setContent {
            val saved = rememberSaveableStateHolder()
            val settings by model.settingsStore.flow.collectAsState()
            CurodavTheme(dynamicColor = settings.dynamicColor, mode = settings.theme, app = org.curodav.design.CurodavApp.Plack) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val state by model.state.collectAsState()
                    // Keyed by the connection read here, so covers appear as soon as the app is paired.
                    val covers = remember(state.connection) { model.server?.let { covers(applicationContext, it) } }
                    CompositionLocalProvider(LocalCovers provides covers) {
                        val open = state.open
                        when {
                            state.connection == null -> ConnectScreen(state, model)
                            else -> {
                                // The tabs stay composed under a book, so closing it returns to the same place.
                                if (open == null) saved.SaveableStateProvider("app") { MediaApp(state, model) } else ReaderScreen(open, model)
                            }
                        }
                    }
                }
            }
        }
    }
}
