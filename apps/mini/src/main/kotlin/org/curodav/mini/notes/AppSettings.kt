package org.curodav.mini.notes

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** `reminderDay` is 1 (Monday) to 7 (Sunday). */
data class AppSettings(
    val defaultTag: String = "",
    val picturesOnMobile: Boolean = false, val reminder: Boolean = true, val reminderDay: Int = 7, val reminderHour: Int = 18,
)

/** Device preferences, kept in private app storage. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings_notes", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val flow = state.asStateFlow()

    private fun read() = AppSettings(
        prefs.getString("tag", "").orEmpty(), prefs.getBoolean("pictures", false), prefs.getBoolean("reminder", true),
        prefs.getInt("day", 7).coerceIn(1, 7), prefs.getInt("hour", 18).coerceIn(0, 23))

    fun update(change: (AppSettings) -> AppSettings) {
        val s = change(state.value)
        prefs.edit().putString("tag", s.defaultTag).putBoolean("pictures", s.picturesOnMobile)
            .putBoolean("reminder", s.reminder).putInt("day", s.reminderDay).putInt("hour", s.reminderHour).apply()
        state.value = s
    }
}
