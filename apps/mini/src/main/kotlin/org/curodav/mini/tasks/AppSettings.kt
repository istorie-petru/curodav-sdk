package org.curodav.mini.tasks

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AgendaView(val label: String, val days: Int) { Schedule("List", 60), ThreeDays("3 Day", 3), Week("Week", 7), Month("Month", 31) }

data class AppSettings(val sundayFirst: Boolean = false, val defaultView: AgendaView = AgendaView.Schedule)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings_tasks", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(AppSettings(
        prefs.getBoolean("sunday", false),
        runCatching { AgendaView.valueOf(prefs.getString("view", "Schedule")!!) }.getOrDefault(AgendaView.Schedule)))
    val flow = state.asStateFlow()

    fun update(change: (AppSettings) -> AppSettings) {
        val next = change(state.value)
        state.value = next
        prefs.edit().putBoolean("sunday", next.sundayFirst).putString("view", next.defaultView.name).apply()
    }
}
