package org.curodav.feeds

import org.curodav.design.CurodavAppIdentity
import org.curodav.design.CurodavConnectScreen
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import org.curodav.sdk.Connection
import org.curodav.sdk.Pairing

class MainActivity : ComponentActivity() {
    private val model: FeedsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        org.curodav.design.CurodavAvatar.actions = org.curodav.design.CurodavAvatarActions({ model.push(Screen.Settings) }, null, { feedsSignOut(model.state.value.waiting, model) }, app = "Feeds")
        setContent {
            val settings by model.settings.flow.collectAsState()
            val shell by model.shell.collectAsState()
            CurodavTheme(mode = settings.theme, app = CurodavApp.Feeds) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (shell.connection == null) ConnectScreen(shell, model) else FeedsApp(shell, model)
                }
            }
        }
    }

    override fun onStart() { super.onStart(); model.came() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) { intent.getStringExtra(Intent.EXTRA_TEXT)?.let(model::share); return }
        val data = intent?.data ?: return
        // An article tapped on the widget opens in the reader.
        if (data.toString().startsWith(ITEM_LINK)) { data.lastPathSegment?.let { model.tab(Tab.Articles); model.open(it) }; return }
        if (data.scheme != "curodav" || data.host !in setOf("pair", "pair-all")) return
        Pairing.open(this, data.toString(), model::connect)
    }
}

@Composable
fun feedsApp() = CurodavAppIdentity("Feeds", colorResource(R.color.ic_launcher_background), painterResource(R.drawable.ic_launcher_foreground))

@Composable
private fun ConnectScreen(shell: Shell, model: FeedsViewModel) {
    val context = LocalContext.current
    CurodavConnectScreen(feedsApp(), shell.connecting, shell.message, if (BuildConfig.DEBUG) "http://10.0.2.2:8464" else "https://",
        { text -> Pairing.read(context, text)?.also(model::connect) != null }, { url, token -> model.connect(Connection(url, token)) })
}
