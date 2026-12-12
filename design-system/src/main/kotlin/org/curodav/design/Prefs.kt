package org.curodav.design

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.profile
import org.json.JSONArray
import org.json.JSONObject

/*
 * The settings every app shares, kept by design-system so the shared Settings pages and the theme read the same values:
 * look, accent and text size, notification rules and quiet hours, where downloads go, and the screen-privacy switch.
 * Each app keeps its own copy (Android apps cannot read each other's settings); the look follows the account on the web.
 */

/** How one kind of notification arrives. */
enum class NotifyRule(val label: String) { Sound("Sound"), Silent("Silent"), Off("Off") }

data class CurodavPrefs(
    /** "account" (as on the web) or a [CurodavLook] key. */
    val look: String = "account",
    /** "app" (the app's own colour) or "account" (the accent chosen on the web). */
    val accent: String = "app",
    val textScale: Float = 1f,
    /** Hides the app's screen in Recent apps and from screenshots. */
    val secure: Boolean = false,
    /** Quiet hours as minutes of the day; [quietOn] off means none. */
    val quietOn: Boolean = false,
    val quietFrom: Int = 22 * 60,
    val quietTo: Int = 7 * 60,
    /** Channel id to rule; a channel not listed sounds as Android allows. */
    val rules: Map<String, NotifyRule> = emptyMap(),
    /** "phone" or "card" (the removable card's app folder). */
    val location: String = "phone",
    val wifiOnly: Boolean = false,
    val keepFreeMb: Int = 1024,
    /** What the account on the web uses, as last read: a theme key, a #rrggbb accent, and when it was read. */
    val accountTheme: String = "",
    val accountAccent: String = "",
    val accountAt: Long = 0,
) {
    /** The theme drawn now: the chosen one, or the account's when following it (Fidelity until it is known). */
    val shownLook get() = CurodavLook.of(if (look == "account") accountTheme else look)
    fun rule(channel: String) = rules[channel] ?: NotifyRule.Sound

    /** True when [minute] of the day falls in the quiet hours (which may run past midnight). */
    fun quietAt(minute: Int): Boolean = quietOn && quietFrom != quietTo &&
        if (quietFrom < quietTo) minute in quietFrom until quietTo else minute >= quietFrom || minute < quietTo
}

object CurodavSettingsStore {
    private const val FILE = "curodav_shared_settings"
    @Volatile private var state: MutableStateFlow<CurodavPrefs>? = null

    fun flow(context: Context): StateFlow<CurodavPrefs> = holder(context).asStateFlow()
    fun get(context: Context): CurodavPrefs = holder(context).value

    fun update(context: Context, change: (CurodavPrefs) -> CurodavPrefs) {
        val flow = holder(context)
        synchronized(this) { flow.value = change(flow.value).also { save(context, it) } }
    }

    private fun holder(context: Context): MutableStateFlow<CurodavPrefs> =
        state ?: synchronized(this) { state ?: MutableStateFlow(load(context.applicationContext)).also { state = it } }

    private fun load(context: Context): CurodavPrefs {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val rules = runCatching { JSONObject(p.getString("rules", "{}") ?: "{}") }.getOrDefault(JSONObject()).let { o ->
            o.keys().asSequence().mapNotNull { k -> runCatching { k to NotifyRule.valueOf(o.getString(k)) }.getOrNull() }.toMap()
        }
        val d = CurodavPrefs()
        return CurodavPrefs(
            look = p.getString("look", d.look) ?: d.look, accent = p.getString("accent", d.accent) ?: d.accent,
            textScale = p.getFloat("textScale", d.textScale), secure = p.getBoolean("secure", d.secure),
            quietOn = p.getBoolean("quietOn", d.quietOn), quietFrom = p.getInt("quietFrom", d.quietFrom), quietTo = p.getInt("quietTo", d.quietTo),
            rules = rules, location = p.getString("location", d.location) ?: d.location, wifiOnly = p.getBoolean("wifiOnly", d.wifiOnly),
            keepFreeMb = p.getInt("keepFreeMb", d.keepFreeMb), accountTheme = p.getString("accountTheme", "") ?: "",
            accountAccent = p.getString("accountAccent", "") ?: "", accountAt = p.getLong("accountAt", 0),
        )
    }

    private fun save(context: Context, v: CurodavPrefs) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("look", v.look).putString("accent", v.accent).putFloat("textScale", v.textScale).putBoolean("secure", v.secure)
            .putBoolean("quietOn", v.quietOn).putInt("quietFrom", v.quietFrom).putInt("quietTo", v.quietTo)
            .putString("rules", JSONObject(v.rules.mapValues { it.value.name }).toString())
            .putString("location", v.location).putBoolean("wifiOnly", v.wifiOnly).putInt("keepFreeMb", v.keepFreeMb)
            .putString("accountTheme", v.accountTheme).putString("accountAccent", v.accountAccent).putLong("accountAt", v.accountAt)
            .apply()
    }

    /** The notification kinds this app has made (each [CurodavNotify.channels] call adds its own), for the Notifications page. */
    fun channels(context: Context): List<CurodavChannel> {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("channels", "[]") ?: "[]"
        val list = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until list.length()).mapNotNull { i ->
            list.optJSONObject(i)?.let { CurodavChannel(it.optString("id"), it.optString("name"), it.optString("description"), it.optBoolean("important")) }
        }.filter { it.id.isNotBlank() }
    }

    internal fun rememberChannels(context: Context, made: List<CurodavChannel>) {
        val all = (channels(context).filter { old -> made.none { it.id == old.id } } + made)
        val json = JSONArray(all.map { JSONObject().put("id", it.id).put("name", it.name).put("description", it.description).put("important", it.important) })
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("channels", json.toString()).apply()
    }

    /**
     * Reads the account's theme and accent from the server's profile, at most every three hours. A server that does not
     * send them yet leaves the phone on Fidelity with the app's own colour.
     */
    suspend fun followAccount(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - get(context).accountAt < 3 * 60 * 60 * 1000L) return
        val connection = ConnectionStore(context).load() ?: return
        val client = CurodavClient(connection)
        try {
            val mine = client.profile()
            update(context) { it.copy(accountTheme = mine.theme, accountAccent = mine.accent, accountAt = now) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            client.close()
        }
    }
}
