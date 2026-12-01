package org.curodav.pineart

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.curodav.design.ThemeMode

data class AppSettings(val theme: ThemeMode = ThemeMode.System, val dynamicColor: Boolean = false)

/** Device preferences, kept in private app storage. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(AppSettings(
        runCatching { ThemeMode.valueOf(prefs.getString("theme", "")!!) }.getOrDefault(ThemeMode.System), prefs.getBoolean("dynamic", false)))
    val flow = state.asStateFlow()

    fun update(change: (AppSettings) -> AppSettings) {
        val next = change(state.value)
        prefs.edit().putString("theme", next.theme.name).putBoolean("dynamic", next.dynamicColor).apply()
        state.value = next
    }
}
