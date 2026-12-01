package org.curodav.plack

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavScanButton
import org.curodav.sdk.Connection
import org.curodav.sdk.pairingConnection

@Composable
fun ConnectScreen(state: MediaState, model: MediaViewModel) {
    var url by rememberSaveable { mutableStateOf(if (BuildConfig.DEBUG) "http://10.0.2.2:8464" else "https://") }
    var token by rememberSaveable { mutableStateOf("") }
    Scaffold { pad ->
        Column(Modifier.padding(pad).padding(CurodavSpacing.Xl), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            BrandMark(CurodavSpacing.Xl * 3)
            Text("Connect to Curodav", style = MaterialTheme.typography.headlineMedium)
            Text("Create a token in Settings > API access with the media switches on, then scan the QR code it shows, open its link on this phone, or paste the address and token here.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val pairContext = androidx.compose.ui.platform.LocalContext.current
            CurodavScanButton("That code does not connect Curodav", !state.loading) { text -> org.curodav.sdk.Pairing.read(pairContext, text)?.also { model.connect(it) } != null }
            OutlinedTextField(url, { url = it }, label = { Text("Server address") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(token, { token = it.trim() }, label = { Text("Access token") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            CurodavButton("Connect", { model.connect(Connection(url.trim(), token)) }, enabled = token.isNotEmpty() && url.isNotBlank() && !state.loading)
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
