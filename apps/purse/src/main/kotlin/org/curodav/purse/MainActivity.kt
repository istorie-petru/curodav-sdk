package org.curodav.purse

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
        Pairing.read(this, data.toString())?.let(model::connect)
    }
}

@Composable
fun BrandMark() = CurodavBrandMark(colorResource(R.color.ic_launcher_background), painterResource(R.drawable.ic_launcher_foreground), CurodavSpacing.Xl * 3)

@Composable
private fun LockScreen(model: PurseViewModel) {
    val unlock = rememberCurodavUnlock("Curodav Purse", "Your money is locked")
    LaunchedEffect(Unit) { unlock(model::unlocked) }
    Column(Modifier.fillMaxSize().padding(CurodavSpacing.Xl), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        BrandMark()
        Text("Purse is locked", style = MaterialTheme.typography.titleLarge)
        CurodavButton("Unlock", { unlock(model::unlocked) })
    }
}

@Composable
private fun ConnectScreen(shell: Shell, model: PurseViewModel) {
    var url by rememberSaveable { mutableStateOf(if (BuildConfig.DEBUG) "http://10.0.2.2:8464" else "https://") }
    var token by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    Scaffold { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(CurodavSpacing.Xl), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            BrandMark()
            Text("Connect to Curodav", style = MaterialTheme.typography.headlineMedium)
            Text("In Curodav on the web, switch Finance on, then open Settings > Connections and press Connect all. Scan the code, open its link on this phone, or paste the address and the Purse token here.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            CurodavScanButton("That code does not connect Curodav Purse", !shell.connecting) { text -> Pairing.read(context, text)?.also(model::connect) != null }
            OutlinedTextField(url, { url = it }, label = { Text("Server address") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(token, { token = it.trim() }, label = { Text("Access token") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            CurodavButton("Connect", { model.connect(Connection(url.trim(), token)) }, enabled = token.isNotEmpty() && url.isNotBlank() && !shell.connecting)
            shell.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
