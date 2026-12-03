package org.curodav.design

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network

/** Tells when the phone gets or loses its network; the returned function stops telling. */
fun watchNetwork(context: Context, changed: (online: Boolean) -> Unit): () -> Unit {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return {}
    if (manager.activeNetwork == null) changed(false)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = changed(true)
        override fun onLost(network: Network) = changed(false)
    }
    manager.registerDefaultNetworkCallback(callback)
    return { runCatching { manager.unregisterNetworkCallback(callback) } }
}
