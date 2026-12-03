package org.curodav.purse

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.curodav.design.ThemeMode

data class AppSettings(val theme: ThemeMode = ThemeMode.System, val lock: Boolean = true, val hideInWidget: Boolean = false, val reminders: Boolean = true)

/** Device preferences, kept in private app storage. */
class Settings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(AppSettings(
        runCatching { ThemeMode.valueOf(prefs.getString("theme", "")!!) }.getOrDefault(ThemeMode.System),
        prefs.getBoolean("lock", true), prefs.getBoolean("hide_widget", false), prefs.getBoolean("reminders", true)))
    val flow = state.asStateFlow()

    fun update(change: (AppSettings) -> AppSettings) {
        val next = change(state.value)
        prefs.edit().putString("theme", next.theme.name).putBoolean("lock", next.lock).putBoolean("hide_widget", next.hideInWidget).putBoolean("reminders", next.reminders).apply()
        state.value = next
    }

    companion object {
        @Volatile private var one: Settings? = null
        fun get(context: Context): Settings = one ?: synchronized(this) { one ?: Settings(context.applicationContext).also { one = it } }
    }
}
