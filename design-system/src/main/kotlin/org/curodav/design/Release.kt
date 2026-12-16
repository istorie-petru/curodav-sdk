package org.curodav.design

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/*
 * The release every Curodav app belongs to: one number for all apps, RELEASE.WEB plus a city, such as "6.5.5.0 Focșani".
 * The root build fills it from release.properties and release-names.txt into the manifest; this file reads it back, checks
 * GitHub once a day for a newer release, and asks the server which version it runs.
 */

/** A version as written in a tag or a versionName: "6.5.5.0", "v6.5.5.0". Release is the first number, web the other three. */
data class CurodavVersion(val release: Int, val web: List<Int>) : Comparable<CurodavVersion> {
    val text get() = (listOf(release) + web).joinToString(".")
    val webText get() = web.joinToString(".")
    override fun compareTo(other: CurodavVersion): Int {
        if (release != other.release) return release.compareTo(other.release)
        for (i in 0 until maxOf(web.size, other.web.size)) {
            val a = web.getOrElse(i) { 0 }; val b = other.web.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    companion object {
        /** Reads "v6.5.5.0" or "6.5.5.0 Focșani"; null for anything else, including the old 1.x.y tags (three parts). */
        fun parse(text: String): CurodavVersion? {
            val parts = text.trim().removePrefix("v").substringBefore(' ').split('.')
            if (parts.size != 4) return null
            val numbers = parts.map { it.toIntOrNull() ?: return null }
            return CurodavVersion(numbers[0], numbers.drop(1))
        }

        /** A plain server version, "5.5.0". */
        fun web(text: String): List<Int>? = text.trim().removePrefix("v").split('.').takeIf { it.size == 3 }?.map { it.toIntOrNull() ?: return null }

        /** True when [server] ("5.6.0") is at least [needed] ("5.5.0"). Unknown versions count as fine. */
        fun serverIsEnough(server: String, needed: String): Boolean {
            val s = web(server) ?: return true; val n = web(needed) ?: return true
            for (i in 0..2) if (s[i] != n[i]) return s[i] > n[i]
            return true
        }
    }
}

/** This app's release, read from its own manifest. */
class CurodavRelease(val version: String, val build: Long, val codeName: String, val web: String, val minServer: String, val released: String) {
    /** "6.5.5.0 Focșani". */
    val title get() = if (codeName.isBlank()) version else "$version $codeName"

    companion object {
        fun of(context: Context): CurodavRelease {
            val pm = context.packageManager
            val info = runCatching { pm.getPackageInfo(context.packageName, 0) }.getOrNull()
            val meta = runCatching {
                if (Build.VERSION.SDK_INT >= 33) pm.getApplicationInfo(context.packageName, PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong())).metaData
                else @Suppress("DEPRECATION") pm.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA).metaData
            }.getOrNull()
            // A number such as the release "6" comes back as an Int, so read every value as text.
            fun meta(key: String) = meta?.get(key)?.toString().orEmpty()
            val build = if (info == null) 0L else if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
            return CurodavRelease(info?.versionName.orEmpty(), build, meta("org.curodav.codename"), meta("org.curodav.web"),
                meta("org.curodav.minserver"), meta("org.curodav.released"))
        }
    }
}

/** What GitHub says about the newest release: its version and title, and the link to this app's APK (or the release page). */
data class CurodavUpdate(val version: CurodavVersion, val title: String, val link: String)

object CurodavUpdates {
    private const val RELEASES = "https://api.github.com/repos/istorie-petru/curodav-sdk/releases?per_page=10"
    private const val DAY = 24L * 60 * 60 * 1000

    /** Picks the newest published release from GitHub's JSON list, with this app's APK when it is attached. */
    fun newest(json: String, app: String): CurodavUpdate? {
        val list = runCatching { JSONArray(json) }.getOrNull() ?: return null
        return (0 until list.length()).mapNotNull { i ->
            val r = list.optJSONObject(i) ?: return@mapNotNull null
            if (r.optBoolean("draft") || r.optBoolean("prerelease")) return@mapNotNull null
            val version = CurodavVersion.parse(r.optString("tag_name")) ?: return@mapNotNull null
            val assets = r.optJSONArray("assets") ?: JSONArray()
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name").startsWith("curodav-$app-") && it.optString("name").endsWith(".apk") }
            CurodavUpdate(version, r.optString("name").ifBlank { version.text }, apk?.optString("browser_download_url") ?: r.optString("html_url"))
        }.maxByOrNull { it.version }
    }

    /** The newest release if it is newer than this app's, asking GitHub at most once a day (the answer is kept between). */
    suspend fun check(context: Context, app: String, force: Boolean = false): CurodavUpdate? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("curodav_updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val json = if (!force && now - prefs.getLong("at", 0) < DAY) prefs.getString("json", null) else null
        val body = json ?: runCatching {
            (URL(RELEASES).openConnection() as HttpURLConnection).run {
                connectTimeout = 8000; readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                try { inputStream.bufferedReader().readText() } finally { disconnect() }
            }
        }.getOrNull()?.also { prefs.edit().putString("json", it).putLong("at", now).apply() }
        val mine = CurodavVersion.parse(CurodavRelease.of(context).version) ?: return@withContext null
        body?.let { newest(it, app) }?.takeIf { it.version > mine }
    }

    /** When GitHub last answered (milliseconds), or 0 when it never has. */
    fun lastChecked(context: Context): Long = context.getSharedPreferences("curodav_updates", Context.MODE_PRIVATE)
        .let { if (it.getString("json", null) != null) it.getLong("at", 0) else 0L }

    /** The server's own version from /health ("5.5.0"), or empty when it does not say. */
    suspend fun serverVersion(baseUrl: String, context: Context? = null): String = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext ""
        val asked = runCatching {
            (URL(baseUrl.trimEnd('/') + "/health").openConnection() as HttpURLConnection).run {
                connectTimeout = 6000; readTimeout = 6000
                try { JSONObject(inputStream.bufferedReader().readText()).optString("version") } finally { disconnect() }
            }
        }.getOrDefault("")
        // Without an answer the last known version stays shown.
        if (asked.isEmpty()) return@withContext knownServerVersion(context, baseUrl)
        servers[baseUrl] = asked
        context?.getSharedPreferences("curodav_updates", Context.MODE_PRIVATE)?.edit()?.putString("server:$baseUrl", asked)?.apply()
        asked
    }

    private val servers = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The server's version as last seen, for the first frame of Settings and About (a quick read of the phone's settings). */
    fun knownServerVersion(context: Context?, baseUrl: String): String =
        servers[baseUrl] ?: context?.getSharedPreferences("curodav_updates", Context.MODE_PRIVATE)?.getString("server:$baseUrl", null)?.also { servers[baseUrl] = it }.orEmpty()
}
