package org.curodav.sdk

import android.content.Context

/** Keeps the server address and token on the device (private app storage). */
class ConnectionStore(context: Context) {
    private val prefs = context.getSharedPreferences("curodav_connection", Context.MODE_PRIVATE)

    fun load(): Connection? {
        val url = prefs.getString("url", null) ?: return null
        val token = prefs.getString("token", null) ?: return null
        return Connection(url, token)
    }

    fun save(connection: Connection) {
        prefs.edit().putString("url", connection.baseUrl).putString("token", connection.token).apply()
    }

    fun clear() = prefs.edit().clear().apply()
}
