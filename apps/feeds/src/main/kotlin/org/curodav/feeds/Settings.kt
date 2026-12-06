package org.curodav.feeds

import android.content.Context
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.curodav.design.ThemeMode
import org.curodav.feeds.data.DigestPlan

data class AppSettings(val theme: ThemeMode = ThemeMode.System, val plan: DigestPlan = DigestPlan(), val unreadFirst: Boolean = true)

/** Device preferences, kept in private app storage. */
class Settings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(AppSettings(
        runCatching { ThemeMode.valueOf(prefs.getString("theme", "")!!) }.getOrDefault(ThemeMode.System),
        DigestPlan(LocalTime.ofSecondOfDay(prefs.getLong("morning", 8 * 3600L)), LocalTime.ofSecondOfDay(prefs.getLong("evening", 18 * 3600L)), prefs.getInt("count", 2), prefs.getBoolean("digest", true)),
        prefs.getBoolean("unread_first", true)))
    val flow = state.asStateFlow()

    fun update(change: (AppSettings) -> AppSettings) {
        val next = change(state.value)
        prefs.edit().putString("theme", next.theme.name).putLong("morning", next.plan.morning.toSecondOfDay().toLong()).putLong("evening", next.plan.evening.toSecondOfDay().toLong())
            .putInt("count", next.plan.count).putBoolean("digest", next.plan.on).putBoolean("unread_first", next.unreadFirst).apply()
        state.value = next
    }

    companion object {
        @Volatile private var one: Settings? = null
        fun get(context: Context): Settings = one ?: synchronized(this) { one ?: Settings(context.applicationContext).also { one = it } }
    }
}
