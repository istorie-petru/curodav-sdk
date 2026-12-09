package org.curodav.plack

import org.curodav.design.CurodavConnectScreen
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
    val context = androidx.compose.ui.platform.LocalContext.current
    CurodavConnectScreen(plackApp(), state.loading, state.message, if (BuildConfig.DEBUG) "http://10.0.2.2:8464" else "https://",
        { text -> org.curodav.sdk.Pairing.read(context, text)?.also { model.connect(it) } != null }, { url, token -> model.connect(Connection(url, token)) })
}
