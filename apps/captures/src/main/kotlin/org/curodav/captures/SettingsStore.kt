package org.curodav.captures

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.curodav.design.ThemeMode

/**
 * Device preferences. Backup is off until the user turns it on; [folders] null means "the camera's own folders".
 * [columns] is the grid's density, changed by pinching.
 */
data class AppSettings(
    val theme: ThemeMode = ThemeMode.System,
    val backup: Boolean = false,
    val folders: Set<String>? = null,
    val wifiOnly: Boolean = true,
    val charging: Boolean = true,
    val videos: Boolean = true,
    val columns: Int = 4,
    val batteryAsked: Boolean = false,
    /** A picture edited on the phone after backup: "copy" keeps both on the server, "replace" puts the edit in place of the server's copy. */
    val edits: String = "copy",
    /** Remove phone copies: never anything taken in the last this many days. */
    val keepDays: Int = 30,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(AppSettings(
        theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", "")!!) }.getOrDefault(ThemeMode.System),
        backup = prefs.getBoolean("backup", false),
        folders = if (prefs.contains("folders")) prefs.getStringSet("folders", emptySet())!!.toSet() else null,
        wifiOnly = prefs.getBoolean("wifi_only", true),
        charging = prefs.getBoolean("charging", true),
        videos = prefs.getBoolean("videos", true),
        columns = prefs.getInt("columns", 4).coerceIn(2, org.curodav.captures.data.Logic.MAX_COLUMNS),
        batteryAsked = prefs.getBoolean("battery_asked", false),
        edits = prefs.getString("edits", "copy")!!.takeIf { it in setOf("copy", "replace") } ?: "copy",
        keepDays = prefs.getInt("keep_days", 30).takeIf { it in org.curodav.captures.data.Logic.KEEP_DAYS } ?: 30,
    ))
    val flow = state.asStateFlow()
    val value get() = state.value

    fun update(change: (AppSettings) -> AppSettings) {
        val next = change(state.value)
        prefs.edit().apply {
            putString("theme", next.theme.name); putBoolean("backup", next.backup); putBoolean("wifi_only", next.wifiOnly)
            putBoolean("charging", next.charging); putBoolean("videos", next.videos); putInt("columns", next.columns)
            putBoolean("battery_asked", next.batteryAsked); putString("edits", next.edits); putInt("keep_days", next.keepDays)
            if (next.folders == null) remove("folders") else putStringSet("folders", next.folders)
        }.apply()
        state.value = next
    }
}
