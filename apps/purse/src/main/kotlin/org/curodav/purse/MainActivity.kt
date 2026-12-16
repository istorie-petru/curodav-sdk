package org.curodav.purse

import org.curodav.design.CurodavAppIdentity
import org.curodav.design.CurodavAppMark
import org.curodav.design.CurodavConnectScreen
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import org.curodav.design.CurodavApp
import org.curodav.design.CurodavBrandMark
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavScanButton
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTheme
import org.curodav.design.hasScreenLock
import org.curodav.design.rememberCurodavUnlock
import org.curodav.sdk.Connection
import org.curodav.sdk.Pairing

/** The add widget and the launcher shortcut open straight on a new entry. */
const val ACTION_ADD = "org.curodav.purse.ADD"

class MainActivity : ComponentActivity() {
    private val model: PurseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        org.curodav.design.CurodavAvatar.actions = org.curodav.design.CurodavAvatarActions({ model.show(Screen.Settings) }, { model.show(Screen.Statistics) }, { purseSignOut(model.state.value, model) }, app = "Purse")
        setContent {
            val settings by model.settings.flow.collectAsState()
            val shell by model.shell.collectAsState()
            // With the lock on, the recent apps view and screenshots show nothing of the money.
            LaunchedEffect(settings.lock) {
                if (settings.lock && hasScreenLock(this@MainActivity)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            CurodavTheme(mode = settings.theme, app = CurodavApp.Purse) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when {
                        shell.connection == null -> ConnectScreen(shell, model)
                        shell.locked -> LockScreen(model)
                        else -> PurseApp(shell, model)
                    }
                }
            }
        }
    }

    override fun onStart() { super.onStart(); model.came() }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) model.left() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(intent: Intent?) {
        if (intent?.action == ACTION_ADD) { model.adding(); return }
        val data = intent?.data ?: return
        if (data.scheme != "curodav" || data.host !in setOf("pair", "pair-all")) return
        Pairing.open(this, data.toString(), model::connect)
    }
}

@Composable
fun purseApp() = CurodavAppIdentity("Purse", colorResource(R.color.ic_launcher_background), painterResource(R.drawable.ic_launcher_foreground))

@Composable
private fun LockScreen(model: PurseViewModel) {
    val unlock = rememberCurodavUnlock("Curodav Purse", "Your money is locked")
    LaunchedEffect(Unit) { unlock(model::unlocked) }
    Column(Modifier.fillMaxSize().padding(CurodavSpacing.Xl), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        CurodavAppMark(purseApp())
        Text("Purse is locked", style = MaterialTheme.typography.titleLarge)
        CurodavButton("Unlock", { unlock(model::unlocked) })
    }
}

@Composable
private fun ConnectScreen(shell: Shell, model: PurseViewModel) {
    val context = LocalContext.current
    CurodavConnectScreen(purseApp(), shell.connecting, shell.message, if (BuildConfig.DEBUG) "http://10.0.2.2:8464" else "https://",
        { text -> Pairing.read(context, text)?.also(model::connect) != null }, { url, token -> model.connect(Connection(url, token)) }, before = "switch Finance on")
}
