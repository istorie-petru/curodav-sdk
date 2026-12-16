package org.curodav.sdk

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** One crash as the server's /api/v1/crashes takes it; it lands in Settings > Logs (Errors) under `phone.<app>`. */
@Serializable
data class CrashReport(val app: String, val version: String, val device: String, val at: String, val trace: String)

@Serializable
private data class CrashReports(val reports: List<CrashReport>)

/** The pure part: what a crash is written as, and what is sent. */
object Crashes {
    const val MAX_TRACE = 16_000
    /** At most this many crashes wait on the phone; older ones are dropped first. */
    const val KEEP = 20
    private val json = Json { ignoreUnknownKeys = true }

    /** "sound" for org.curodav.sound (and its .debug build). */
    fun appName(packageName: String) = packageName.removePrefix("org.curodav.").substringBefore('.').lowercase()

    fun report(app: String, version: String, device: String, at: Instant, error: Throwable): CrashReport =
        CrashReport(app, version, device, at.toString(), error.stackTraceToString().take(MAX_TRACE))

    fun write(report: CrashReport): String = json.encodeToString(CrashReport.serializer(), report)
    fun read(text: String): CrashReport? = runCatching { json.decodeFromString(CrashReport.serializer(), text) }.getOrNull()
    fun body(reports: List<CrashReport>): String = json.encodeToString(CrashReports.serializer(), CrashReports(reports))

    /**
     * What a freeze ("isn't responding") left: Android's dump of every thread. The main thread is what froze, so it goes first
     * and the rest is cut to the limit.
     */
    fun frozen(dump: String): String {
        val threads = dump.split(Regex("\n(?=\")"))
        val main = threads.firstOrNull { it.startsWith("\"main\"") }
        return ("App not responding\n" + listOfNotNull(main).plus(threads.filter { it !== main }).joinToString("\n")).take(MAX_TRACE)
    }
}

/**
 * Catches every app's crashes without the app doing anything: Android starts this provider before the app's own code, in each
 * process (the Sound player service too). A crash is kept as a file, then Android shows its usual "keeps stopping"; the next start
 * sends what was kept to the server, which logs it, and deletes the files the server took. Nothing is sent without a connection.
 */
class CrashCatcher : ContentProvider() {
    override fun onCreate(): Boolean {
        val context = context?.applicationContext ?: return true
        val folder = File(context.filesDir, "crashes")
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Keeping the report must never stand in the way of the crash itself.
            runCatching {
                folder.mkdirs()
                val report = Crashes.report(Crashes.appName(context.packageName), version(context), device(), Instant.now(), error)
                File(folder, "${System.currentTimeMillis()}.json").writeText(Crashes.write(report))
                folder.listFiles()?.sortedBy { it.name }?.dropLast(Crashes.KEEP)?.forEach { it.delete() }
            }
            before?.uncaughtException(thread, error)
        }
        Thread({ runCatching { keepFreezes(context, folder) }; runCatching { send(context, folder) } }, "curodav-crashes").apply { isDaemon = true }.start()
        return true
    }

    /** Freezes throw nothing to catch: Android 11 and later keep a dump of them, read here once each. */
    private fun keepFreezes(context: Context, folder: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val prefs = context.getSharedPreferences("curodav_crashes", Context.MODE_PRIVATE)
        val seen = prefs.getLong("freezesSeen", 0L)
        val manager = context.getSystemService(ActivityManager::class.java) ?: return
        val freezes = manager.getHistoricalProcessExitReasons(null, 0, 5).filter { it.reason == ApplicationExitInfo.REASON_ANR && it.timestamp > seen }
        if (freezes.isEmpty()) return
        folder.mkdirs()
        for (exit in freezes) {
            val dump = runCatching { exit.traceInputStream?.bufferedReader()?.use { it.readText() } }.getOrNull() ?: exit.description.orEmpty()
            // A freeze from before the last update happened in the version before: it is not named as this one.
            val shown = if (exit.timestamp < installed(context)) "a version before ${version(context)}" else version(context)
            val report = CrashReport(Crashes.appName(context.packageName), shown, device(), Instant.ofEpochMilli(exit.timestamp).toString(), Crashes.frozen(dump))
            File(folder, "${exit.timestamp}-anr.json").writeText(Crashes.write(report))
        }
        prefs.edit().putLong("freezesSeen", freezes.maxOf { it.timestamp }).apply()
    }

    private fun send(context: Context, folder: File) {
        val files = folder.listFiles()?.sortedBy { it.name }.orEmpty()
        if (files.isEmpty()) return
        val connection = ConnectionStore(context).load() ?: return
        val reports = files.mapNotNull { Crashes.read(it.readText()) }
        if (reports.isNotEmpty()) {
            val http = URL(connection.baseUrl.trimEnd('/') + "/api/v1/crashes").openConnection() as HttpURLConnection
            try {
                http.requestMethod = "POST"; http.doOutput = true; http.connectTimeout = 15_000; http.readTimeout = 15_000
                http.setRequestProperty("Authorization", "Bearer ${connection.token}")
                http.setRequestProperty("Content-Type", "application/json")
                http.outputStream.use { it.write(Crashes.body(reports).toByteArray()) }
                // Kept until a server takes them (an older server answers 404); only reports it calls malformed (422) are let go.
                if (http.responseCode !in 200..299 && http.responseCode != 422) return
            } finally { http.disconnect() }
        }
        files.forEach { it.delete() }
    }

    private fun installed(context: Context): Long =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)

    private fun version(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    private fun device(): String = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
